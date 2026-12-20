/*
 * Host-side test for app_pojavlauncher/src/main/jni/input_guard/aerix_input_queue_guard.c.
 *
 * Reproduces the reported bug class: a key pressed once and released must reach
 * the game as a matching press/release pair, no matter how fast the player taps
 * or how the producer and consumer threads interleave. The upstream
 * double-buffered queue lost releases that raced the once-per-frame drain (and
 * could replay stale slots as phantom presses); the guard's mutex-protected ring
 * must never lose, duplicate, reorder, or tear an event.
 *
 * Scenarios:
 *   A. stress  - two threads: producer pushing press/release pairs while the
 *                consumer drains; every event must arrive exactly once, in FIFO
 *                order, with its body intact (cross-field invariant), and the
 *                final state must be released - the "stuck key" assertion.
 *   B. wait    - a release pushed while the pump sleeps must wake it, and an
 *                event already queued must not make the pump sleep at all.
 *   C. token   - _input_queue_wait_unlock (cursor/flags wake) must be observable
 *                by a sleeping pump, both when it fires before and after the
 *                pump starts waiting.
 *   D. timeout - _input_queue_timedwait on an empty queue must return on its
 *                own instead of hanging.
 *   E. overflow- a ring filled past capacity drops the OLDEST events and keeps
 *                the newest releases.
 *   F. unicode - a dropped unicode event must release its heap payload (the
 *                harness runs under LeakSanitizer when available).
 *
 * A watchdog alarm turns any lost-wakeup hang into a clean test failure.
 */
#define _POSIX_C_SOURCE 200809L

#include <assert.h>
#include <pthread.h>
#include <sched.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#include "android_input_queue.h"

/* Mirrors the private defines in glfw/src/android_window.c. */
#define EV_EMPTY 0
#define EV_KEY 3
#define EV_UNICODE 4

#define STRESS_EVENTS 100000
#define IN_FLIGHT_LIMIT 400 /* below ring capacity: no event may be shed in scenario A */
#define KEY_W 87            /* GLFW_KEY_W, arbitrary but fixed */

static queue_top_t g_queue;

/* The harness's init/destroy mirror the untouched upstream _input_queue_init/
 * _input_queue_destroy (mutex + CLOCK_MONOTONIC condition variable + zeroed
 * counters), which are not compiled into the host build. */
static void harness_init(queue_top_t *top) {
    top->index = 0;
    for (int i = 0; i < 2; i++) top->queues[i].events_total = 0;
    assert(pthread_mutex_init(&top->wait_mutex, NULL) == 0);
    pthread_condattr_t attr;
    assert(pthread_condattr_init(&attr) == 0);
    assert(pthread_condattr_setclock(&attr, CLOCK_MONOTONIC) == 0);
    assert(pthread_cond_init(&top->wait_cond, &attr) == 0);
    pthread_condattr_destroy(&attr);
}

static void harness_destroy(queue_top_t *top) {
    pthread_mutex_destroy(&top->wait_mutex);
    pthread_cond_destroy(&top->wait_cond);
}

static void make_key_event(input_event_t *ev, int32_t seq, int32_t state) {
    memset(ev, 0, sizeof(*ev));
    ev->type = EV_KEY;
    ev->k.glfw_code = KEY_W;
    ev->k.code = seq;
    ev->k.state = state;
    ev->k.mods = 0;
    ev->k.codepoint = 0;
}

/* ── Scenario A: stress ──────────────────────────────────────────────────── */

static _Atomic int g_pushed;
static _Atomic int g_popped;
static int g_last_seq;   /* consumer thread only, read after join */
static int g_key_down;   /* consumer thread only, read after join */

static void stress_cb(input_event_t *ev) {
    assert(ev->type == EV_KEY);
    assert(ev->k.glfw_code == KEY_W);
    /* Body intact: state must still be the parity of the sequence number.
     * A torn or stale slot (the upstream failure) breaks this invariant. */
    assert(ev->k.state == (ev->k.code % 2));
    /* FIFO: strictly increasing sequence - no loss, no duplication, no reorder. */
    assert(ev->k.code > g_last_seq);
    g_last_seq = ev->k.code;
    g_key_down = (ev->k.state != 0);
    atomic_fetch_add(&g_popped, 1);
}

static void *stress_producer(void *unused) {
    (void) unused;
    for (int i = 1; i <= STRESS_EVENTS; i++) {
        /* Keep the in-flight count under the ring capacity so the ring's
         * deliberate drop-oldest policy never triggers in this scenario. */
        while (atomic_load(&g_pushed) - atomic_load(&g_popped) > IN_FLIGHT_LIMIT) {
            sched_yield();
        }
        input_event_t ev;
        make_key_event(&ev, i, i % 2);
        _input_queue_push(&g_queue, &ev);
        atomic_fetch_add(&g_pushed, 1);
        if ((i & 15) == 0) sched_yield();
    }
    return NULL;
}

static void *stress_consumer(void *unused) {
    (void) unused;
    /* Exits only when every pushed event has been dispatched: a lost event
     * (the original bug) hangs here until the watchdog alarm fails the test. */
    while (atomic_load(&g_popped) < STRESS_EVENTS) {
        _input_queue_dequeue(&g_queue, stress_cb);
    }
    return NULL;
}

static void scenario_stress(void) {
    pthread_t producer, consumer;
    assert(pthread_create(&consumer, NULL, stress_consumer, NULL) == 0);
    assert(pthread_create(&producer, NULL, stress_producer, NULL) == 0);
    assert(pthread_join(producer, NULL) == 0);
    assert(pthread_join(consumer, NULL) == 0);
    assert(g_last_seq == STRESS_EVENTS);
    assert(g_key_down == 0); /* STRESS_EVENTS is even: the last event is a release */
    printf("A: %d press/release events delivered intact, key ends released\n", g_last_seq);
}

/* ── Scenarios B/C: wait wakeups ─────────────────────────────────────────── */

static _Atomic int g_woken;
static int g_last_type;

static void wait_cb(input_event_t *ev) {
    g_last_type = ev->type;
    atomic_fetch_add(&g_woken, 1);
}

static void reset_wake_state(void) {
    atomic_store(&g_woken, 0);
    g_last_type = -1;
}

static void *delayed_key_push(void *unused) {
    (void) unused;
    struct timespec ts = {0, 50 * 1000 * 1000};
    nanosleep(&ts, NULL);
    input_event_t ev;
    make_key_event(&ev, 1, 1);
    _input_queue_push(&g_queue, &ev);
    return NULL;
}

static void *delayed_wait_unlock(void *unused) {
    (void) unused;
    struct timespec ts = {0, 50 * 1000 * 1000};
    nanosleep(&ts, NULL);
    _input_queue_wait_unlock(&g_queue);
    return NULL;
}

static void scenario_wait_wakeups(void) {
    pthread_t worker;

    /* B1: an event already queued must not make the pump sleep at all. */
    reset_wake_state();
    input_event_t ev;
    make_key_event(&ev, 7, 1);
    _input_queue_push(&g_queue, &ev);
    _input_queue_wait(&g_queue, wait_cb);
    assert(atomic_load(&g_woken) == 1);

    /* B2: a release pushed while the pump sleeps must wake it. */
    reset_wake_state();
    assert(pthread_create(&worker, NULL, delayed_key_push, NULL) == 0);
    _input_queue_wait(&g_queue, wait_cb);
    assert(pthread_join(worker, NULL) == 0);
    assert(atomic_load(&g_woken) == 1);
    assert(g_last_type == EV_KEY);

    /* C1: the flags/cursor wake planted before the pump waits. */
    reset_wake_state();
    _input_queue_wait_unlock(&g_queue);
    _input_queue_wait(&g_queue, wait_cb);
    assert(atomic_load(&g_woken) == 1);
    assert(g_last_type == EV_EMPTY);

    /* C2: the flags/cursor wake arriving while the pump sleeps. */
    reset_wake_state();
    assert(pthread_create(&worker, NULL, delayed_wait_unlock, NULL) == 0);
    _input_queue_wait(&g_queue, wait_cb);
    assert(pthread_join(worker, NULL) == 0);
    assert(atomic_load(&g_woken) == 1);
    assert(g_last_type == EV_EMPTY);

    printf("B/C: wait and flags wakeups delivered, no lost wakeup\n");
}

/* ── Scenario D: timed wait ──────────────────────────────────────────────── */

static void scenario_timedwait(void) {
    struct timespec deadline;
    assert(clock_gettime(CLOCK_MONOTONIC, &deadline) == 0);
    deadline.tv_nsec += 100 * 1000 * 1000;
    if (deadline.tv_nsec >= 1000000000L) {
        deadline.tv_sec += 1;
        deadline.tv_nsec -= 1000000000L;
    }
    reset_wake_state();
    _input_queue_timedwait(&g_queue, wait_cb, &deadline);
    assert(atomic_load(&g_woken) == 0); /* empty queue: nothing dispatched */
    printf("D: timed wait returned on its own after the timeout\n");
}

/* ── Scenario E: overflow drops the oldest, keeps the newest ─────────────── */

#define OVERFLOW_CAP 512 /* upstream ring capacity: input_event_t events[512] */

static int g_collected[OVERFLOW_CAP];
static int g_collected_total;

static void collect_cb(input_event_t *ev) {
    assert(g_collected_total < OVERFLOW_CAP);
    g_collected[g_collected_total++] = ev->k.code;
}

/* Dispatches a unicode event the way android_dequeue_event does: the payload
 * belongs to the dispatcher once the event leaves the ring. */
static void unicode_free_cb(input_event_t *ev) {
    assert(ev->type == EV_UNICODE);
    free(ev->u.codepoints);
    g_collected_total++;
}

static void scenario_overflow(void) {
    const int total = OVERFLOW_CAP + 100;
    for (int i = 1; i <= total; i++) {
        input_event_t ev;
        make_key_event(&ev, i, i % 2);
        _input_queue_push(&g_queue, &ev);
    }
    g_collected_total = 0;
    _input_queue_dequeue(&g_queue, collect_cb);
    assert(g_collected_total == OVERFLOW_CAP);
    assert(g_collected[0] == 101);                    /* oldest 100 were shed ... */
    assert(g_collected[OVERFLOW_CAP - 1] == total);   /* ... the newest release survived */
    for (int i = 1; i < g_collected_total; i++) {
        assert(g_collected[i] == g_collected[i - 1] + 1);
    }
    printf("E: overflow shed the %d oldest events and kept the newest\n",
           total - OVERFLOW_CAP);
}

/* ── Scenario F: dropped unicode events free their payload ───────────────── */

static void scenario_unicode_drop_frees_payload(void) {
    input_event_t uni;
    memset(&uni, 0, sizeof(uni));
    uni.type = EV_UNICODE;
    uni.u.length = 4;
    uni.u.mods = 0;
    uni.u.codepoints = malloc(4 * sizeof(jchar));
    assert(uni.u.codepoints != NULL);
    _input_queue_push(&g_queue, &uni); /* becomes the oldest event ... */
    for (int i = 1; i <= OVERFLOW_CAP + 1; i++) {
        input_event_t ev;
        make_key_event(&ev, i, 1);
        _input_queue_push(&g_queue, &ev); /* ... and is shed by the overflow */
    }
    g_collected_total = 0;
    _input_queue_dequeue(&g_queue, collect_cb);
    assert(g_collected_total == OVERFLOW_CAP);

    /* And a unicode event that is dispatched normally is freed by the
     * dispatcher, exactly as android_dequeue_event does upstream. */
    input_event_t uni2;
    memset(&uni2, 0, sizeof(uni2));
    uni2.type = EV_UNICODE;
    uni2.u.length = 2;
    uni2.u.codepoints = malloc(2 * sizeof(jchar));
    assert(uni2.u.codepoints != NULL);
    _input_queue_push(&g_queue, &uni2);
    g_collected_total = 0;
    _input_queue_dequeue(&g_queue, unicode_free_cb);
    assert(g_collected_total == 1);
    printf("F: dropped and dispatched unicode payloads accounted for\n");
}

int main(void) {
    /* Any lost wakeup must fail the run instead of hanging it forever. */
    alarm(120);
    harness_init(&g_queue);

    scenario_stress();
    scenario_wait_wakeups();
    scenario_timedwait();
    scenario_overflow();
    scenario_unicode_drop_frees_payload();

    harness_destroy(&g_queue);
    printf("ALL PASSED\n");
    return 0;
}

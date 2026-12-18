/*
 * Aerix Launcher - replacement input queue for the GLFW Android backend.
 *
 * Why this exists: "I pressed W once and let go, but my character keeps walking."
 *
 * The upstream double-buffered queue in the glfw submodule (src/android_input_queue.c)
 * publishes an event's slot before it writes the event body:
 *
 *     ev_idx = atomic_fetch_add(&current->events_total, 1);   // slot becomes visible
 *     memcpy(&current->events[ev_idx], event, ...);           // body written afterwards
 *
 * while the consumer flips the buffer, walks it, and then stores 0 back into
 * events_total. A key release pushed into that window is either read back as a
 * half-written (stale) slot - which replays an old key *press* - or erased by the
 * reset before the game ever sees it. Either way the GLFW_RELEASE never reaches
 * Minecraft and the key the player already let go of stays "held". It happens at
 * random, with any key, and more often the faster the keys are tapped: every extra
 * press is one more chance to collide with the once-per-frame drain.
 *
 * This guard replaces the queue's push/dequeue/wait primitives with a single
 * mutex-protected ring:
 *
 *   - an event becomes visible to the consumer only after its body is fully
 *     written, and the consumer can never erase an event a producer has just
 *     enqueued, because both happen under the same mutex;
 *   - callbacks run with no lock held: android_dequeue_event reaches into the
 *     game (and from there back into Java), and re-entering the queue from it
 *     must not deadlock;
 *   - the wait's emptiness check and the wait itself happen under the mutex that
 *     push holds while appending, so an event's wakeup can no longer be lost
 *     between them;
 *   - when the ring is full the OLDEST event is dropped, never the newest one:
 *     shedding a stale press is survivable, shedding the latest key release is
 *     exactly the stuck-key bug this file exists to fix.
 *
 * Wired in through CMake COMPILE_DEFINITIONS on android_input_queue.c - the same
 * pattern as fps/glfw_android_guard.c - so the glfw submodule itself is not edited.
 * The renamed upstream definitions (aerixOriginalInputQueue*) stay compiled but
 * unreferenced.
 *
 * State overlay - the submodule's header cannot grow new fields, and the untouched
 * _input_queue_init zeroes both counters before the queue is ever used, which is
 * exactly the empty-ring state this layout needs:
 *
 *   queues[0].events[...]     - ring slots (same capacity as one upstream buffer)
 *   queues[0].events_total    - live event count (0..capacity), guarded by wait_mutex
 *   queues[1].events_total    - ring head index (0..capacity-1), guarded by wait_mutex
 *   index                     - unused; the buffer flip is gone
 */

#include "android_input_queue.h"

#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>

/* Event types, mirrored from glfw/src/android_window.c where they are private. */
#define AERIX_EVENT_TYPE_EMPTY 0
#define AERIX_EVENT_TYPE_UNICODE_CHARS 4

/* One ring slot per upstream queue slot (512 events). */
#define AERIX_RING_CAPACITY \
    (sizeof(((queue_t *) 0)->events) / sizeof(input_event_t))

static inline uint16_t ring_count(queue_top_t *top) {
    return atomic_load(&top->queues[0].events_total);
}

static inline uint16_t ring_head(queue_top_t *top) {
    return atomic_load(&top->queues[1].events_total);
}

static inline void ring_set_count(queue_top_t *top, uint16_t count) {
    atomic_store(&top->queues[0].events_total, count);
}

static inline void ring_set_head(queue_top_t *top, uint16_t head) {
    atomic_store(&top->queues[1].events_total, head);
}

/* Append one event. Caller must hold wait_mutex. */
static void ring_append_locked(queue_top_t *top, const input_event_t *event) {
    uint16_t count = ring_count(top);
    if (count >= AERIX_RING_CAPACITY) {
        /* Make room by dropping the OLDEST event. A dropped press that the game
         * never saw is a no-op; a dropped release leaves the key held - so the
         * loss, if any, must always fall on the stale end of the ring. */
        uint16_t head = ring_head(top);
        input_event_t *oldest = &top->queues[0].events[head];
        if (oldest->type == AERIX_EVENT_TYPE_UNICODE_CHARS) {
            free(oldest->u.codepoints); /* the payload is heap-owned */
        }
        ring_set_head(top, (uint16_t)((head + 1u) % AERIX_RING_CAPACITY));
        count--;
    }
    uint16_t tail = (uint16_t)(((unsigned) ring_head(top) + count) % AERIX_RING_CAPACITY);
    top->queues[0].events[tail] = *event;
    ring_set_count(top, (uint16_t)(count + 1u));
}

/*
 * Replaces the upstream push. The slot is only published (count incremented)
 * after the event body has been copied in, and the whole publish happens under
 * the mutex the consumer drains under - the two races that used to eat key
 * releases (stale-slot reads and the post-drain counter reset) cannot occur.
 */
void _input_queue_push(queue_top_t *top, input_event_t *event) {
    if (top == NULL || event == NULL) return;
    pthread_mutex_lock(&top->wait_mutex);
    ring_append_locked(top, event);
    pthread_mutex_unlock(&top->wait_mutex);
    pthread_cond_broadcast(&top->wait_cond);
}

/*
 * Replaces the upstream drain. Everything present is copied out under the lock
 * and dispatched after it is released, so the game's key callback may freely
 * push new events (including through Java) without deadlocking, and events that
 * arrive during dispatch are left for the next pump - same cadence as upstream.
 */
void _input_queue_dequeue(queue_top_t *top, dequeue_callback_t cb) {
    if (top == NULL || cb == NULL) return;
    input_event_t batch[AERIX_RING_CAPACITY];
    uint16_t batch_total = 0;
    pthread_mutex_lock(&top->wait_mutex);
    while (batch_total < AERIX_RING_CAPACITY && ring_count(top) > 0) {
        uint16_t head = ring_head(top);
        batch[batch_total++] = top->queues[0].events[head];
        ring_set_head(top, (uint16_t)((head + 1u) % AERIX_RING_CAPACITY));
        ring_set_count(top, (uint16_t)(ring_count(top) - 1u));
    }
    pthread_mutex_unlock(&top->wait_mutex);
    for (uint16_t i = 0; i < batch_total; i++) {
        cb(&batch[i]);
    }
}

/*
 * Replaces the upstream wait. The emptiness check and the wait run under the
 * same mutex push appends under, so an event can no longer be published (and
 * broadcast) between them and have its wakeup lost - which is how a lone key
 * release used to sit in the queue until the next unrelated input event.
 */
void _input_queue_wait(queue_top_t *top, dequeue_callback_t cb) {
    if (top == NULL || cb == NULL) return;
    pthread_mutex_lock(&top->wait_mutex);
    if (ring_count(top) == 0) {
        pthread_cond_wait(&top->wait_cond, &top->wait_mutex);
    }
    pthread_mutex_unlock(&top->wait_mutex);
    _input_queue_dequeue(top, cb);
}

/* Same contract as _input_queue_wait, bounded by an absolute CLOCK_MONOTONIC
 * timeout (the condition variable is created with that clock by the untouched
 * _input_queue_init). On timeout the queue is still drained, as upstream did. */
void _input_queue_timedwait(queue_top_t *top, dequeue_callback_t cb, struct timespec *timeout) {
    if (top == NULL || cb == NULL) return;
    pthread_mutex_lock(&top->wait_mutex);
    if (ring_count(top) == 0) {
        int wait_rc = pthread_cond_timedwait(&top->wait_cond, &top->wait_mutex, timeout);
        (void) wait_rc;
    }
    pthread_mutex_unlock(&top->wait_mutex);
    _input_queue_dequeue(top, cb);
}

/*
 * Replaces the upstream wakeup used after cursor/flags updates (which do not
 * travel through the queue). A bare broadcast could land before the waiter had
 * entered its wait and be lost, stalling the pump until the next input event;
 * the wake is therefore delivered as an EMPTY token inside the queue, so the
 * waiter's emptiness check - or any later dequeue - sees it no matter which
 * side gets there first. The token is planted only while the ring is empty, so
 * cursor motion cannot accumulate them faster than the pump drains them.
 */
void _input_queue_wait_unlock(queue_top_t *top) {
    if (top == NULL) return;
    input_event_t token;
    memset(&token, 0, sizeof(token));
    token.type = AERIX_EVENT_TYPE_EMPTY;
    pthread_mutex_lock(&top->wait_mutex);
    if (ring_count(top) == 0) {
        uint16_t head = ring_head(top);
        top->queues[0].events[head] = token;
        ring_set_count(top, 1);
    }
    pthread_mutex_unlock(&top->wait_mutex);
    pthread_cond_broadcast(&top->wait_cond);
}

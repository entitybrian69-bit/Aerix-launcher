#define _POSIX_C_SOURCE 200809L

#include <pthread.h>
#include <sched.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "android_input_queue.h"

#define STRESS_EVENTS 50000
#define BURST_EVENTS 2048
#define MAX_QUEUED 64

#define CHECK(condition) do { \
    if(!(condition)) { \
        fprintf(stderr, "CHECK failed at %s:%d: %s\n", __FILE__, __LINE__, #condition); \
        exit(1); \
    } \
} while(0)

static queue_top_t stress_queue;
static atomic_int stress_done;
static atomic_int stress_consumed;
static atomic_int stress_mismatches;

static size_t queued_events(queue_top_t* queue) {
    pthread_mutex_lock(&queue->wait_mutex);
    size_t result = queue->events_total;
    pthread_mutex_unlock(&queue->wait_mutex);
    return result;
}

static void stress_callback(input_event_t* event) {
    int position = atomic_fetch_add(&stress_consumed, 1);
    if(event->type != 3 || event->k.code != position || event->k.state != (position & 1)) {
        int old = atomic_fetch_add(&stress_mismatches, 1);
        if(old < 5)
            fprintf(stderr, "event %d arrived at position %d (type %d, state %d)\n",
                    event->k.code, position, event->type, event->k.state);
    }
}

static void reset_stress_counters(void) {
    atomic_store(&stress_done, 0);
    atomic_store(&stress_consumed, 0);
    atomic_store(&stress_mismatches, 0);
}

static void test_burst_beyond_old_capacity(void) {
    CHECK(_input_queue_init(&stress_queue));
    reset_stress_counters();

    for(int i = 0; i < BURST_EVENTS; i++) {
        input_event_t event;
        memset(&event, 0, sizeof(event));
        event.type = 3;
        event.k.code = i;
        event.k.state = i & 1;
        _input_queue_push(&stress_queue, &event);
    }
    CHECK(queued_events(&stress_queue) == BURST_EVENTS);
    _input_queue_dequeue(&stress_queue, stress_callback);

    CHECK(atomic_load(&stress_consumed) == BURST_EVENTS);
    CHECK(atomic_load(&stress_mismatches) == 0);
    CHECK(queued_events(&stress_queue) == 0);
    _input_queue_destroy(&stress_queue);
    puts("burst beyond 512 events: passed");
}

static void* stress_consumer(void* unused) {
    (void)unused;
    for(;;) {
        int before = atomic_load(&stress_consumed);
        _input_queue_dequeue(&stress_queue, stress_callback);
        if(atomic_load(&stress_done) && queued_events(&stress_queue) == 0) break;
        if(before == atomic_load(&stress_consumed)) sched_yield();
    }
    return NULL;
}

static void test_concurrent_order_and_loss(void) {
    CHECK(_input_queue_init(&stress_queue));
    reset_stress_counters();
    pthread_t consumer;
    CHECK(pthread_create(&consumer, NULL, stress_consumer, NULL) == 0);

    for(int i = 0; i < STRESS_EVENTS; i++) {
        while(queued_events(&stress_queue) >= MAX_QUEUED) sched_yield();
        input_event_t event;
        memset(&event, 0, sizeof(event));
        event.type = 3;
        event.k.code = i;
        event.k.state = i & 1;
        _input_queue_push(&stress_queue, &event);
    }
    atomic_store(&stress_done, 1);
    CHECK(pthread_join(consumer, NULL) == 0);

    CHECK(atomic_load(&stress_consumed) == STRESS_EVENTS);
    CHECK(atomic_load(&stress_mismatches) == 0);
    _input_queue_destroy(&stress_queue);
    printf("concurrent stress: %d ordered events, no loss\n", STRESS_EVENTS);
}

static int single_calls;
static int single_code;
static int single_error;

static void single_callback(input_event_t* event) {
    single_calls++;
    single_code = event->k.code;
    if(event->type != 3 || event->k.state != 1) single_error = 1;
}

static void reset_single(void) {
    single_calls = 0;
    single_code = -1;
    single_error = 0;
}

typedef struct {
    queue_top_t* queue;
    int code;
    bool send_event;
} delayed_action_t;

static void* delayed_action(void* opaque) {
    delayed_action_t* action = opaque;
    struct timespec delay = { .tv_sec = 0, .tv_nsec = 20000000 };
    nanosleep(&delay, NULL);
    if(action->send_event) {
        input_event_t event;
        memset(&event, 0, sizeof(event));
        event.type = 3;
        event.k.code = action->code;
        event.k.state = 1;
        _input_queue_push(action->queue, &event);
    }else {
        _input_queue_wait_unlock(action->queue);
    }
    return NULL;
}

static void test_blocking_wait_and_wakeup(void) {
    queue_top_t queue;
    pthread_t thread;
    delayed_action_t action = { .queue = &queue, .code = 77, .send_event = true };

    CHECK(_input_queue_init(&queue));
    reset_single();
    CHECK(pthread_create(&thread, NULL, delayed_action, &action) == 0);
    _input_queue_wait(&queue, single_callback);
    CHECK(pthread_join(thread, NULL) == 0);
    CHECK(single_calls == 1 && single_code == 77 && single_error == 0);
    _input_queue_destroy(&queue);

    action.send_event = false;
    CHECK(_input_queue_init(&queue));
    reset_single();
    CHECK(pthread_create(&thread, NULL, delayed_action, &action) == 0);
    _input_queue_wait(&queue, single_callback);
    CHECK(pthread_join(thread, NULL) == 0);
    CHECK(single_calls == 0);
    _input_queue_destroy(&queue);

    CHECK(_input_queue_init(&queue));
    reset_single();
    _input_queue_wait_unlock(&queue);
    _input_queue_wait(&queue, single_callback);
    CHECK(single_calls == 0);
    _input_queue_destroy(&queue);
    puts("blocking wait, push wakeup, and explicit wakeup: passed");
}

static struct timespec deadline_after_ms(long milliseconds) {
    struct timespec deadline;
    CHECK(clock_gettime(CLOCK_MONOTONIC, &deadline) == 0);
    deadline.tv_nsec += milliseconds * 1000000L;
    deadline.tv_sec += deadline.tv_nsec / 1000000000L;
    deadline.tv_nsec %= 1000000000L;
    return deadline;
}

static long elapsed_ms(struct timespec start, struct timespec end) {
    return (end.tv_sec - start.tv_sec) * 1000L +
           (end.tv_nsec - start.tv_nsec) / 1000000L;
}

static void test_timed_wait(void) {
    queue_top_t queue;
    CHECK(_input_queue_init(&queue));
    reset_single();

    struct timespec start;
    struct timespec end;
    CHECK(clock_gettime(CLOCK_MONOTONIC, &start) == 0);
    struct timespec deadline = deadline_after_ms(30);
    _input_queue_timedwait(&queue, single_callback, &deadline);
    CHECK(clock_gettime(CLOCK_MONOTONIC, &end) == 0);
    CHECK(single_calls == 0);
    CHECK(elapsed_ms(start, end) >= 15);

    input_event_t event;
    memset(&event, 0, sizeof(event));
    event.type = 3;
    event.k.code = 88;
    event.k.state = 1;
    _input_queue_push(&queue, &event);
    deadline = deadline_after_ms(1000);
    _input_queue_timedwait(&queue, single_callback, &deadline);
    CHECK(single_calls == 1 && single_code == 88 && single_error == 0);
    _input_queue_destroy(&queue);
    puts("timed wait timeout and pending event: passed");
}

static int unicode_error;

static void unicode_callback(input_event_t* event) {
    if(event->type != 4 || event->u.length != 2 ||
       event->u.codepoints[0] != 65 || event->u.codepoints[1] != 66)
        unicode_error = 1;
    free(event->u.codepoints);
}

static void test_unicode_ownership(void) {
    queue_top_t queue;
    CHECK(_input_queue_init(&queue));
    jchar* codepoints = malloc(2 * sizeof(*codepoints));
    CHECK(codepoints != NULL);
    codepoints[0] = 65;
    codepoints[1] = 66;
    input_event_t event;
    memset(&event, 0, sizeof(event));
    event.type = 4;
    event.u.length = 2;
    event.u.codepoints = codepoints;

    unicode_error = 0;
    _input_queue_push(&queue, &event);
    _input_queue_dequeue(&queue, unicode_callback);
    CHECK(unicode_error == 0);

    codepoints = malloc(2 * sizeof(*codepoints));
    CHECK(codepoints != NULL);
    event.u.codepoints = codepoints;
    _input_queue_push(&queue, &event);
    _input_queue_destroy(&queue); /* Also releases a pending Unicode payload. */
    puts("Unicode payload dispatch and destruction: passed");
}

int main(void) {
    test_burst_beyond_old_capacity();
    test_concurrent_order_and_loss();
    test_blocking_wait_and_wakeup();
    test_timed_wait();
    test_unicode_ownership();
    puts("Android input queue checks passed");
    return 0;
}

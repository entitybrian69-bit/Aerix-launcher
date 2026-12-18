#ifndef POJAVLAUNCHER_ANDROID_INPUT_QUEUE_H
#define POJAVLAUNCHER_ANDROID_INPUT_QUEUE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <jni.h>
#include <pthread.h>

typedef struct {
    int32_t type;
    union {
        struct { int32_t glfw_code, code, state, mods; jchar codepoint; } k;
        struct { int32_t button, state, mods; } m;
        struct { int32_t length, mods; jchar *codepoints; } u;
        struct { double xscroll, yscroll; } s;
    };
} input_event_t;

typedef struct input_queue_node input_queue_node_t;

typedef struct {
    pthread_mutex_t wait_mutex;
    pthread_cond_t wait_cond;
    /* head, tail, events_total and wake_pending are protected by wait_mutex. */
    input_queue_node_t* head;
    input_queue_node_t* tail;
    size_t events_total;
    bool wake_pending;
} queue_top_t;

typedef void (*dequeue_callback_t)(input_event_t*);

bool _input_queue_init(queue_top_t* top);
void _input_queue_destroy(queue_top_t* top);
void _input_queue_push(queue_top_t* top, input_event_t* event);
void _input_queue_dequeue(queue_top_t* top, dequeue_callback_t cb);
void _input_queue_timedwait(queue_top_t* top, dequeue_callback_t cb, struct timespec* timeout);
void _input_queue_wait(queue_top_t* top, dequeue_callback_t cb);
void _input_queue_wait_unlock(queue_top_t* top);

#endif // POJAVLAUNCHER_ANDROID_INPUT_QUEUE_H

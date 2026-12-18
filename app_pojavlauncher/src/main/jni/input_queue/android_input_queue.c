#ifndef _POSIX_C_SOURCE
#define _POSIX_C_SOURCE 200809L
#endif

#include <stdlib.h>

#include "android_input_queue.h"

#define INPUT_EVENT_TYPE_UNICODE_CHARS 4

/* Stripped APKs still retain this marker, allowing artifact checks to identify the queue backend. */
#if defined(__GNUC__) || defined(__clang__)
__attribute__((visibility("default"), used))
#endif
const char aerix_input_queue_backend[] = "aerix-mutex-input-queue-v1";

struct input_queue_node {
    input_event_t event;
    input_queue_node_t* next;
};

/* The caller must hold wait_mutex. Dispatch happens after the batch is detached and unlocked. */
static input_queue_node_t* take_pending(queue_top_t* top) {
    input_queue_node_t* head = top->head;
    top->head = NULL;
    top->tail = NULL;
    top->wake_pending = false;
    top->events_total = 0;
    return head;
}

static void dispatch_pending(input_queue_node_t* node, dequeue_callback_t cb) {
    while(node != NULL) {
        input_queue_node_t* next = node->next;
        cb(&node->event);
        free(node);
        node = next;
    }
}

bool _input_queue_init(queue_top_t* top) {
    top->head = NULL;
    top->tail = NULL;
    top->wake_pending = false;
    top->events_total = 0;
    if(pthread_mutex_init(&top->wait_mutex, NULL) != 0) return false;

    pthread_condattr_t attr;
    if(pthread_condattr_init(&attr) != 0) {
        pthread_mutex_destroy(&top->wait_mutex);
        return false;
    }
    if(pthread_condattr_setclock(&attr, CLOCK_MONOTONIC) != 0 ||
       pthread_cond_init(&top->wait_cond, &attr) != 0) {
        pthread_condattr_destroy(&attr);
        pthread_mutex_destroy(&top->wait_mutex);
        return false;
    }

    pthread_condattr_destroy(&attr);
    return true;
}

void _input_queue_destroy(queue_top_t* top) {
    pthread_mutex_lock(&top->wait_mutex);
    input_queue_node_t* pending = take_pending(top);
    pthread_mutex_unlock(&top->wait_mutex);

    while(pending != NULL) {
        input_queue_node_t* next = pending->next;
        if(pending->event.type == INPUT_EVENT_TYPE_UNICODE_CHARS)
            free(pending->event.u.codepoints);
        free(pending);
        pending = next;
    }

    pthread_cond_destroy(&top->wait_cond);
    pthread_mutex_destroy(&top->wait_mutex);
}

void _input_queue_wait_unlock(queue_top_t* top) {
    pthread_mutex_lock(&top->wait_mutex);
    top->wake_pending = true;
    pthread_cond_broadcast(&top->wait_cond);
    pthread_mutex_unlock(&top->wait_mutex);
}

void _input_queue_push(queue_top_t* top, input_event_t* event) {
    pthread_mutex_lock(&top->wait_mutex);
    input_queue_node_t* node = malloc(sizeof(*node));
    if(node == NULL) {
        /* Silently dropping a release can leave the game moving forever. */
        abort();
    }
    node->event = *event;
    node->next = NULL;
    if(top->tail != NULL)
        top->tail->next = node;
    else
        top->head = node;
    top->tail = node;
    top->events_total++;
    pthread_cond_signal(&top->wait_cond);
    pthread_mutex_unlock(&top->wait_mutex);
}

void _input_queue_dequeue(queue_top_t* top, dequeue_callback_t cb) {
    pthread_mutex_lock(&top->wait_mutex);
    input_queue_node_t* pending = take_pending(top);
    pthread_mutex_unlock(&top->wait_mutex);
    dispatch_pending(pending, cb);
}

void _input_queue_timedwait(queue_top_t* top, dequeue_callback_t cb, struct timespec* timeout) {
    pthread_mutex_lock(&top->wait_mutex);
    while(top->head == NULL && !top->wake_pending) {
        if(pthread_cond_timedwait(&top->wait_cond, &top->wait_mutex, timeout) != 0) break;
    }
    input_queue_node_t* pending = take_pending(top);
    pthread_mutex_unlock(&top->wait_mutex);
    dispatch_pending(pending, cb);
}

void _input_queue_wait(queue_top_t* top, dequeue_callback_t cb) {
    pthread_mutex_lock(&top->wait_mutex);
    while(top->head == NULL && !top->wake_pending) {
        if(pthread_cond_wait(&top->wait_cond, &top->wait_mutex) != 0) break;
    }
    input_queue_node_t* pending = take_pending(top);
    pthread_mutex_unlock(&top->wait_mutex);
    dispatch_pending(pending, cb);
}

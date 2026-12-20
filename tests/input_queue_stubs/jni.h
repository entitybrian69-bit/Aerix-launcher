/*
 * Minimal jni.h stand-in for host-side compilation of glfw's android_input_queue.h.
 * The real build uses the NDK's jni.h; the queue only ever needs jchar.
 */
#ifndef AERIX_INPUT_QUEUE_TEST_JNI_H
#define AERIX_INPUT_QUEUE_TEST_JNI_H

#include <stdint.h>

typedef uint16_t jchar;

#endif /* AERIX_INPUT_QUEUE_TEST_JNI_H */

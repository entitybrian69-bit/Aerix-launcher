/*
 * Host-side behaviour test for ltw_guard/egl_config_fix.c.
 *
 * The file under test interposes GLFW's eglGetConfigAttrib and repairs two driver behaviours that
 * make every EGLConfig look non-ES2 (GLFW then reports 65542 and Minecraft shows "No supported
 * graphics backend was found"). It resolves the real entry point through RTLD_DEFAULT, so this
 * harness exports its own fake eglGetConfigAttrib under that exact name and the repair binds to
 * it - no device, no EGL, no GLFW.
 *
 * Built and run by tests/graphics_backend_smoke.py.
 */
#include <EGL/egl.h>
#include <stdio.h>
#include <string.h>

/* The repair's entry point (the symbol CMake renames eglGetConfigAttrib to inside egl_context.c). */
EGLBoolean aerix_eglGetConfigAttrib(EGLDisplay dpy, EGLConfig config, EGLint attribute, EGLint* value);

#ifndef EGL_OPENGL_ES3_BIT_KHR
#define EGL_OPENGL_ES3_BIT_KHR 0x0040
#endif
#ifndef EGL_OPENGL_BIT
#define EGL_OPENGL_BIT 0x0008
#endif
#ifndef EGL_RED_SIZE
#define EGL_RED_SIZE 0x3024
#endif
#ifndef EGL_RENDERABLE_TYPE
#define EGL_RENDERABLE_TYPE 0x3040
#endif
#ifndef EGL_OPENGL_ES2_BIT
#define EGL_OPENGL_ES2_BIT 0x0004
#endif

enum fake_mode {
    FAKE_FAIL_QUIET,   /* driver refuses the query and writes nothing (GLFW reads garbage) */
    FAKE_ES3_ONLY,     /* driver reports the ES3 bit and forgets the ES2 bit */
    FAKE_BOTH_ES,      /* driver reports both bits - a working device */
    FAKE_DESKTOP_ONLY, /* driver reports the desktop GL bit - must be left alone */
    FAKE_RED_SIZE      /* a successful query of a non-renderable attribute */
};

static enum fake_mode g_mode;
static int g_calls;

/* The name the repair resolves with dlsym(RTLD_DEFAULT, "eglGetConfigAttrib"). */
EGLBoolean eglGetConfigAttrib(EGLDisplay dpy, EGLConfig config, EGLint attribute, EGLint* value) {
    (void) dpy;
    (void) config;
    (void) attribute;
    g_calls++;
    switch (g_mode) {
        case FAKE_FAIL_QUIET:
            return EGL_FALSE;
        case FAKE_ES3_ONLY:
            *value = EGL_OPENGL_ES3_BIT_KHR;
            return EGL_TRUE;
        case FAKE_BOTH_ES:
            *value = EGL_OPENGL_ES2_BIT | EGL_OPENGL_ES3_BIT_KHR;
            return EGL_TRUE;
        case FAKE_DESKTOP_ONLY:
            *value = EGL_OPENGL_BIT;
            return EGL_TRUE;
        case FAKE_RED_SIZE:
            *value = 8;
            return EGL_TRUE;
    }
    return EGL_FALSE;
}

static int g_failures;

static void expect(int condition, const char* what) {
    if (!condition) {
        printf("FAIL: %s\n", what);
        g_failures++;
    }
}

int main(void) {
    EGLint value;

    /* 1. A failed query must read as "no capabilities", not as stack garbage that happens to
     *    miss the ES2 bit. The 0xFFFF pattern is what an uninitialized local looks like. */
    g_mode = FAKE_FAIL_QUIET;
    value = 0x7FFF;
    EGLBoolean ok = aerix_eglGetConfigAttrib(NULL, NULL, EGL_RENDERABLE_TYPE, &value);
    expect(ok == EGL_FALSE, "a failed query must stay failed");
    expect(value == 0, "a failed query must zero the out-parameter");

    /* 2. ES3-only reporting: an ES3 config is ES2-capable, so the ES2 bit is restored. */
    g_mode = FAKE_ES3_ONLY;
    value = 0x7FFF;
    ok = aerix_eglGetConfigAttrib(NULL, NULL, EGL_RENDERABLE_TYPE, &value);
    expect(ok == EGL_TRUE, "a successful query must stay successful");
    expect((value & EGL_OPENGL_ES2_BIT) != 0,
           "an ES3-only config must gain the ES2 bit (or GLFW rejects every config)");
    expect((value & EGL_OPENGL_ES3_BIT_KHR) != 0, "the ES3 bit must be kept");

    /* 3. A driver that reports both bits is untouched - the repair is a no-op there. */
    g_mode = FAKE_BOTH_ES;
    value = 0;
    ok = aerix_eglGetConfigAttrib(NULL, NULL, EGL_RENDERABLE_TYPE, &value);
    expect(ok == EGL_TRUE, "ES2+ES3 query must succeed");
    expect(value == (EGL_OPENGL_ES2_BIT | EGL_OPENGL_ES3_BIT_KHR),
           "ES2+ES3 reporting must be left exactly as the driver reported it");

    /* 4. Desktop OpenGL configs are not ES configs; they must not be given an ES bit. */
    g_mode = FAKE_DESKTOP_ONLY;
    value = 0;
    ok = aerix_eglGetConfigAttrib(NULL, NULL, EGL_RENDERABLE_TYPE, &value);
    expect(ok == EGL_TRUE, "desktop config query must succeed");
    expect(value == EGL_OPENGL_BIT, "a desktop-only config must keep its renderable type");

    /* 5. Only EGL_RENDERABLE_TYPE is repaired. */
    g_mode = FAKE_RED_SIZE;
    value = 0;
    ok = aerix_eglGetConfigAttrib(NULL, NULL, EGL_RED_SIZE, &value);
    expect(ok == EGL_TRUE, "RED_SIZE query must succeed");
    expect(value == 8, "non-renderable attributes must pass through untouched");

    /* 6. The fake is the real entry point, so every call above went through the repair. */
    expect(g_calls == 5, "every query must reach the driver exactly once");

    if (g_failures != 0) {
        printf("%d check(s) failed\n", g_failures);
        return 1;
    }
    printf("ALL PASSED\n");
    return 0;
}

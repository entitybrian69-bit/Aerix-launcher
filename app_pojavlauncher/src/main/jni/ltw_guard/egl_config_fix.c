/*
 * Aerix Launcher UI layer for PojavLauncher.
 * EGL config repair for the GLFW config walk, interposed at compile time: the CMake property
 * below renames eglGetConfigAttrib to this function inside egl_context.c only - the same
 * per-file rename pattern the launcher already uses for _glfwInitEGL and glfwSwapBuffers.
 *
 * It exists for the other half of "No supported graphics backend was found": the launcher's
 * translation renderers ask the window system for an OpenGL ES context, and GLFW's
 * chooseEGLConfig() keeps only the configs whose EGL_RENDERABLE_TYPE carries the ES bit it
 * asked for. Two real driver behaviours make every config fail that test:
 *
 *   1. Drivers that advertise EGL_OPENGL_ES3_BIT (0x40) on their ES3 configs without ALSO
 *      setting EGL_OPENGL_ES2_BIT (0x0004). An ES3 config is ES2-capable by definition - the
 *      ES3 context can be created from it - so the missing bit is a reporting omission, not a
 *      capability gap. The repair ORs the ES2 bit in when the ES3 bit is present.
 *   2. eglGetConfigAttrib failing outright and leaving GLFW's out-parameter uninitialized:
 *      getEGLConfigAttrib() in egl_context.c declares `int value;` with no initializer, so a
 *      failed query returns stack garbage, and garbage that happens to miss bit 0x0004 reads
 *      as "this config is not ES2". The out-parameter is zeroed before the real call, so a
 *      failed query reads as "no capabilities" instead of random bits.
 *
 * Neither repair changes a working device: on drivers that already report both bits the OR is
 * a no-op, and a successful query overwrites the zeroed value before it is read.
 *
 * Note that OpenLTW no longer travels down this path at all - it is an EGL provider and is
 * handed the game's own desktop context request (see GLESRenderSpec.NO_OVERRIDE), so this
 * repair is what keeps the ES-context renderers (GL4ES, Emesis, SFPEW, Proton) off the same
 * dialog on drivers with a broken renderable-type report.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

#include <EGL/egl.h>
#include <dlfcn.h>
#include <pthread.h>

#ifndef EGL_OPENGL_ES3_BIT_KHR
#define EGL_OPENGL_ES3_BIT_KHR 0x0040
#endif

typedef EGLBoolean (*aerix_real_eglGetConfigAttrib)(EGLDisplay dpy,
                                                    EGLConfig config,
                                                    EGLint attribute,
                                                    EGLint* value);

static pthread_mutex_t g_resolve_mutex = PTHREAD_MUTEX_INITIALIZER;
static aerix_real_eglGetConfigAttrib g_real = NULL;

/* The real eglGetConfigAttrib comes from whichever libEGL the process already uses: RTLD_DEFAULT
 * finds it through the global scope, and the explicit dlopen covers a process where the global
 * scope has no EGL at all. */
static aerix_real_eglGetConfigAttrib resolve_real(void) {
    pthread_mutex_lock(&g_resolve_mutex);
    if (g_real == NULL) {
        g_real = (aerix_real_eglGetConfigAttrib) dlsym(RTLD_DEFAULT, "eglGetConfigAttrib");
        if (g_real == NULL) {
            void* egl = dlopen("libEGL.so", RTLD_NOW | RTLD_NOLOAD);
            if (egl == NULL) egl = dlopen("libEGL.so", RTLD_NOW);
            if (egl != NULL) {
                g_real = (aerix_real_eglGetConfigAttrib) dlsym(egl, "eglGetConfigAttrib");
                /* Deliberately not dlclose'd: the resolved function must stay valid for the
                 * lifetime of the process, and the handle is the platform's anyway. */
            }
        }
    }
    pthread_mutex_unlock(&g_resolve_mutex);
    return g_real;
}

EGLBoolean aerix_eglGetConfigAttrib(EGLDisplay dpy,
                                    EGLConfig config,
                                    EGLint attribute,
                                    EGLint* value) {
    if (value != NULL) *value = 0;
    aerix_real_eglGetConfigAttrib real = resolve_real();
    if (real == NULL) return EGL_FALSE;
    EGLBoolean ok = real(dpy, config, attribute, value);
    if (ok && value != NULL && attribute == EGL_RENDERABLE_TYPE) {
        /* An ES3 config is ES2-capable even when the driver forgets to set the ES2 bit; without
         * the repair GLFW rejects every config on such drivers and the game reports "No supported
         * graphics backend was found" on hardware that runs it everywhere else. */
        if (((*value) & EGL_OPENGL_ES3_BIT_KHR) && !((*value) & EGL_OPENGL_ES2_BIT)) {
            *value |= EGL_OPENGL_ES2_BIT;
        }
    }
    return ok;
}

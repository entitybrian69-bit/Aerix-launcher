package net.kdt.pojavlaunch.game.renderer.impl;

import android.content.Context;
import android.util.Log;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.game.renderer.GameRenderer;
import net.kdt.pojavlaunch.game.renderer.RenderSpec;
import net.kdt.pojavlaunch.game.renderer.def.Renderers;
import net.kdt.pojavlaunch.game.renderer.extra.GLESProvider;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.JREUtils;
import net.kdt.pojavlaunch.utils.jre.GameRunner;
import net.kdt.pojavlaunch.instances.Instance;

import java.io.File;
import java.util.Map;

import net.kdt.pojavlaunch.R;
import git.artdeell.mojoexec.MojoExec;

/**
 * Base GLES RenderSpec. Represents a desktop OpenGL wrapper running on-top of {@link GLESProvider}
 */
public abstract class GLESRenderSpec implements RenderSpec {
    /**
     * Answer for {@link #glesVersion()} from a renderer that must see the game's own context
     * request instead of being handed an OpenGL ES one.
     *
     * Two different kinds of renderer live under this class, and they need opposite things from
     * the window layer:
     *
     * <ul>
     *   <li><b>A GL translation layer</b> (GL4ES, NG-GL4ES, SFPEW, Proton, Emesis) is loaded
     *       <i>above</i> a context the host creates, so it needs a real OpenGL ES context of a
     *       known major version. Those return that version and MojoExec asks the window system for
     *       an ES context of it ({@code force_gles_context}).</li>
     *   <li><b>An EGL provider</b> (OpenLTW) <i>is</i> the EGL implementation: it parses the
     *       attribute list itself, creates the real ES context underneath, and exposes desktop
     *       OpenGL on top. It only accepts desktop-style requests - OpenGL 3.2+ with the core
     *       profile bit - and refuses an ES request outright.</li>
     * </ul>
     *
     * Handing an EGL provider an ES request is not a soft failure: OpenLTW answers
     * {@code EGL_NO_CONTEXT} <i>without setting an EGL error</i>, which surfaces as the dialog in
     * this launcher's reports - "Failed to create OpenGL context: Could not create EGL context
     * (call to eglCreateContext failed, reporting an error of EGL_SUCCESS)" - and then as
     * "No supported graphics backend was found" once the Vulkan fallback also declines the device.
     */
    protected static final int NO_OVERRIDE = -1;

    private boolean nsBypass = false;

    /**
     * The OpenGL ES major version the host should create a context with, or {@link #NO_OVERRIDE}
     * when the game's own (desktop) request must reach the renderer untouched.
     */
    protected abstract int glesVersion();
    public void setupEnvironment(Context context, Map<String, String> envMap) {
        GLESProvider provider = GLESProvider.getGlesProvider(context, LauncherPreferences.PREF_USE_ANGLE, LauncherPreferences.PREF_USE_SYSTEM_ANGLE);
        Log.i("GLESRenderSpec", "Using GLESProvider: " + provider.type());
        provider.setEnvironment(envMap);
        this.nsBypass = provider.requiresNamespace();
        if (LauncherPreferences.PREF_DUMP_SHADERS)
            envMap.put("LIBGL_VGPU_DUMP", "1");
        envMap.put("force_glsl_extensions_warn", "true");
        envMap.put("allow_higher_compat_version", "true");
        envMap.put("allow_glsl_extension_directive_midshader", "true");
        // Prevent OptiFine (and other error-reporting stuff in Minecraft) from balooning the log
        envMap.put("LIBGL_NOERROR", "1");
    }
    public boolean setupRenderer() {
        int version = glesVersion();
        if (version == NO_OVERRIDE) {
            // Ask for nothing of our own: the renderer is the EGL implementation and reads the
            // game's request (desktop GL 3.2+ core) itself.
            return MojoExec.prepareEgl(library(), nsBypass, false, 0);
        }
        return MojoExec.prepareEgl(library(), nsBypass, true, version);
    }

    public static class LTWRenderSpec extends GLESRenderSpec {
        @Override
        public void setupEnvironment(Context context, Map<String, String> envMap) {
            super.setupEnvironment(context, envMap);
            // LTW defaults LTW_COHERENT_DYNAMIC_STORAGE=true and advertises GL_ARB_buffer_storage,
            // which maps dynamic buffers as persistent-coherent and crashes on world entry on
            // mobile drivers with MC 1.20.1 modded renderers (Embeddium/EpicFight/Avalon).
            // Users can still override via custom_env.txt (applied later in JREUtils).
            if (!envMap.containsKey("LTW_HIDE_BUFFER_STORAGE")) {
                envMap.put("LTW_HIDE_BUFFER_STORAGE", "1");
            }
            if (!envMap.containsKey("LTW_COHERENT_DYNAMIC_STORAGE")) {
                envMap.put("LTW_COHERENT_DYNAMIC_STORAGE", "0");
            }
            if (!envMap.containsKey("AERIX_LTW_COMPAT_GUARD")) {
                envMap.put("AERIX_LTW_COMPAT_GUARD", "1");
            }
        }
        public boolean compatibleDevice(Context context) {
            return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
        }
        public String name() {
            return "OpenLTW";
        }
        public int displayName() {
            return R.string.mcl_setting_renderer_ltw;
        }
        public String tag() {
            return Renderers.LTW_RENDERER;
        }
        public String library() {
            return "libltw.so";
        }
        /**
         * OpenLTW is the EGL implementation, not a wrapper above an ES context.
         *
         * It reads the attribute list the game passes to {@code eglCreateContext} itself and only
         * accepts an OpenGL 3.0+ forward-compatible or 3.2+ core request; it then creates the real
         * OpenGL ES 3.x context underneath and serves desktop OpenGL on top of it. Forcing an ES
         * context here makes it reject the request and return {@code EGL_NO_CONTEXT} while leaving
         * {@code eglGetError()} at {@code EGL_SUCCESS}, and that is the dialog in the reports:
         * "Could not create EGL context (call to eglCreateContext failed, reporting an error of
         * EGL_SUCCESS)", followed by "No supported graphics backend was found" once the Vulkan
         * fallback also declines the device.
         *
         * So the game's own desktop request is passed through untouched - the same thing Pojav's
         * own OpenLTW renderer does, and the only shape this EGL can create a context from.
         */
        protected int glesVersion() {
            return NO_OVERRIDE;
        }
    }

    public static class GL4ESRenderSpec extends GLESRenderSpec {
        public boolean compatibleDevice(Context context) {
            return true;
        }
        public String name() {
            return "GL4ES";
        }
        public int displayName() {
            return R.string.mcl_setting_renderer_gles2_4;
        }
        public String tag() {
            return Renderers.GL4ES_RENDERER;
        }
        public String library() {
            return "libgl4es_114.so";
        }
        protected int glesVersion() {
            return 2;
        }
    }

   public static class NGGL4ESRenderSpec extends GLESRenderSpec {
       public boolean compatibleDevice(Context context) {
       return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
      }
       public String name() {
         return "NG-GL4ES";
       }

       public int displayName() {
         return R.string.mcl_setting_renderer_nggl4es;
       }

       public void setupEnvironment(Context context, Map<String, String> envMap) {
         envMap.put("LIBGL_USE_MC_COLOR", "1");
         envMap.put("LIBGL_GL", "31");
         envMap.put("LIBGL_ES", "3");
         envMap.put("LIBGL_NORMALIZE", "1");
         envMap.put("LIBGL_NOERROR", "1");
       }

       public String tag() {
         return Renderers.NGGL4ES_RENDERER;
       }

       public  String library() {
         return "libng_gl4es.so";
       }

       protected int glesVersion() {
         return 3;
       }
     }

     public static class SFPEWRenderSpec extends GLESRenderSpec {
       public boolean compatibleDevice(Context context) {
         return new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
       }

       public String name() {
         return "SFPEW";
       }

       public int displayName() {
         return R.string.mcl_setting_renderer_sfpew;
       }

       public void setupEnvironment(Context context, Map<String, String> envMap) {
         setupEnvironment(context, envMap, null);
       }

       @Override
       public void setupEnvironment(Context context, Map<String, String> envMap, Instance instance) {
         // Check the actual launch instance, which may differ from the cached selection.
         if (instance == null) throw new IllegalArgumentException("SFPEW requires a launch instance");
         File gamedir = instance.getGameDirectory();
         boolean hasAngelica = GameRunner.hasAngelica(gamedir);

         if (!hasAngelica) {
           // Wrap LTW when bundled; otherwise SimpleFPEWrapper falls back to libEGL.so directly.
           if (new File(Tools.NATIVE_LIB_DIR, "libltw.so").exists()) {
             envMap.put("SFPEW_EGL", "libltw.so");
           }
         }
         // If Angelica is present, don't set SFPEW_EGL (Angelica provides its own FPE)
       }

       public String tag() {
         return Renderers.SFPEW_RENDERER;
       }

       public String library() {
         return "libSimpleFPEWrapper.so";
       }

       protected int glesVersion() {
         return 3;
       }
     }
}

package net.kdt.pojavlaunch.utils.jre;

import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_ZINK_PREFER_SYSTEM_DRIVER;

import android.util.ArrayMap;
import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import net.kdt.pojavlaunch.Architecture;
import net.kdt.pojavlaunch.JVersionList;
import net.kdt.pojavlaunch.Logger;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.aerix.bridge.AerixSkinServer;
import net.kdt.pojavlaunch.aerix.bridge.GraphicsBackendFallback;
import net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge;
import net.kdt.pojavlaunch.authenticator.accounts.Account;
import net.kdt.pojavlaunch.game.renderer.def.Renderers;
import net.kdt.pojavlaunch.game.renderer.impl.GLESRenderSpec;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.lifecycle.LaunchDiagnostics;
import net.kdt.pojavlaunch.lifecycle.LifecycleAwareAlertDialog;
import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.multirt.Runtime;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.plugins.LibraryPlugin;
import net.kdt.pojavlaunch.game.renderer.GameRenderer;
import net.kdt.pojavlaunch.game.renderer.RenderSpec;
import net.kdt.pojavlaunch.game.renderer.RendererDefaults;
import net.kdt.pojavlaunch.utils.DateUtils;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.GpuUtils;
import net.kdt.pojavlaunch.utils.GameOptionsUtils;
import net.kdt.pojavlaunch.utils.JREUtils;
import net.kdt.pojavlaunch.utils.JSONUtils;
import net.kdt.pojavlaunch.utils.MCOptionUtils;
import net.kdt.pojavlaunch.utils.OldVersionsUtils;

import java.io.File;
import java.io.IOException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import net.kdt.pojavlaunch.R;

public class GameRunner {
    private static volatile String sPendingServerAddress;

    public static void setPendingServerAddress(String serverAddress) {
        sPendingServerAddress = (serverAddress != null && !serverAddress.trim().isEmpty())
                ? serverAddress.trim()
                : null;
    }

    private static boolean usesQuickPlayMultiplayer(JVersionList.Version versionInfo, String versionId) {
        String candidate = versionInfo != null && versionInfo.inheritsFrom != null
                ? versionInfo.inheritsFrom
                : (versionInfo != null && versionInfo.id != null ? versionInfo.id : versionId);
        if (candidate != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^|[^0-9])1\\.(\\d+)(?:\\.\\d+)?").matcher(candidate);
            if (m.find()) {
                try {
                    return Integer.parseInt(m.group(1)) >= 20;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        try {
            return !DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(versionInfo), 2023, 3, 5);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void appendServerAutoConnectArgs(List<String> launchArgs, JVersionList.Version versionInfo, String versionId) {
        String raw = sPendingServerAddress;
        sPendingServerAddress = null;
        if (raw == null || raw.isEmpty()) return;

        if (usesQuickPlayMultiplayer(versionInfo, versionId)) {
            launchArgs.add("--quickPlayMultiplayer");
            launchArgs.add(raw);
            return;
        }

        String host = raw;
        String port = "25565";
        int lastColon = raw.lastIndexOf(':');
        if (raw.startsWith("[") && raw.indexOf(']') > 0) {
            int close = raw.indexOf(']');
            host = raw.substring(1, close);
            if (close + 1 < raw.length() && raw.charAt(close + 1) == ':') {
                String maybePort = raw.substring(close + 2);
                if (maybePort.matches("\\d{1,5}")) port = maybePort;
            }
        } else if (lastColon > 0 && raw.indexOf(':') == lastColon && lastColon < raw.length() - 1) {
            String maybePort = raw.substring(lastColon + 1);
            if (maybePort.matches("\\d{1,5}")) {
                host = raw.substring(0, lastColon);
                port = maybePort;
            }
        }
        launchArgs.add("--server");
        launchArgs.add(host);
        launchArgs.add("--port");
        launchArgs.add(port);
    }

    /**
     * Optimization mods based on Sodium can mitigate the render distance issue. Check if Sodium
     * or its derivative is currently installed to skip the render distance check.
     * @param gameDir current game directory
     * @return whether sodium or a sodium-based mod is installed
     */
    private static boolean hasSodium(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName();
            if(name.contains("sodium") ||
                    name.contains("embeddium") ||
                    name.contains("rubidium")) return true;
        }
        return false;
    }

    /**
     * Check if Angelica is currently installed to allow usage of LTW
     * @param gameDir current game directory
     * @return whether Angelica is installed
     */
    public static boolean hasAngelica(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName();
            if(name.contains("angelica")) return true;
        }
        return false;
    }

    public static boolean hasReplay(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName().toLowerCase(); //bhai kids protector
            if(name.contains("replay")) return true;
        }
        return false;
    }

    public static boolean hasFfmpeg(Context context) {
        LibraryPlugin ffmpeg = LibraryPlugin.discoverPlugin(context, LibraryPlugin.ID_FFMPEG_PLUGIN);
        return ffmpeg != null;
   }

    public static boolean hasVkMod(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName().toLowerCase(); //bhai kids protector
            if(name.contains("vulkan")) return true;
        }
        return false;
    }

    /**
     * Initialize OpenGL and do checks to see if the GPU of the device is affected by the render
     * distance issue.

     * Currently only checks whether the user has an Adreno GPU capable of OpenGL ES 3.

     * This issue is caused by a very severe limit on the amount of GL buffer names that could be allocated
     * by the Adreno properietary GLES driver.

     * @return whether the GPU is affected by the Large Thin Wrapper render distance issue on vanilla
     */

    private static boolean affectedByRenderDistanceIssue(JVersionList.Version version) throws ParseException {
        if(LauncherPreferences.PREF_USE_ANGLE || LauncherPreferences.PREF_USE_SYSTEM_ANGLE) return false;
        GpuUtils.GLInfo info = GpuUtils.getGlInfo();
        return info.isAdreno() &&
                info.glesMajorVersion >= 3 &&
                // 1.21.5 fixes the RD issue, released on march 25 2025
                DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2025, 2, 25);
    }

    private static boolean checkRenderDistance(JVersionList.Version version, File gamedir) throws ParseException {
        if(!affectedByRenderDistanceIssue(version)) return false;
        if(hasSodium(gamedir)) return false;
        try {
            MCOptionUtils.load();
        }catch (Exception e) {
            Log.e("Tools", "Failed to load config", e);
        }
        int renderDistance = GameOptionsUtils.parseIntDefault(MCOptionUtils.get("renderDistance"),12);
        // 7 is the render distance "magic number" above which MC creates too many buffers
        // for Adreno's OpenGL ES implementation
        return renderDistance > 7;
    }

    private static boolean isGl4esCompatible(JVersionList.Version version) throws Exception{
        return DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2025, 1, 7);
    }

    private static boolean isCompatContext(JVersionList.Version version) throws Exception{
        // Day before the release date of 21w10a, the first OpenGL 3 Core Minecraft version
        return DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2021, 3, 9);
    }

    private static boolean showDialog(AppCompatActivity activity, int message) throws InterruptedException {
        LifecycleAwareAlertDialog.DialogCreator dialogCreator = ((alertDialog, dialogBuilder) ->
                dialogBuilder.setMessage(activity.getString(message))
                        .setCancelable(false)
                        .setPositiveButton(android.R.string.ok, (d, w)->{}));
        return LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator);
    }

    // Autoswitch to provided renderer if supported, otherwise - crash with resId dialog message
    private static void switchRendererIfSupported(boolean support,
                                                  RenderSpec renderer,
                                                  GameRenderer gameRenderer,
                                                  AppCompatActivity activity,
                                                  int resId) throws InterruptedException, IOException {
        if(support) {
            // A compatibility adjustment for Follow Global is for this launch only.
            gameRenderer.setCurrentRenderer(renderer);
        }else {
            showDialog(activity, resId);
            System.exit(0);
        }
    }

    public static void launchGame(final AppCompatActivity activity, Account account,
                                  Instance instance, String versionId, File[] classpath, GameRenderer gameRenderer) throws Throwable {
        if(account.authType == net.kdt.pojavlaunch.authenticator.AuthType.AERIX &&
                (account.aerixOwnerId == null ||
                 !account.aerixOwnerId.equals(net.kdt.pojavlaunch.aerix.social.SocialBackend.myUserId()) ||
                 account.expiresAt <= System.currentTimeMillis() ||
                 account.accessToken == null || !account.accessToken.matches("[0-9a-f]{64}"))) {
            throw new java.io.IOException("Sign in to your Aerix account and renew the game session before launching");
        }
        int freeDeviceMemory = Tools.getFreeDeviceMemory(activity);
        int localeString;
        int freeAddressSpace = Architecture.is32BitsDevice() ? Tools.getMaxContinuousAddressSpaceSize() : -1;
        Log.i("MemStat", "Free RAM: " + freeDeviceMemory + " Addressable: " + freeAddressSpace);
        boolean showAddressMemoryWarning = freeDeviceMemory > freeAddressSpace && freeAddressSpace != -1;
        if(showAddressMemoryWarning) {
            freeDeviceMemory = freeAddressSpace;
            localeString = R.string.address_memory_warning_msg;
        } else {
            localeString = R.string.memory_warning_msg;
        }

        if(LauncherPreferences.PREF_RAM_ALLOCATION > freeDeviceMemory && (showAddressMemoryWarning || LauncherPreferences.PREF_SHOW_MEMORY_WARNING_DIALOG)) {
            int finalDeviceMemory = freeDeviceMemory;
            LifecycleAwareAlertDialog.DialogCreator dialogCreator = (dialog, builder) -> {
                builder.setMessage(activity.getString(localeString, finalDeviceMemory, LauncherPreferences.PREF_RAM_ALLOCATION))
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                        });

                if (!showAddressMemoryWarning) {
                    builder.setNegativeButton(R.string.option_do_not_show_again, (d, w) -> {
                        LauncherPreferences.DEFAULT_PREF.edit().putBoolean("showMemoryWarning", false).apply();
                        Toast.makeText(activity, R.string.notification_permission_toast, Toast.LENGTH_SHORT).show();
                    });
                }
            };


                if (LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator)) {
                    return; // If the dialog's lifecycle has ended, return without
                    // actually launching the game, thus giving us the opportunity
                    // to start after the activity is shown again
                }
            }
        File gamedir = instance.getGameDirectory();
        JVersionList.Version versionInfo = Tools.getVersionInfo(versionId);
        // We don't need the library list, the asset index, client download info for the code below
        versionInfo.libraries = null;
        versionInfo.downloads = null;

        RenderSpec renderer = gameRenderer.getCurrentRenderer();

        // The version decides the renderer unless somebody already did. 1.17 and newer run on LTW,
        // everything below runs on Emesis, and a pick the player made (per instance or globally)
        // still wins - this replaces only the auto-selected default that a version mismatch makes
        // wrong, which is exactly what the compatibility switches below used to band-aid one symptom
        // at a time. Choosing from what is actually packaged means a stripped build is never told to
        // start on a renderer whose libraries it does not carry.
        //
        // The automatic graphics-backend retry has already picked a renderer that can open a window
        // on this device. The rules below would put the failed one back (it is the version default,
        // and Sodium asks for it), which would re-run the failure that just happened, so the retry
        // session keeps what the launcher chose and the marker dies with it.
        boolean fallbackRetry = GraphicsBackendFallback.consumeActiveAtLaunch();
        if(!fallbackRetry && !versionInfo.disableRendererChecks
                && !Tools.isValidString(instance.renderer)
                && RendererDefaults.appliesToAutoSelection(renderer)) {
            String versionDefault = RendererDefaults.launchTagForVersion(versionInfo, versionId);
            RenderSpec defaultSpec = GameRenderer.getKnownRenderer(versionDefault);
            if(defaultSpec != null && renderer != null && !versionDefault.equals(renderer.tag())) {
                Log.i("GameRunner", "Renderer for " + versionId + " is " + versionDefault
                        + " (was " + renderer.tag() + ")");
                Logger.appendToLog("Renderer: " + versionId + " starts on " + versionDefault
                        + " instead of " + renderer.tag());
                // A device that cannot run the version's renderer keeps what it has; the compatibility
                // switches below are the last word on a renderer this device genuinely cannot start.
                if(defaultSpec.compatibleDevice(activity)) {
                    gameRenderer.setCurrentRenderer(defaultSpec);
                    renderer = gameRenderer.getCurrentRenderer();
                }
            }
        }

        // Never silently replace an explicit per-instance choice. Follow Global retains the
        // existing compatibility switches; unsupported explicit choices may fail at runtime.
        if(!fallbackRetry && !versionInfo.disableRendererChecks && !Tools.isValidString(instance.renderer)) {
            // Switch renderer to GL4ES when running a compat context version on LTW
            if(isCompatContext(versionInfo) && !hasAngelica(gamedir) && renderer instanceof GLESRenderSpec.LTWRenderSpec) {
                switchRendererIfSupported(true, GameRenderer.getKnownRenderer(Renderers.GL4ES_RENDERER), gameRenderer, activity, 0);
            }

            boolean isGl4es = renderer instanceof GLESRenderSpec.GL4ESRenderSpec;
            RenderSpec ltw = GameRenderer.getKnownRenderer(Renderers.LTW_RENDERER);
            boolean ltwSupported = ltw != null && ltw.compatibleDevice(activity);
            // Block Sodium / Flashback from running with GL4ES on 1.17+ (both require OpenGL 3.2+)
            if(!isCompatContext(versionInfo) && isGl4es && (hasSodium(gamedir) || net.kdt.pojavlaunch.aerix.bridge.AerixFlashbackBridge.hasFlashback(gamedir))) {
                switchRendererIfSupported(ltwSupported, ltw, gameRenderer, activity, R.string.compat_sodium_not_supported);
            }

            // Switch renderer to LTW when running 1.21.5+
            if(!isGl4esCompatible(versionInfo) && isGl4es) {
                switchRendererIfSupported(ltwSupported, ltw, gameRenderer, activity, R.string.compat_version_not_supported);
            }
        }

        renderer = gameRenderer.getCurrentRenderer();
        boolean isLtw = renderer instanceof GLESRenderSpec.LTWRenderSpec;

        if(isLtw && checkRenderDistance(versionInfo, gamedir)) {
            if(showDialog(activity, R.string.ltw_render_distance_warning_msg)) return;
            // If the code goes here, it means that the user clicked "OK". Fix the render distance.
            try {
                MCOptionUtils.set("renderDistance", "7");
                MCOptionUtils.save();
            }catch (Exception e) {
                Log.e("Tools", "Failed to fix render distance setting", e);
            }
        }

        GameOptionsUtils.fixOptions(isLtw);

        if(isLtw && GpuUtils.getGlInfo().forcedMsaa) {
            if(showDialog(activity, R.string.ltw_4x_msaa_warning_msg)) return;
        }

        int requiredJavaVersion = 8;
        if(versionInfo.javaVersion != null) requiredJavaVersion = versionInfo.javaVersion.majorVersion;
        requiredJavaVersion = ModJavaRequirements.minimumJava(gamedir, requiredJavaVersion);
        Log.i("GameRunner", "Minimum Java including enabled mod requirements: " + requiredJavaVersion);

        Runtime runtime = MultiRTUtils.forceReread(pickRuntime(instance, requiredJavaVersion));

        // Pre-process specific files
        disableSplash(gamedir);
        List<String> launchArgs = getMoJsonClientArgs(account, versionInfo, gamedir);
        appendServerAutoConnectArgs(launchArgs, versionInfo, versionId);

        // Select the appropriate openGL version
        OldVersionsUtils.selectOpenGlVersion(versionInfo);

        ArrayList<String> launchClassPath = new ArrayList<>(classpath.length);
        for(int i = 0; i < classpath.length; i++) {
            File classpathEntry = classpath[i];
            String entryPath = classpathEntry.getAbsolutePath();
            if(!classpathEntry.exists()) {
                Log.w("GameRunner", "Skipped classpath entry " + entryPath + " because it is missing");
            }
            launchClassPath.add(entryPath);
            // Unreference the classpath entry to avoid retaining it on heap
            classpath[i] = null;
        }
        launchClassPath.trimToSize();

        List<String> javaArgList = new ArrayList<>();

        if (versionInfo.logging != null && versionInfo.logging.client != null && versionInfo.logging.client.file != null) {
            String configFile = Tools.DIR_DATA + "/security/" + versionInfo.logging.client.file.id.replace("client", "log4j-rce-patch");
            if (!new File(configFile).exists()) {
                configFile = Tools.DIR_GAME_NEW + "/" + versionInfo.logging.client.file.id;
            }
            javaArgList.add("-Dlog4j.configurationFile=" + configFile);
        }

        versionInfo.logging = null;

        File versionSpecificNativesDir = new File(Tools.DIR_CACHE, "natives/"+versionId);
        if(versionSpecificNativesDir.exists()) {
            String dirPath = versionSpecificNativesDir.getAbsolutePath();
            javaArgList.add("-Djava.library.path="+dirPath+":"+Tools.NATIVE_LIB_DIR);
            javaArgList.add("-Djna.boot.library.path="+dirPath);
            // Sometimes, the game can extract natives itself onto this path
            javaArgList.add("-Dorg.lwjgl.librarypath="+dirPath);
        } else {
            // Versions like 26.4 declare no extractable natives, so the version-specific
            // directory never exists. Without this the JVM would get no -Djava.library.path
            // at all (the version JSON's own value is stripped by shouldSkipArg) and LWJGL
            // could not load liblwjgl.so from the launcher's native directory.
            javaArgList.add("-Djava.library.path="+Tools.NATIVE_LIB_DIR);
        }

        File lwjglExtractDir = new File(Tools.DIR_CACHE, "lwjgl_native/"+versionId);
        FileUtils.ensureDirectory(lwjglExtractDir);
        javaArgList.add("-Dorg.lwjgl.system.SharedLibraryExtractPath="+lwjglExtractDir.getAbsolutePath());

        // The account's skin and cape only reach the game this way: the game reads its own profile
        // from the session service, so the launcher serves that profile (with the skin, cape and arm
        // model) from a loopback endpoint and points the shipped authlib-injector at it. With nothing
        // equipped this adds nothing and the launch is unchanged.
        javaArgList.addAll(AerixSkinServer.launchArguments(activity, account));
        addAuthlibInjectorArgs(javaArgList, account);

        mergeMoJsonArgs(javaArgList, getMoJsonJvmArgs(versionId));

        versionInfo.arguments = null;
        versionInfo.minecraftArguments = null;
        versionInfo.assets = null;
        versionInfo.assetIndex = null;

        javaArgList.addAll(JREUtils.parseJavaArguments(instance.getLaunchArgs()));

        Map<String, String> versionEnvMap = versionInfo.environment;

        // TODO: this should be decoupled from GameRunner completely
        gameRenderer.setupEnvironment(activity, instance);
        JREUtils.setGameEnvironment(activity, versionEnvMap);
        JREUtils.chdir(instance.getGameDirectory().getAbsolutePath());

        if(!gameRenderer.maybeSetupRenderer()) {
            int message = Tools.isValidString(instance.renderer)
                    ? R.string.aerix_instance_renderer_unavailable : R.string.gr_err_renderer_load_Failed;
            if(showDialog(activity, message)) return;
            System.exit(0);
        }
        // A renderer plugin may ship its own OpenGL library; built-in renderers keep the shim.
        // LWJGL loads this while the game window is being created, and a path that does not
        // resolve takes the whole launch down with an UnsatisfiedLinkError on the render thread,
        // so the renderer is only used when its library is really on disk.
        RenderSpec activeRenderer = gameRenderer.getLaunchableRenderer();
        if (activeRenderer == null) {
            if (showDialog(activity, R.string.aerix_instance_renderer_unavailable)) return;
            System.exit(0);
            return;
        }
        Logger.appendToLog("LWJGL OpenGL library: " + activeRenderer.glLibraryPath()
                + " (renderer " + activeRenderer.name() + ")");
        javaArgList.add("-Dorg.lwjgl.opengl.libname=" + activeRenderer.glLibraryPath());
        javaArgList.add("-Dorg.lwjgl.freetype.libname="+ Tools.NATIVE_LIB_DIR+"/libfreetype.so");
        net.kdt.pojavlaunch.aerix.bridge.AerixFlashbackBridge.appendLaunchArgs(activity, gamedir, javaArgList);
        // Renderer plugins that pick a compatibility core by game version read this property
        // (Emesis does), so state the version instead of letting them guess from the classpath.
        // The value must be the *game* version, not the profile id: loader profiles are named
        // "fabric-loader-0.19.5-26.3" and a core picker that reads the first version-like number
        // sees the loader's 0.x and boots the pre-1.x compatibility core - which cannot run 26.3
        // at all, so the chosen renderer "does not work in 26.3". ClientVersions.resolve skips a
        // loader's 0.x exactly for this and answers "26.3".
        if (versionId != null && !versionId.isEmpty()) {
            String rendererGameVersion = net.kdt.pojavlaunch.aerix.client.ClientVersions.resolve(versionId, versionId);
            javaArgList.add("-Dpojav.mc.version=" + rendererGameVersion);
            if (activeRenderer instanceof net.kdt.pojavlaunch.aerix.bridge.AerixRendererPlugin
                    || activeRenderer instanceof net.kdt.pojavlaunch.game.renderer.impl.EmesisRenderSpec) {
                // The same value as an environment variable: a plugin reads /proc/self/cmdline for
                // the -D form, and that file holds the application's command line, not the JVM
                // arguments of an in-process VM. Without it the plugin cannot tell which core to
                // use and falls back to its own default.
                try {
                    android.system.Os.setenv("pojav.mc.version", rendererGameVersion, true);
                    android.system.Os.setenv("emesis.mc.version", rendererGameVersion, true);
                } catch (android.system.ErrnoException error) {
                    Log.w("GameRunner", "Could not state the game version to the renderer", error);
                }
            }
        }

        final int requestedMemoryMb = InstanceMemory.effectiveMb(instance.jvmArgs, LauncherPreferences.PREF_RAM_ALLOCATION);
        // A heap the device cannot honour is worse than a smaller one: the launcher process, the GL
        // driver and Android are all still in this memory. Clamp, and say so - the old toast just
        // announced whatever the slider had been dragged to.
        final int launchMemoryMb = LaunchMemory.clamp(activity, requestedMemoryMb);
        final int deviceRamMb = net.kdt.pojavlaunch.Tools.getTotalDeviceMemory(activity);
        JavaRunner.setLowRamDevice(deviceRamMb > 0 && deviceRamMb <= 4096);
        final boolean clamped = launchMemoryMb != requestedMemoryMb;
        Logger.appendToLog("Java heap allocation: " + launchMemoryMb + " MB" +
                (InstanceMemory.overrideMb(instance.jvmArgs) > 0 ? " (instance override)" : " (launcher default)") +
                (clamped ? " (reduced from " + requestedMemoryMb + " MB; device has " + deviceRamMb
                        + " MB total and needs room for the renderer)" : "") + "\n");
        activity.runOnUiThread(() -> Toast.makeText(activity, activity.getString(
                clamped ? R.string.autoram_capped_msg : R.string.autoram_info_msg,
                launchMemoryMb, deviceRamMb), Toast.LENGTH_LONG).show());

        Log.i("GameRunner", "Starting Minecraft");

        String mainClass = versionInfo.mainClass;

        try {
            LaunchDiagnostics.mark(activity, "Starting Java VM (" + runtime.name + ", " + launchMemoryMb + " MB)");
            // Big-core scheduling: pin the game's main thread - and every thread it spawns - to
            // the big cores when the player asked for it. The same pin the in-game booster's
            // CPU Boost switch throws through pojavexec's affinity set.
            if (net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_BIG_CORE_AFFINITY) {
                net.kdt.pojavlaunch.aerix.booster.AerixGameBooster.pinBigCores();
            }
            // Performance tuner: declare the game mode to the OS, shedule thermal degradation on
            // hot devices, and warm shader caches into the page cache before the first frame.
            net.kdt.pojavlaunch.aerix.perf.AerixPerfTuner.rememberContext(activity);
            net.kdt.pojavlaunch.aerix.perf.AerixPerfTuner.applyAtLaunch(activity, instance.getGameDirectory());
            JavaRunner.nativeSetupExit(activity);
            JavaRunner.startJvm(runtime, javaArgList, launchClassPath, mainClass, launchArgs, launchMemoryMb);
        }catch (VMLoadException e) {
            LaunchDiagnostics.fail(activity, "Stopped: Java VM failed to load", e);
            LifecycleAwareAlertDialog.DialogCreator dialogCreator = (dialog, builder) ->
                builder.setMessage(e.toString(activity)).setPositiveButton(android.R.string.ok, (d, w)->{});

            if(LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator)) {
                return;
            }
        }

        // The game runs in its own process (AndroidManifest: android:process=":game"), so this is
        // where that process ends. The launcher has to be asked back *before* the kill, and with a
        // gap, or Android drops the request and the launcher never returns - see
        // Tools.RELAUNCH_GRACE_MS. Every other exit path out of this process already waited
        // (PojavLaunchBridge, GameActivity.switchAccount); this one, which is the path every normal
        // game exit takes, did not.
        //
        // A launch that died because the graphics backend could not open a window comes back
        // instead: the launcher consumes the pending flag, moves to a renderer that opens a window
        // here and starts the game again. Only an automatic renderer that has a replacement arms
        // it, and only once per session chain, so a device that genuinely cannot start the version
        // on any renderer ends normally with the game's own dialog.
        RenderSpec failedRenderer = activeRenderer;
        if (!GraphicsBackendFallback.isRetrySession()
                && failedRenderer != null
                && RendererDefaults.appliesToAutoSelection(failedRenderer)
                && GraphicsBackendFallback.fallbackRendererTag(failedRenderer.tag()) != null
                && GraphicsBackendFallback.latestLogFailedToOpenWindow()) {
            Logger.appendToLog("Aerix: graphics backend failed to open a window under "
                    + failedRenderer.name() + "; asking the launcher to retry on the compatibility renderer");
            GraphicsBackendFallback.writePending(failedRenderer.tag());
            Tools.restartLauncherActivityAndLaunchThenExit(activity, null);
            return;
        }
        Tools.restartLauncherActivityThenExit(activity);
    }

    private static void disableSplash(File dir) {
        File configDir = new File(dir, "config");
        if(FileUtils.ensureDirectorySilently(configDir)) {
            File forgeSplashFile = new File(dir, "config/splash.properties");
            String forgeSplashContent = "enabled=true";
            try {
                if (forgeSplashFile.exists()) {
                    forgeSplashContent = Tools.read(forgeSplashFile.getAbsolutePath());
                }
                if (forgeSplashContent.contains("enabled=true")) {
                    Tools.write(forgeSplashFile,
                            forgeSplashContent.replace("enabled=true", "enabled=false"));
                }
            } catch (IOException e) {
                Log.w(Tools.APP_NAME, "Could not disable Forge 1.12.2 and below splash screen!", e);
            }
        } else {
            Log.w(Tools.APP_NAME, "Failed to create the configuration directory");
        }
    }

    private static void addAuthlibInjectorArgs(List<String> javaArgList, Account account) {
        String injectorUrl = account.authType.injectorUrl;
        if(injectorUrl == null) return;
        javaArgList.add("-javaagent:"+Tools.DIR_DATA+"/authlib-injector/authlib-injector.jar="+injectorUrl);
    }

    // Skip setting essential flags from the version JSON as we already override them
    private static boolean shouldSkipArg(String arg) {
        final String[] args = {
                "-Djava.library.path=",
                "-Djna.tmpdir=",
                "-Dorg.lwjgl.system.SharedLibraryExtractPath=",
                "-Dio.netty.native.workdir="
        };
        for(String s : args) {
            if(arg.startsWith(s)) return true;
        }
        return false;
    }

    private static void mergeMoJsonArgs(List<String> userArgs, List<String> moJsonArgs) {
        for(String arg : moJsonArgs) {
            if(shouldSkipArg(arg)) continue;
            userArgs.add(arg);
        }
    }

    private static List<String> getMoJsonJvmArgs(String versionName) {
        JVersionList.Version versionInfo = Tools.getVersionInfo(versionName, true);
        // Parse Forge 1.17+ additional JVM Arguments
        if (versionInfo.arguments == null || versionInfo.arguments.jvm == null) {
            return Collections.emptyList();
        }

        Map<String, String> varArgMap = new ArrayMap<>();
        varArgMap.put("classpath_separator", ":");
        varArgMap.put("library_directory", Tools.DIR_HOME_LIBRARY);
        varArgMap.put("version_name", versionInfo.id);
        varArgMap.put("natives_directory", Tools.NATIVE_LIB_DIR);

        List<String> clientVmArgs = new ArrayList<>();
        if (versionInfo.arguments != null) {
            for (Object arg : versionInfo.arguments.jvm) {
                if (arg instanceof String) {
                    clientVmArgs.add((String) arg);
                } //TODO: implement (?maybe?)
            }
        }
        return JSONUtils.insertJSONValueList(clientVmArgs, varArgMap);
    }

    private static List<String> getMoJsonClientArgs(Account profile, JVersionList.Version versionInfo, File gameDir) {
        String username = profile.username;
        String versionName = versionInfo.id;
        if (versionInfo.inheritsFrom != null) {
            versionName = versionInfo.inheritsFrom;
        }

        String userType = "mojang";
        try {
            Date creationDate = DateUtils.getOriginalReleaseDate(versionInfo);
            // Minecraft 22w43a which adds chat reporting (and signing) was released on
            // 26th October 2022. So, if the date is not before that (meaning it is equal or higher)
            // change the userType to MSA to fix the missing signature
            if(creationDate != null && !DateUtils.dateBefore(creationDate, 2022, 9, 26)) {
                userType = "msa";
            }
        }catch (ParseException e) {
            Log.e("CheckForProfileKey", "Failed to determine profile creation date, using \"mojang\"", e);
        }


        String effectiveToken = PojavAccountBridge.effectiveAccessToken(profile);
        String effectiveUuid = PojavAccountBridge.effectiveProfileId(profile).replace("-", "");

        Map<String, String> varArgMap = new ArrayMap<>();
        varArgMap.put("auth_session", effectiveToken); // For legacy versions of MC
        varArgMap.put("auth_access_token", effectiveToken);
        varArgMap.put("auth_player_name", username);
        varArgMap.put("auth_uuid", effectiveUuid);
        varArgMap.put("auth_xuid", profile.xuid);
        varArgMap.put("assets_root", Tools.ASSETS_PATH);
        varArgMap.put("assets_index_name", versionInfo.assets);
        varArgMap.put("game_assets", Tools.ASSETS_PATH);
        varArgMap.put("game_directory", gameDir.getAbsolutePath());
        varArgMap.put("user_properties", "{}");
        varArgMap.put("user_type", userType);
        varArgMap.put("version_name", versionName);
        varArgMap.put("version_type", versionInfo.type);

        List<String> clientArgs = new ArrayList<>();
        if (versionInfo.arguments != null && versionInfo.arguments.game != null) {
            // Support Minecraft 1.13+
            for (Object arg : versionInfo.arguments.game) {
                if (arg instanceof String) {
                    clientArgs.add((String) arg);
                } //TODO: implement else clause
            }
        }
        if(versionInfo.minecraftArguments != null){
            clientArgs.addAll(splitAndFilterEmpty(versionInfo.minecraftArguments));
        }
        return JSONUtils.insertJSONValueList(clientArgs, varArgMap);
    }

    private static List<String> splitAndFilterEmpty(String argStr) {
        List<String> strList = new ArrayList<>();
        for (String arg : argStr.split(" ")) {
            if (!arg.isEmpty()) {
                strList.add(arg);
            }
        }
        return strList;
    }

    public static @NonNull String pickRuntime(Instance instance, int targetJavaVersion) {
        String runtime = Tools.getSelectedRuntime(instance);
        String profileRuntime = instance.selectedRuntime;
        Runtime pickedRuntime = MultiRTUtils.read(runtime);
        if(runtime == null || pickedRuntime.javaVersion == 0 || pickedRuntime.javaVersion < targetJavaVersion) {
            String preferredRuntime = MultiRTUtils.getNearestJreName(targetJavaVersion);
            if(preferredRuntime == null) throw new RuntimeException("Failed to autopick runtime!");
            if(profileRuntime != null) {
                instance.selectedRuntime = preferredRuntime;
                instance.maybeWrite();
            }
            runtime = preferredRuntime;
        }
        return runtime;
    }
}

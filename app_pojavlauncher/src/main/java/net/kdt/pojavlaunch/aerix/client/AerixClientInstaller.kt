package net.kdt.pojavlaunch.aerix.client

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.social.SocialRealtime
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.InstanceIconProvider
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.modloaders.FabriclikeUtils
import okhttp3.Request
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class ClientVersionSpec(
    val mcVersion: String,
    val label: String,
    val summary: String
)

data class ClientModEntry(
    val slug: String,
    val title: String,
    val category: String
)

object AerixClientInstaller {

    private const val USER_AGENT =
        "entitybrian69-bit/Aerix-launcher/aerix-client (https://github.com/entitybrian69-bit/Aerix-launcher)"

    // JVM defaults adapt to the actual heap and runtime. Do not force large fixed G1 regions
    // or blanket GC flags on mobile; preserve custom flags on existing instances.
    private const val TUNED_CLIENT_JVM_ARGS = ""

    val availableVersions: List<ClientVersionSpec> = ClientVersions.RELEASES.map { version ->
        ClientVersionSpec(version, "Aerix Client $version", if (ClientVersions.modern(version))
            "Experimental · Java 25 · cape animation needs device testing · time/weather overrides unavailable" else "Fabric · version-matched optimization mods")
    }

    var isInstalling by mutableStateOf(false)
        private set
    var installingVersion by mutableStateOf<String?>(null)
        private set
    var progressFraction by mutableFloatStateOf(0f)
        private set
    var statusHeadline by mutableStateOf("")
        private set
    var statusDetail by mutableStateOf("")
        private set
    var lastError by mutableStateOf<String?>(null)
        private set
    /** "Update my mods" is on the network: one at a time, and the pill says so while it runs. */
    var isUpdatingMods by mutableStateOf(false)
        private set
    var modUpdateState by mutableStateOf("")
        private set

    fun instanceNameFor(mcVersion: String): String = "Aerix Client $mcVersion"

    /**
     * Which game folders the launcher manages: the Aerix Client bundle plus Fabric/Quilt-family
     * instances. Vanilla and Forge/NeoForge are deliberately untouched, because pushing launcher
     * assets into a loader that cannot use them is how a working instance gets broken.
     */
    @JvmStatic
    fun isManagedInstance(instance: Instance?): Boolean {
        if (instance == null) return false
        if (instance.isAerixClient) return true
        val id = instance.versionId.orEmpty().lowercase()
        val name = instance.name.orEmpty().lowercase()
        return id.contains("fabric") || id.contains("quilt") ||
            name.startsWith("fabric ") || name.startsWith("quilt ") ||
            name.startsWith("legacy fabric")
    }

    fun findInstalledClientInstance(mcVersion: String? = null): Instance? =
        findInstalledClientInstance(mcVersion, runCatching { Instances.loadAllInstances() }.getOrDefault(emptyList()))

    fun findInstalledClientInstance(mcVersion: String?, list: List<Instance>): Instance? = runCatching {
        if (mcVersion.isNullOrBlank()) {
            list.firstOrNull { it.isAerixClient }
                ?: list.firstOrNull { it.name?.startsWith("Aerix Client", ignoreCase = true) == true }
        } else {
            val expectedName = instanceNameFor(mcVersion)
            list.firstOrNull { inst ->
                inst.isAerixClient && (
                    inst.name.equals(expectedName, ignoreCase = true) ||
                        ClientVersions.resolve(inst.versionId, "") == mcVersion
                )
            } ?: list.firstOrNull { inst ->
                inst.name.equals(expectedName, ignoreCase = true)
            }
        }
    }.getOrNull()

    /**
     * Pure Competitive FPS + 3D Waving Capes stack (Iris removed so mobile GPUs run at full speed!).
     */
    fun buildModListForVersion(mcVersion: String): List<ClientModEntry> {
        val out = ArrayList<ClientModEntry>()
        out += ClientModEntry("fabric-api", "Fabric API", "Core")
        out += ClientModEntry("sodium", "Sodium", "Chunk rendering")
        if (ClientVersions.supportsPodium(mcVersion)) {
            out += ClientModEntry("podium", "Podium", "Sodium / Android compatibility")
        }
        out += ClientModEntry("lithium", "Lithium", "Tick optimization")
        out += ClientModEntry("ferrite-core", "FerriteCore", "Memory optimization")
        out += ClientModEntry("immediatelyfast", "ImmediatelyFast", "Entity & HUD Batching")
        out += ClientModEntry("entityculling", "EntityCulling", "Wall Occlusion FPS")
        out += ClientModEntry("cull-leaves", "Cull Leaves", "Hidden leaf faces")
        out += ClientModEntry("moreculling", "More Culling", "Extra view culling")
        out += ClientModEntry("modernfix", "ModernFix", "Loading & memory")
        out += ClientModEntry("krypton", "Krypton", "Fast Netty Stack")
        out += ClientModEntry("memoryleakfix", "MemoryLeakFix", "Leak fixes")
        out += ClientModEntry("noisium", "Noisium", "World generation speed")
        if (mcVersion == "1.16.5" || mcVersion == "1.18.2" || mcVersion == "1.19.4") {
            out += ClientModEntry("lazydfu", "LazyDFU", "Startup optimization")
            out += ClientModEntry("starlight", "Starlight", "Lighting Engine")
        }
        out += ClientModEntry("wavey-capes", "WaveyCapes", "3D Waving Capes")
        out += ClientModEntry("modmenu", "Mod Menu", "Client UI")
        out += ClientModEntry("appleskin", "AppleSkin", "Saturation")
        out += ClientModEntry("logical-zoom", "Logical Zoom", "Zoom")
        return out
    }

    /**
     * Upgrades an already-installed Client instance right before Launch so users immediately get
     * `wavey-capes`, `immediatelyfast`, `iris` removal, `AERIX CLIENT` title logo, `images.jpeg`
     * forest background, and genuine vanilla animated gear!
     */
    suspend fun syncExistingInstanceForLaunch(context: Context, instance: Instance, mcVersion: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val gameDir = instance.gameDirectory.apply { mkdirs() }
                val modsDir = File(gameDir, "mods").apply { mkdirs() }
                migrateLegacyClientIcon(context, instance)
                if (instance.jvmArgs.isNullOrBlank()) {
                    instance.argsMode = Instance.ARGS_MODE_MERGE_DEFAULT_FIRST
                    instance.jvmArgs = TUNED_CLIENT_JVM_ARGS
                    instance.write()
                }
                // Ensure essential new upgrade jars exist even on older installs
                for (slug in listOf("wavey-capes", "immediatelyfast", "entityculling")) {
                    runCatching { ensureModrinthJar(modsDir, slug, mcVersion, depth = 0) }
                }
                if (ClientVersions.supportsPodium(mcVersion)) {
                    runCatching { ensurePodiumAndSodium(modsDir, mcVersion) }.onFailure { error ->
                        android.util.Log.w("AerixClient", "Podium unavailable", error)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            android.widget.Toast.makeText(context, "Podium / Sodium unavailable for $mcVersion: ${error.message}", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
                ensureWaveyCapes(modsDir, mcVersion)
                AerixClientPackGenerator.ensurePackUpToDate(context, gameDir, mcVersion)
            }
        }

    /**
     * Fast synchronous local-only sync safe to call inside `GameActivity.onCreate` (`attachForInstance`)
     * right after Pojav's `MinecraftDownloader` has verified `<mcVersion>.jar` on disk!
     */
    @JvmStatic
    fun syncLocalAssetsAtGameStart(context: Context, instance: Instance) {
        runCatching {
            val gameDir = instance.gameDirectory?.apply { mkdirs() } ?: return
            File(gameDir, "mods").apply { mkdirs() }
            migrateLegacyClientIcon(context, instance)
            val mcVer = AerixClientPackGenerator.resolveMcVersionFromInstance(
                instance.versionId ?: instance.name,
                AerixClientStore.selectedClientVersion
            )
            // The launcher's own half of the Client features. This is a copy out of the APK, so it
            // costs a few milliseconds and is what makes capes, Fullbright and ZOOM work at all.
            AerixClientModBridge.installIfNeeded(context, gameDir)
            // A session that ended while boosted or zoomed must not keep those numbers.
            runCatching { ClientLiveOptionsBridge.restoreAtLaunch(gameDir) }.onFailure { error ->
                android.util.Log.w("AerixClient", "Could not restore live options", error)
            }
            ClientLiveOptionsBridge.activeGameDir = gameDir
            ClientLiveOptionsBridge.syncAll(gameDir)
            // Third-party mod repair needs Modrinth. It used to run here, which is why a launch could
            // hang on a slow connection - and a modpack's own mod set must not be second-guessed.
            if (instance.modpackSource == null) scheduleThirdPartyModRepair(context, gameDir, mcVer)
            AerixClientPackGenerator.ensurePackUpToDate(context, gameDir, mcVer)
            ClientVisualBridge.sync(gameDir)
            runCatching { ClientAdaptiveBridge.restoreAtLaunch(gameDir) }.onFailure { error ->
                android.util.Log.w("AerixClient", "Could not restore adaptive render distance", error)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, "Adaptive distance recovery failed: ${error.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            ClientPerformanceSettings.init(context)
            ClientPerformanceSettings.applyAtLaunch(gameDir, mcVer)
            runCatching { ClientInstanceOptions.applyAtLaunch(gameDir) }.onFailure { error ->
                android.util.Log.w("AerixClient", "Queued options could not be applied", error)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, "Queued Client options were not applied: ${error.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /**
     * Third-party mod repair needs Modrinth, so it never runs on the launch path: an unreachable
     * network used to freeze the boot screen here, and a modpack's own mod set must not be
     * second-guessed by us at all (it is what conflicts with a player's pack).
     */
    private fun scheduleThirdPartyModRepair(context: Context, gameDir: File, mcVer: String) {
        val app = context.applicationContext
        val worker = Thread {
            runCatching {
                val modsDir = File(gameDir, "mods").apply { mkdirs() }
                runCatching { ensureWaveyCapes(modsDir, mcVer) }
                    .onFailure { error -> android.util.Log.w("AerixClient", "Waving cape mod unavailable", error) }
            if (ClientVersions.supportsPodium(mcVer)) {
                runCatching { ensurePodiumAndSodium(modsDir, mcVer) }
                    .onFailure { error -> android.util.Log.w("AerixClient", "Podium unavailable", error) }
            }
            // The curated performance pack rides the same repair pass: memory, loading and culling
            // optimizations on top of the FPS stack. Skipped for a modpack's own mod set.
            if (net.kdt.pojavlaunch.aerix.perf.AerixPerfTuner.modPackEnabled(context)) {
                runCatching { ensurePerfPack(modsDir, mcVer) }
                    .onFailure { error -> android.util.Log.w("AerixClient", "Perf mod pack unavailable", error) }
            }
            }
        }
        worker.name = "Aerix-ModRepair"
        worker.isDaemon = true
        worker.start()
    }

    /** The curated performance pack: memory, loading and culling optimizations on top of FPS mods. */
    private val PERF_PACK = listOf(
        "ferrite-core" to "FerriteCore",
        "modernfix" to "ModernFix",
        "cull-leaves" to "Cull Leaves",
        "moreculling" to "More Culling",
        "krypton" to "Krypton",
        "memoryleakfix" to "MemoryLeakFix",
        "noisium" to "Noisium"
    )

    /**
     * Best-effort install of every pack mod for this Minecraft version. A mod the version has no
     * build for is skipped silently; one already in the folder is never overwritten. Returns the
     * display names present afterwards.
     */
    fun ensurePerfPack(modsDir: File, mcVersion: String): List<String> {
        val present = ArrayList<String>()
        for ((slug, name) in PERF_PACK) {
            runCatching { ensureModrinthJar(modsDir, slug, mcVersion, 0) }
            val key = slug.replace("-", "")
            val installed = modsDir.listFiles()?.any { f ->
                f.isFile && f.extension.equals("jar", true) &&
                    f.name.replace("-", "").replace("_", "").lowercase().contains(key)
            } == true
            if (installed) present += name
        }
        return present
    }

    /** The Performance tab's "install now" button: targets the installed Aerix Client instance. */
    @JvmStatic
    fun installPerfPackNow(context: Context): Result<String> = runCatching {
        val instances = net.kdt.pojavlaunch.instances.Instances.loadAllInstances()
        val instance = findInstalledClientInstance(null, instances)
            ?: error("No Aerix Client instance yet - install the Aerix Client first")
        val gameDir = instance.gameDirectory.apply { mkdirs() }
        val modsDir = File(gameDir, "mods").apply { mkdirs() }
        val mcVer = AerixClientPackGenerator.resolveMcVersionFromInstance(
            instance.versionId ?: instance.name,
            AerixClientStore.selectedClientVersion
        )
        val present = ensurePerfPack(modsDir, mcVer)
        if (present.isEmpty()) "No pack build matched Minecraft $mcVer"
        else "Performance pack ready: " + present.joinToString(", ")
    }

    /**
     * "Update my mods": the player asked, so this is the one moment the launcher writes jars a
     * player could have chosen themselves into an instance folder it does not own.
     *
     * A pack instance is held to the two files the Client features cannot work without - our own
     * bridge mod and Fabric API - and even those are only added when missing: the pack's author
     * picked its mods, and replacing their version-matched Sodium with ours is a crash on launch.
     * An instance the launcher built gets the whole curated list refreshed to the newest file for
     * its version. Nothing calls this except the button, and the summary says what actually moved,
     * so a Modrinth that did not answer cannot be mistaken for "up to date".
     */
    suspend fun updateOwnMods(context: Context, instance: Instance): Result<String> = withContext(Dispatchers.IO) {
        if (isUpdatingMods)
            return@withContext Result.failure(IllegalStateException("A mod update is already running"))
        isUpdatingMods = true
        modUpdateState = "Asking Modrinth…"
        try {
            val gameDir = instance.gameDirectory
                ?: return@withContext Result.failure(IllegalStateException("This instance has no folder of its own"))
            val modsDir = File(gameDir, "mods").apply { mkdirs() }
            val mcVer = AerixClientPackGenerator.resolveMcVersionFromInstance(
                instance.versionId ?: instance.name, AerixClientStore.selectedClientVersion
            )
            val fromPack = instance.modpackSource != null
            val bridgeOk = runCatching { AerixClientModBridge.installIfNeeded(context, gameDir) }.isSuccess
            val curated = buildModListForVersion(mcVer)
            val wanted = if (fromPack) curated.filter { it.slug == "fabric-api" } else curated
            val updated = ArrayList<String>()
            val current = ArrayList<String>()
            val missing = ArrayList<String>()
            wanted.forEachIndexed { index, entry ->
                modUpdateState = "${index + 1}/${wanted.size} · ${entry.title}"
                val before = jarNamesFor(modsDir, entry.slug)
                val ok = runCatching {
                    ensureModrinthJar(modsDir, entry.slug, mcVer, depth = 0, force = !fromPack)
                }.getOrDefault(false)
                val after = jarNamesFor(modsDir, entry.slug)
                when {
                    !ok -> missing += entry.title
                    after != before -> updated += entry.title
                    else -> current += entry.title
                }
            }
            val summary = buildString {
                append(
                    if (bridgeOk) "Aerix Client mod written to the instance"
                    else "Aerix Client mod could NOT be written"
                )
                if (fromPack) append(" · a modpack keeps its own mods: only missing files were added")
                if (updated.isNotEmpty()) append(" · updated: ").append(updated.joinToString(", "))
                if (current.isNotEmpty()) append(" · already current: ").append(current.size)
                if (missing.isNotEmpty()) append(" · unavailable for $mcVer: ").append(missing.joinToString(", "))
            }
            modUpdateState = summary
            if (!bridgeOk) Result.failure(IllegalStateException(summary)) else Result.success(summary)
        } finally {
            isUpdatingMods = false
        }
    }

    /** The jars of one project in the mods folder, so an update can tell new from unchanged. */
    private fun jarNamesFor(modsDir: File, slug: String): Set<String> {
        val key = slug.replace("-", "").replace("_", "").lowercase()
        return modsDir.listFiles()?.filter { file ->
            file.isFile && file.extension.equals("jar", true) &&
                file.name.replace("-", "").replace("_", "").lowercase().contains(key)
        }?.map { it.name }?.toSet() ?: emptySet()
    }

    suspend fun installClientVersion(context: Context, mcVersion: String): Result<Instance> =
        withContext(Dispatchers.IO) {
            if (isInstalling) {
                return@withContext Result.failure(IllegalStateException("Download already in progress"))
            }
            isInstalling = true
            installingVersion = mcVersion
            lastError = null
            progressFraction = 0.05f
            statusHeadline = "Resolving Fabric Loader ($mcVersion)..."
            statusDetail = "Connecting to Fabric Meta"

            runCatching {
                AerixClientStore.init(context)
                AerixClientStore.selectedClientVersion = mcVersion
                AerixClientStore.persist()

                val loaders = FabriclikeUtils.FABRIC_UTILS.downloadLoaderVersions(mcVersion)
                    ?: error("Could not reach Fabric Meta server. Check your internet connection.")
                if (loaders.isEmpty()) error("No Fabric loaders returned for $mcVersion")
                val pickedLoader = loaders.firstOrNull { it.stable } ?: loaders.first()

                progressFraction = 0.16f
                statusHeadline = "Downloading Fabric ${pickedLoader.version} ($mcVersion)..."
                statusDetail = "Writing version profile"
                val fabricVersionId = FabriclikeUtils.FABRIC_UTILS.install(mcVersion, pickedLoader.version)
                    ?: error("Failed to download Fabric $mcVersion profile.")

                progressFraction = 0.26f
                statusHeadline = "Preparing ${instanceNameFor(mcVersion)}..."
                statusDetail = "Configuring high-FPS client directory"

                val existing = findInstalledClientInstance(mcVersion)
                val targetName = instanceNameFor(mcVersion)
                val folderSlug = "aerix_client_${mcVersion.replace('.', '_')}"
                val clientInstance: Instance = if (existing != null) {
                    existing.versionId = fabricVersionId
                    existing.isAerixClient = true
                    existing.sharedData = false
                    if (existing.name.isNullOrBlank()) {
                        existing.name = targetName
                    }
                    if (existing.jvmArgs.isNullOrBlank()) {
                        existing.argsMode = Instance.ARGS_MODE_MERGE_DEFAULT_FIRST
                        existing.jvmArgs = TUNED_CLIENT_JVM_ARGS
                    }
                    existing.write()
                    existing
                } else {
                    Instances.createInstance(
                        { inst ->
                            inst.name = targetName
                            inst.versionId = fabricVersionId
                            inst.icon = "fabric"
                            inst.sharedData = false
                            inst.isAerixClient = true
                            inst.argsMode = Instance.ARGS_MODE_MERGE_DEFAULT_FIRST
                            inst.jvmArgs = TUNED_CLIENT_JVM_ARGS
                        },
                        folderSlug
                    )
                }

                writeCustomClientInstanceIcon(context, clientInstance)
                val gameDir = clientInstance.gameDirectory.apply { mkdirs() }
                val modsDir = File(gameDir, "mods").apply { mkdirs() }


                val modPlan = buildModListForVersion(mcVersion)
                val missingMods = mutableListOf<String>()
                modPlan.forEachIndexed { idx, mod ->
                    progressFraction = 0.30f + (0.55f * (idx.toFloat() / modPlan.size.coerceAtLeast(1)))
                    statusHeadline = "Downloading ${mod.title} (${idx + 1}/${modPlan.size})..."
                    statusDetail = "Minecraft $mcVersion · ${mod.category}"
                    val installed = runCatching {
                        if (mod.slug == "podium") {
                            ensurePodiumAndSodium(modsDir, mcVersion)
                            true
                        } else ensureModrinthJar(modsDir, mod.slug, mcVersion, depth = 0)
                    }.getOrDefault(false)
                    if (!installed && mod.slug != "wavey-capes") missingMods += mod.title
                }

                val capeWarning = runCatching { ensureWaveyCapes(modsDir, mcVersion) }.exceptionOrNull()
                progressFraction = 0.90f
                statusHeadline = "Applying Aerix Client Pack & FPS Engine..."
                statusDetail = "Syncing AERIX CLIENT title, capes & Sodium"
                AerixClientPackGenerator.buildAndApplyToInstance(context, gameDir, mcVersion)

                Instances.setSelectedInstance(clientInstance)
                AerixClientStore.installsCompleted += 1
                AerixClientStore.persist()

                progressFraction = 1.0f
                statusHeadline = "$targetName ready!"
                if (capeWarning != null) missingMods += "WaveyCapes"
                statusDetail = if (missingMods.isEmpty()) "Ready to launch" else "Unavailable: ${missingMods.joinToString()}"
                if (missingMods.isNotEmpty()) android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, "Not installed for $mcVersion: ${missingMods.joinToString()}", android.widget.Toast.LENGTH_LONG).show()
                }
                clientInstance
            }.onFailure { err ->
                lastError = err.message ?: "Download failed"
                statusHeadline = "Download failed"
                statusDetail = lastError.orEmpty()
            }.also {
                isInstalling = false
                installingVersion = null
            }
        }

    suspend fun installOrSyncClient1165(context: Context): Result<Instance> =
        installClientVersion(context, "1.16.5")

    /** WaveyCapes is essential to the waving option. Do not silently claim success if absent. */
    private fun ensureWaveyCapes(modsDir: File, mcVersion: String) {
        fun present(): Boolean = modsDir.listFiles()?.any {
            it.isFile && it.extension.equals("jar", true) &&
                it.name.replace("-", "").replace("_", "").contains("waveycapes", true)
        } == true
        if (present()) return
        runCatching { ensureModrinthJar(modsDir, "wavey-capes", mcVersion, 0) }
        if (present()) return
        // Official version-specific release fallback; keep any existing user-installed copy intact.
        val supported = mcVersion in setOf("1.16.5", "1.18.2", "1.19.4", "1.20.1", "1.20.2", "1.20.4", "1.20.6", "1.21.1", "1.21.3", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11", "26.1", "26.2", "26.3")
        if (!supported) error("WaveyCapes is not available for Minecraft $mcVersion")
        val filename = "waveycapes-fabric-1.11.3-mc$mcVersion.jar"
        val target = File(modsDir, filename)
        val temp = File(modsDir, "$filename.part")
        try {
            val request = Request.Builder().url("https://github.com/tr7zw/WaveyCapes/releases/download/1.11.3/$filename")
                .header("User-Agent", USER_AGENT).build()
            SocialRealtime.restClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("WaveyCapes download failed (HTTP ${response.code})")
                val body = response.body ?: error("WaveyCapes download was empty")
                FileOutputStream(temp).use { output -> body.byteStream().use { it.copyTo(output) } }
            }
            java.util.zip.ZipFile(temp).use { zip ->
                require(zip.getEntry("fabric.mod.json") != null) { "Invalid WaveyCapes download" }
            }
            check(temp.renameTo(target)) { "Could not save WaveyCapes" }
        } finally {
            temp.delete()
        }
    }

    /** Read Fabric metadata so renamed jars and unrelated Sodium add-ons do not cause duplicates. */
    private fun fabricModMetadata(modsDir: File, id: String): org.json.JSONObject? {
        modsDir.listFiles()?.forEach { file ->
            if (!file.isFile || !file.extension.equals("jar", true)) return@forEach
            val metadata = runCatching {
                java.util.zip.ZipFile(file).use { zip ->
                    val entry = zip.getEntry("fabric.mod.json") ?: return@use null
                    if (entry.size < 0 || entry.size > 65536) return@use null
                    val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                    org.json.JSONObject(text).takeIf { it.optString("id") == id }
                }
            }.getOrNull()
            if (metadata != null) return metadata
        }
        return null
    }

    private fun hasFabricMod(modsDir: File, id: String) = fabricModMetadata(modsDir, id) != null

    /** Podium requires Sodium; do not install a dependency-breaking Podium jar by itself. */
    private fun ensurePodiumAndSodium(modsDir: File, mcVersion: String) {
        if (!hasFabricMod(modsDir, "sodium")) {
            check(ensureModrinthJar(modsDir, "sodium", mcVersion, 0) && hasFabricMod(modsDir, "sodium")) {
                "compatible Sodium not found"
            }
        }
        val sodiumVersion = fabricModMetadata(modsDir, "sodium")?.optString("version").orEmpty()
        check(ClientVersions.supportsPodiumSodiumVersion(sodiumVersion)) {
            "Sodium $sodiumVersion is too old for Podium (requires 0.5.13 or newer)"
        }
        if (!hasFabricMod(modsDir, "podium")) {
            check(ensureModrinthJar(modsDir, "podium", mcVersion, 0) && hasFabricMod(modsDir, "podium")) {
                "compatible Podium not found"
            }
        }
    }

    private fun ensureModrinthJar(
        modsDir: File,
        projectSlugOrId: String,
        mcVersion: String,
        depth: Int,
        /**
         * An explicit update asks for the newest file even where a jar of this mod already sits.
         * Everything that runs by itself - the launch path, the repair worker - leaves this false,
         * so a file the player put in the folder is never overwritten unasked.
         */
        force: Boolean = false
    ): Boolean {
        val fabricId = when (projectSlugOrId) {
            "sodium", "AANobbMI" -> "sodium"
            "podium", "fW8woQj4" -> "podium"
            else -> null
        }
        if (!force && fabricId != null && hasFabricMod(modsDir, fabricId)) return true
        val normalizedKey = projectSlugOrId.replace("-", "").lowercase()
        val alreadyExists = !force && fabricId == null && modsDir.listFiles()?.any { f ->
            f.isFile && f.extension.equals("jar", true) &&
                f.name.replace("-", "").replace("_", "").lowercase().contains(normalizedKey)
        } == true
        if (alreadyExists) return true

        val loadersParam = URLEncoder.encode("[\"fabric\"]", "UTF-8")
        val gvParam = URLEncoder.encode("[\"$mcVersion\"]", "UTF-8")
        val url = "https://api.modrinth.com/v2/project/$projectSlugOrId/version?loaders=$loadersParam&game_versions=$gvParam"

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        val bodyStr = SocialRealtime.restClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            resp.body?.string().orEmpty()
        }
        if (bodyStr.isBlank()) return false
        val versions = JSONArray(bodyStr)
        if (versions.length() == 0) return false

        val verObj = versions.getJSONObject(0)

        // Resolve required transitive Modrinth dependencies (max depth 1)
        if (depth < 1) {
            val deps = verObj.optJSONArray("dependencies")
            if (deps != null) {
                for (d in 0 until deps.length()) {
                    val dep = deps.getJSONObject(d)
                    if (dep.optString("dependency_type") == "required") {
                        val depProjId = dep.optString("project_id")
                        if (depProjId.isNotBlank() && depProjId != "P7dR8mSH" &&
                            !(depProjId == "AANobbMI" && hasFabricMod(modsDir, "sodium"))) {
                            runCatching { ensureModrinthJar(modsDir, depProjId, mcVersion, depth + 1) }
                        }
                    }
                }
            }
        }

        val files = verObj.optJSONArray("files") ?: return false
        if (files.length() == 0) return false
        var chosen = files.getJSONObject(0)
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            if (f.optBoolean("primary", false)) {
                chosen = f
                break
            }
        }
        val dlUrl = chosen.optString("url")
        val fileName = chosen.optString("filename")
        if (dlUrl.isBlank() || fileName.isBlank() || !fileName.endsWith(".jar", true) ||
            fileName != File(fileName).name || fileName.contains('\\')) return false

        val targetFile = File(modsDir, fileName)
        if (targetFile.isFile && targetFile.length() > 1024L) return true
        if (force) {
            // Two jars of one mod id is a crash on launch, so the file an update replaces goes
            // with it - and only once the new one has been chosen, never before.
            runCatching {
                modsDir.listFiles()?.forEach { stale ->
                    if (stale.isFile && stale.extension.equals("jar", true) && stale.name != fileName &&
                        stale.name.replace("-", "").replace("_", "").lowercase().contains(normalizedKey)
                    ) stale.delete()
                }
            }
        }

        val tmpFile = File(modsDir, "$fileName.part")
        val dlReq = Request.Builder()
            .url(dlUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        try {
            SocialRealtime.restClient.newCall(dlReq).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val stream = resp.body?.byteStream() ?: return false
                FileOutputStream(tmpFile).use { out -> stream.copyTo(out) }
            }
            if (tmpFile.length() <= 512L) return false
            val sha512 = chosen.optJSONObject("hashes")?.optString("sha512").orEmpty()
            if (sha512.isNotBlank()) {
                val digest = java.security.MessageDigest.getInstance("SHA-512")
                tmpFile.inputStream().use { input ->
                    val buffer = ByteArray(8192)
                    while (true) { val read = input.read(buffer); if (read < 0) break; digest.update(buffer, 0, read) }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (!actual.equals(sha512, ignoreCase = true)) return false
            }
            java.util.zip.ZipFile(tmpFile).use { zip ->
                if (zip.getEntry("fabric.mod.json") == null) return false
            }
            return tmpFile.renameTo(targetFile)
        } finally { tmpFile.delete() }
    }

    /** Refresh only the icon generated by older Aerix builds, preserving custom icons. */
    private fun migrateLegacyClientIcon(context: Context, instance: Instance) {
        runCatching {
            val path = instance.ownIconLocation ?: return
            if (!path.isFile) return
            val old = BitmapFactory.decodeFile(path.absolutePath) ?: return
            try {
                if (old.width != 128 || old.height != 128) return
                val samples = IntArray(ClientLogoMigration.sampleCount()) { index ->
                    old.getPixel(ClientLogoMigration.sampleX(index), ClientLogoMigration.sampleY(index))
                }
                if (ClientLogoMigration.matchesLegacy(old.width, old.height, samples)) {
                    writeCustomClientInstanceIcon(context, instance)
                }
            } finally {
                old.recycle()
            }
        }.onFailure { android.util.Log.w("AerixClient", "Could not update the Client icon", it) }
    }

    private fun writeCustomClientInstanceIcon(context: Context, instance: Instance) {
        runCatching {
            val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 128f, 128f,
                    intArrayOf(0xFF2B151B.toInt(), 0xFF141519.toInt()),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRoundRect(4f, 4f, 124f, 124f, 30f, 30f, bg)
            val logo = BitmapFactory.decodeResource(context.resources, R.drawable.ic_aerix_mark)
            if (logo != null) {
                c.drawBitmap(Bitmap.createScaledBitmap(logo, 88, 88, true), 20f, 20f, null)
            }
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = 0xFFDC1E3A.toInt()
            }
            c.drawRoundRect(5.5f, 5.5f, 122.5f, 122.5f, 28f, 28f, rim)
            instance.encodeNewIcon(bmp)
            InstanceIconProvider.dropIcon(instance)
        }
    }
}

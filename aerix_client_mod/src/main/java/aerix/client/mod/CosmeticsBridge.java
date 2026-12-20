package aerix.client.mod;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Supplier;

/**
 * Runs the cosmetics universe beyond capes from inside the game:
 *
 * <ul>
 *   <li><b>Head</b> - composites the launcher's 64x64 hat-layer frames over the live skin and
 *       re-registers the body texture under its own id, so the game itself draws the hat/halo.</li>
 *   <li><b>Trail</b> - sprinkles dust (or hearts) along the player's recent path.</li>
 *   <li><b>Pet</b> - spawns a client-side item entity that circles the player.</li>
 *   <li><b>Emote / Fist</b> - plays scripted vanilla actions (swing, crouch pulses, bursts) from
 *       the launcher's trigger file, and decorates attack bursts when a fist style is bound.</li>
 * </ul>
 *
 * Every handle is looked up by mojang name first and intermediary second, or structurally by
 * signature when neither name is known - and each slot is guarded on its own, so a renamed
 * accessor on one Minecraft version degrades that one slot into its status line instead of
 * taking the others down with it.
 */
final class CosmeticsBridge {

    /* ── Config (config/aerix_cosmetics.properties, hot-reloaded by mtime) ─────────────── */
    private long cfgStamp = -1L;
    private String headId = "";
    private String petItem = "";
    private String trailColor = "";
    private String trailParticle = "";
    private float trailSize = 1f;
    private String emoteScript = "";
    private int fistCadence = 0;
    private boolean fistLunge = false;
    private String fistBurst = "";

    /* ── Sub-statuses, one segment per slot, published through statusLine() ────────────── */
    private String headStatus = "off";
    private String trailStatus = "off";
    private String petStatus = "off";
    private String emoteStatus = "idle";
    private String fistStatus = "off";

    /* ── Resolution ───────────────────────────────────────────────────────────────────── */
    private boolean resolved;
    private long retryAfter;
    private String failure = "";
    private Class<?> clsMc, clsPlayer, clsLevel, clsClientLevel, clsIdentifier;
    private Class<?> clsNativeImage, clsDynamic, clsAbstractTexture, clsTexMgr;
    private Method mGetInstance, mGetTextureManager, mGetSkinTextures, mBodyComponent;
    private Method mTexGet, mTexRegister, mNativeRead, mNativeCopy, mDynGetImage;
    private Method mSetPixel, mGetPixel;
    private Constructor<?> mNewImage;
    private Field fPlayer, fOptions, fLevel;

    /* ── Head overlay state ───────────────────────────────────────────────────────────── */
    private final List<byte[]> headPngs = new ArrayList<byte[]>();
    private final List<Object> headImages = new ArrayList<Object>();
    private long headStamp = -1L;
    private int headFrame;
    /** The skin as the game registered it, kept pristine so overlays never stack. */
    private Object originalSkinImage;
    /** The DynamicTexture we registered over the body id, so we know what we own. */
    private Object ownedHeadTexture;
    private Object ownedSkinId;

    /* ── Trail state ──────────────────────────────────────────────────────────────────── */
    private Method mAddParticle;
    private Object dustOptions;
    private String dustKey = "";
    private Object heartOptions;
    private Method mGetX, mGetY, mGetZ;

    /* ── Pet state ────────────────────────────────────────────────────────────────────── */
    private Method mSetPos, mAddEntity, mRemoveEntity, mDiscard;
    private Class<?> clsItemEntity;
    private Object petEntity;
    private Object petLevel;
    private int nextPetId = 910001;

    /* ── Emote / fist state ───────────────────────────────────────────────────────────── */
    private Method mSwing, mSetSharedFlag, mPush;
    private Object mainHand;
    private long triggerStamp = -1L;
    private long emoteUntil, emoteNextAction;
    private int emoteStep;
    private String emoteRunning = "";
    private long fistDemoUntil, nextFistBurst;
    private Field fAttackKey;
    private Method mAttackIsDown;
    private Field fAttackDown;

    CosmeticsBridge() {
    }

    /** One line for the launcher's Client menu: what each slot managed to do. */
    String statusLine() {
        if (!resolved && !failure.isEmpty()) return "unavailable: " + failure;
        return "head " + headStatus + " · trail " + trailStatus + " · pet " + petStatus +
                " · emote " + emoteStatus + " · fist " + fistStatus;
    }

    void tick(Object mc, File runDir) {
        long now = System.currentTimeMillis();
        reloadConfig(runDir);
        reloadHeadFrames(runDir);
        if (now < retryAfter) return;
        try {
            if (!resolved) {
                if (!resolve()) {
                    retryAfter = now + 2500L;
                    return;
                }
                resolved = true;
            }
            Object player = fPlayer.get(mc);
            if (player == null) {
                headStatus = "waiting for the player";
                return;
            }
            Object texMgr = null;
            try {
                texMgr = mGetTextureManager.invoke(mc);
            } catch (Throwable ignored) {
            }
            // Each slot is guarded separately: one broken handle degrades one status segment.
            try {
                tickHead(player, texMgr);
            } catch (Throwable t) {
                headStatus = "error: " + t.getClass().getSimpleName();
                ownedHeadTexture = null;
            }
            try {
                tickTrail(player);
            } catch (Throwable t) {
                trailStatus = "error: " + t.getClass().getSimpleName();
                hasLast = false;
            }
            try {
                tickPet(player, now);
            } catch (Throwable t) {
                petStatus = "error: " + t.getClass().getSimpleName();
            }
            try {
                tickTrigger(runDir, now);
                tickEmote(player, now);
                tickFist(mc, player, now);
            } catch (Throwable t) {
                emoteStatus = "error: " + t.getClass().getSimpleName();
                fistStatus = "error: " + t.getClass().getSimpleName();
            }
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + ": " + t.getMessage();
            resolved = false;
            retryAfter = now + 4000L;
        }
    }

    /* ═════════════════════════ Config + frame loading ═════════════════════════ */

    private void reloadConfig(File runDir) {
        File cfg = new File(runDir, "config/aerix_cosmetics.properties");
        long stamp = cfg.isFile() ? cfg.lastModified() : -1L;
        if (stamp == cfgStamp) return;
        cfgStamp = stamp;
        if (!cfg.isFile()) {
            headId = "";
            petItem = "";
            trailColor = "";
            trailParticle = "";
            emoteScript = "";
            fistBurst = "";
            return;
        }
        Properties p = new Properties();
        FileInputStream in = null;
        try {
            in = new FileInputStream(cfg);
            p.load(in);
        } catch (Throwable ignored) {
            return;
        } finally {
            closeQuietly(in);
        }
        headId = value(p, "head", "none");
        petItem = value(p, "petItem", "");
        trailColor = value(p, "trailColor", "");
        trailParticle = value(p, "trailParticle", "");
        trailSize = parseFloat(value(p, "trailSize", "1"), 1f);
        emoteScript = value(p, "emoteScript", "");
        fistCadence = (int) parseFloat(value(p, "fistCadence", "0"), 0f);
        fistLunge = Boolean.parseBoolean(value(p, "fistLunge", "false"));
        fistBurst = value(p, "fistBurst", "");
        if ("none".equals(headId)) headId = "";
        hasLast = false;
    }

    private static String value(Properties p, String key, String fallback) {
        String v = p.getProperty(key);
        return v == null ? fallback : v.trim();
    }

    private static float parseFloat(String v, float fallback) {
        try {
            return Float.parseFloat(v);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void closeQuietly(java.io.Closeable stream) {
        if (stream == null) return;
        try {
            stream.close();
        } catch (Throwable ignored) {
        }
    }

    private void reloadHeadFrames(File runDir) {
        File dir = new File(runDir, "config/aerix_head_frames");
        File meta = new File(dir, "meta.properties");
        File f0 = new File(dir, "frame_00.png");
        long stamp = meta.isFile() ? meta.lastModified() : (f0.isFile() ? f0.lastModified() : -1L);
        if (stamp <= 0L || stamp == headStamp) return;
        headStamp = stamp;
        List<byte[]> loadedBytes = new ArrayList<byte[]>();
        List<Object> loadedImages = new ArrayList<Object>();
        if (mNativeRead != null) {
            for (int i = 0; i < 16; i++) {
                File f = new File(dir, String.format(Locale.ROOT, "frame_%02d.png", Integer.valueOf(i)));
                if (!f.isFile()) break;
                try {
                    byte[] bytes = readAllBytes(f);
                    Object img = mNativeRead.invoke(null, new ByteArrayInputStream(bytes));
                    if (img != null) {
                        loadedBytes.add(bytes);
                        loadedImages.add(img);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        closeImages(headImages);
        headPngs.clear();
        headImages.clear();
        headPngs.addAll(loadedBytes);
        headImages.addAll(loadedImages);
        headFrame = 0;
        // A fresh frame set invalidates the composite we last registered.
        ownedHeadTexture = null;
        ownedSkinId = null;
    }

    private static void closeImages(List<Object> images) {
        for (Object old : images) {
            if (old instanceof AutoCloseable) {
                try {
                    ((AutoCloseable) old).close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static byte[] readAllBytes(File file) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.max(256L, file.length()));
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return out.toByteArray();
    }

    /* ═════════════════════════ Handle resolution ═════════════════════════ */

    private boolean resolve() {
        try {
            ClassLoader cl = CosmeticsBridge.class.getClassLoader();
            clsMc = load(cl, "net.minecraft.client.Minecraft", "net.minecraft.class_310");
            clsIdentifier = load(cl, "net.minecraft.resources.ResourceLocation",
                    "net.minecraft.util.ResourceLocation", "net.minecraft.class_2960");
            clsNativeImage = load(cl, "com.mojang.blaze3d.platform.NativeImage", "net.minecraft.class_1011");
            clsDynamic = load(cl, "net.minecraft.client.renderer.texture.DynamicTexture",
                    "net.minecraft.client.renderer.texture.NativeImageBackedTexture", "net.minecraft.class_1043");
            clsAbstractTexture = load(cl, "net.minecraft.client.renderer.texture.AbstractTexture",
                    "net.minecraft.class_1044");
            clsTexMgr = load(cl, "net.minecraft.client.renderer.texture.TextureManager", "net.minecraft.class_1060");
            clsLevel = load(cl, "net.minecraft.world.level.Level", "net.minecraft.world.World", "net.minecraft.class_1937");
            clsClientLevel = load(cl, "net.minecraft.client.multiplayer.ClientLevel",
                    "net.minecraft.client.world.ClientWorld", "net.minecraft.class_638");

            mGetInstance = method(clsMc, null, "getInstance", "method_1551");
            mGetTextureManager = method(clsMc, null, "getTextureManager", "method_1531");
            fPlayer = field(clsMc, "player", "field_1724");
            fOptions = field(clsMc, "options", "field_1690");
            if (mGetInstance == null || mGetTextureManager == null || fPlayer == null) {
                failure = "minecraft handles unavailable";
                return false;
            }
            mTexGet = method(clsTexMgr, new Class<?>[] { clsIdentifier }, "getTexture", "method_4619");
            mTexRegister = method(clsTexMgr, new Class<?>[] { clsIdentifier, clsAbstractTexture },
                    "register", "method_4616");
            mNativeRead = method(clsNativeImage, new Class<?>[] { InputStream.class }, "read", "method_4309");
            mNativeCopy = method(clsNativeImage, new Class<?>[] { clsNativeImage }, "copyFrom", "method_4317");
            mDynGetImage = method(clsDynamic, null, "getImage", "method_4525", "getTextureImage");
            mSetPixel = method(clsNativeImage, new Class<?>[] { int.class, int.class, int.class },
                    "setPixel", "setPixelRGBA");
            mGetPixel = method(clsNativeImage, new Class<?>[] { int.class, int.class },
                    "getPixel", "getPixelRGBA");
            mNewImage = constructor(clsNativeImage, int.class, int.class, boolean.class);
            if (mNewImage == null) mNewImage = constructor(clsNativeImage, int.class, int.class);
            // Skin type + player type: the modern path reads the body component off PlayerSkin,
            // the legacy path finds the skin accessor on the player itself.
            Class<?> skinCls = load(cl, "net.minecraft.world.entity.player.PlayerSkin",
                    "net.minecraft.client.multiplayer.PlayerSkin", "net.minecraft.class_8685");
            clsPlayer = load(cl, "net.minecraft.client.player.AbstractClientPlayer",
                    "net.minecraft.client.player.LocalPlayer", "net.minecraft.class_742");
            if (skinCls != null) {
                mGetSkinTextures = method(clsPlayer, null, "getSkinTextures", "method_52814", "method_52810");
                mBodyComponent = method(skinCls, null, "body", "comp_1626");
            }
            resolveTrailHandles();
            resolvePetHandles();
            resolveActionHandles();
            return true;
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + ": " + t.getMessage();
            return false;
        }
    }

    private void resolveTrailHandles() throws Exception {
        // Level field on the entity hierarchy (the client player's level is a ClientLevel).
        fLevel = null;
        for (Class<?> c = clsPlayer; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() == clsLevel || f.getType() == clsClientLevel) {
                    f.setAccessible(true);
                    fLevel = f;
                    break;
                }
            }
            if (fLevel != null) break;
        }
        // addParticle(ParticleOptions, dx, dy, dz, mx, my, mz): seven params, first an interface.
        mAddParticle = null;
        for (Class<?> c = clsClientLevel; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 7 && pt[0].isInterface() &&
                        pt[1] == double.class && pt[6] == double.class) {
                    m.setAccessible(true);
                    mAddParticle = m;
                    break;
                }
            }
            if (mAddParticle != null) break;
        }
        Class<?> dustCls = load(CosmeticsBridge.class.getClassLoader(),
                "net.minecraft.core.particles.DustParticleOptions", "net.minecraft.class_2398");
        if (dustCls != null) {
            for (Constructor<?> ctor : dustCls.getConstructors()) {
                Class<?>[] pt = ctor.getParameterTypes();
                if (pt.length == 2 && pt[1] == float.class && pt[0].getConstructors().length >= 0) {
                    try {
                        dustOptions = ctor.newInstance(newVec3(pt[0], 0d, 0d, 0d), Float.valueOf(1f));
                        break;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        Class<?> types = load(CosmeticsBridge.class.getClassLoader(),
                "net.minecraft.core.particles.ParticleTypes", "net.minecraft.class_2392");
        if (types != null) {
            try {
                heartOptions = types.getField("HEART").get(null);
            } catch (Throwable absent) {
                heartOptions = null;
            }
        }
        // Coordinates: mojang names first; the intermediary candidates are return-type checked so a
        // wrong id misses instead of resolving to some other double getter.
        mGetX = coordMethod(clsPlayer, "getX", "method_5825");
        mGetY = coordMethod(clsPlayer, "getY", "method_5826");
        mGetZ = coordMethod(clsPlayer, "getZ", "method_5827");
    }

    private Method coordMethod(Class<?> cls, String mojName, String interName) {
        Method m = method(cls, null, mojName, interName);
        if (m != null && m.getReturnType() == double.class) return m;
        return null;
    }

    private void resolvePetHandles() throws Exception {
        clsItemEntity = load(CosmeticsBridge.class.getClassLoader(),
                "net.minecraft.world.entity.item.ItemEntity", "net.minecraft.class_1690");
        mSetPos = method(clsPlayer, new Class<?>[] { double.class, double.class, double.class },
                "setPos", "method_5745");
        // (int, Entity) on the client level: addEntity on mojang mappings, same shape elsewhere.
        mAddEntity = null;
        mRemoveEntity = null;
        Class<?> entityCls = load(CosmeticsBridge.class.getClassLoader(),
                "net.minecraft.world.entity.Entity", "net.minecraft.class_1297");
        for (Class<?> c = clsClientLevel; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0] == int.class && entityCls != null &&
                        entityCls.isAssignableFrom(pt[1]) && mAddEntity == null) {
                    mAddEntity = m;
                }
                if (pt.length == 1 && pt[0] == int.class &&
                        (m.getName().equals("removeEntity") || m.getName().equals("removeEntities")) &&
                        mRemoveEntity == null) {
                    mRemoveEntity = m;
                }
            }
            if (mAddEntity != null) break;
        }
        if (mAddEntity != null) mAddEntity.setAccessible(true);
        if (mRemoveEntity != null) mRemoveEntity.setAccessible(true);
        mDiscard = method(clsPlayer, null, "discard", "remove");
        if (mDiscard != null && mDiscard.getParameterTypes().length != 0) mDiscard = null;
    }

    private void resolveActionHandles() throws Exception {
        ClassLoader cl = CosmeticsBridge.class.getClassLoader();
        Class<?> hand = load(cl, "net.minecraft.world.InteractionHand", "net.minecraft.util.Hand",
                "net.minecraft.class_1268");
        if (hand != null) {
            // Pass 1: the named swing(InteractionHand) anywhere in the hierarchy.
            mSwing = null;
            for (Class<?> c = clsPlayer; c != null && c != Object.class; c = c.getSuperclass()) {
                mSwing = method(c, new Class<?>[] { hand }, "swing");
                if (mSwing != null) break;
            }
            // Pass 2: exactly one method of that shape - correct on intermediary, and a single
            // candidate is a safer bet than guessing an obfuscated id.
            if (mSwing == null) {
                for (Class<?> c = clsPlayer; c != null && c != Object.class; c = c.getSuperclass()) {
                    List<Method> shape = new ArrayList<Method>();
                    for (Method m : c.getDeclaredMethods()) {
                        Class<?>[] pt = m.getParameterTypes();
                        if (pt.length == 1 && pt[0] == hand) shape.add(m);
                    }
                    if (shape.size() == 1) {
                        mSwing = shape.get(0);
                        mSwing.setAccessible(true);
                        break;
                    }
                }
            }
            // MAIN_HAND by name first, else the first static constant of the hand's own type.
            try {
                mainHand = hand.getField("MAIN_HAND").get(null);
            } catch (Throwable absent) {
                mainHand = null;
                for (Field f : hand.getFields()) {
                    if (f.getType() == hand && Modifier.isStatic(f.getModifiers())) {
                        mainHand = f.get(null);
                        break;
                    }
                }
            }
        }
        mSetSharedFlag = method(clsPlayer, new Class<?>[] { int.class, boolean.class }, "setSharedFlag");
        if (mSetSharedFlag == null) {
            for (Class<?> c = clsPlayer; c != null && c != Object.class; c = c.getSuperclass()) {
                List<Method> shape = new ArrayList<Method>();
                for (Method m : c.getDeclaredMethods()) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length == 2 && pt[0] == int.class && pt[1] == boolean.class) shape.add(m);
                }
                if (shape.size() == 1) {
                    mSetSharedFlag = shape.get(0);
                    mSetSharedFlag.setAccessible(true);
                    break;
                }
            }
        }
        mPush = method(clsPlayer, new Class<?>[] { double.class, double.class, double.class },
                "push", "setDeltaMovement");
        // Attack key: instance field on Options; held state by method or boolean field on the mapping.
        try {
            Class<?> options = load(cl, "net.minecraft.client.Options", "net.minecraft.client.GameSettings",
                    "net.minecraft.class_315");
            Field key = field(options, "keyAttack", "field_1651");
            if (key != null) {
                key.setAccessible(true);
                fAttackKey = key;
                Class<?> keyMapping = key.getType();
                mAttackIsDown = method(keyMapping, null, "isDown");
                if (mAttackIsDown == null) {
                    for (Class<?> c = keyMapping; c != null && c != Object.class; c = c.getSuperclass()) {
                        for (Field f : c.getDeclaredFields()) {
                            if (f.getType() == boolean.class &&
                                    f.getName().toLowerCase(Locale.ROOT).contains("down")) {
                                f.setAccessible(true);
                                fAttackDown = f;
                                break;
                            }
                        }
                        if (fAttackDown != null) break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /* ═════════════════════════ Head overlay ═════════════════════════ */

    private void tickHead(Object player, Object texMgr) throws Exception {
        if (headImages.isEmpty()) {
            restoreSkin(texMgr);
            headStatus = headId.isEmpty() ? "off" : "frames missing";
            return;
        }
        if (texMgr == null || mSetPixel == null || mGetPixel == null || mNewImage == null ||
                mTexGet == null || mTexRegister == null || mNativeCopy == null) {
            headStatus = "pixel/texture API unavailable on this version";
            return;
        }
        Object skinId = resolveBodySkinId(player);
        if (skinId == null) {
            headStatus = "body skin id unavailable on this version";
            return;
        }
        Object current = mTexGet.invoke(texMgr, skinId);
        Object base;
        if (current != null && current == ownedHeadTexture && originalSkinImage != null) {
            base = originalSkinImage;
        } else {
            Object img = imageOf(current);
            if (img == null) {
                headStatus = "cannot read skin pixels on this version";
                return;
            }
            originalSkinImage = copyImage(img);
            base = originalSkinImage;
        }
        int w = ((Integer) invokeNoArg(base, "getWidth", "method_4325")).intValue();
        int h = ((Integer) invokeNoArg(base, "getHeight", "method_4326")).intValue();
        Object out = mNewImage.newInstance(Integer.valueOf(w), Integer.valueOf(h), Boolean.TRUE);
        mNativeCopy.invoke(out, base);
        Object frame = headImages.get(headFrame % headImages.size());
        // The generator only paints inside the hat region (x 32..63, y 0..15); copying that rect
        // where the overlay pixel is opaque is the whole composite.
        for (int y = 0; y < 16 && y < h; y++) {
            for (int x = 32; x < 64; x++) {
                int c = ((Integer) mGetPixel.invoke(frame, Integer.valueOf(x), Integer.valueOf(y))).intValue();
                if ((c >>> 24) != 0) {
                    mSetPixel.invoke(out, Integer.valueOf(x), Integer.valueOf(y), Integer.valueOf(c));
                }
            }
        }
        Object dyn = newDynamicTexture(out);
        if (dyn == null) {
            headStatus = "DynamicTexture unavailable";
            return;
        }
        mTexRegister.invoke(texMgr, skinId, dyn);
        ownedHeadTexture = dyn;
        ownedSkinId = skinId;
        headFrame++;
        headStatus = "animating " + headImages.size() + " frames (" + headId + ")";
    }

    /** Puts the pristine skin back once the head slot is turned off. */
    private void restoreSkin(Object texMgr) throws Exception {
        if (ownedHeadTexture == null || originalSkinImage == null || ownedSkinId == null) return;
        if (texMgr == null) return;
        Object current = mTexGet.invoke(texMgr, ownedSkinId);
        if (current != ownedHeadTexture) {
            ownedHeadTexture = null;
            return;
        }
        int w = ((Integer) invokeNoArg(originalSkinImage, "getWidth", "method_4325")).intValue();
        int h = ((Integer) invokeNoArg(originalSkinImage, "getHeight", "method_4326")).intValue();
        Object out = mNewImage.newInstance(Integer.valueOf(w), Integer.valueOf(h), Boolean.TRUE);
        mNativeCopy.invoke(out, originalSkinImage);
        Object dyn = newDynamicTexture(out);
        if (dyn != null) {
            mTexRegister.invoke(texMgr, ownedSkinId, dyn);
            ownedHeadTexture = null;
            ownedSkinId = null;
            originalSkinImage = null;
            headStatus = "restored";
        }
    }

    /** @return the texture id the game draws the local player's skin from, or null. */
    private Object resolveBodySkinId(Object player) throws Exception {
        // Modern: PlayerSkin record's body component (name "body", intermediary "comp_1626").
        if (mGetSkinTextures != null && mBodyComponent != null) {
            try {
                Object skin = mGetSkinTextures.invoke(player);
                if (skin != null) return mBodyComponent.invoke(skin);
            } catch (Throwable ignored) {
            }
        }
        // Legacy: ()Identifier accessors on the player, preferring names that say "skin",
        // then anything that is not the cape or the elytra.
        Method skinFallback = null;
        for (Method m : player.getClass().getMethods()) {
            if (m.getParameterCount() != 0 || !clsIdentifier.isAssignableFrom(m.getReturnType())) continue;
            String n = m.getName().toLowerCase(Locale.ROOT);
            if (n.contains("cape") || n.contains("elytra")) continue;
            Object v = m.invoke(player);
            if (v == null) continue;
            String id = String.valueOf(v);
            if (id.contains("elytra") || id.contains("cape")) continue;
            if (n.contains("skin")) return v;
            if (skinFallback == null) skinFallback = v;
        }
        return skinFallback;
    }

    private Object imageOf(Object texture) throws Exception {
        if (texture == null) return null;
        // Preferred path when the accessor resolved; the field scan below also covers
        // DynamicTexture, so a missing accessor degrades to it instead of failing.
        if (clsDynamic.isInstance(texture) && mDynGetImage != null) return mDynGetImage.invoke(texture);
        for (Class<?> c = texture.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() == clsNativeImage) {
                    f.setAccessible(true);
                    return f.get(texture);
                }
            }
        }
        return null;
    }

    private Object copyImage(Object src) throws Exception {
        int w = ((Integer) invokeNoArg(src, "getWidth", "method_4325")).intValue();
        int h = ((Integer) invokeNoArg(src, "getHeight", "method_4326")).intValue();
        Object out = mNewImage.newInstance(Integer.valueOf(w), Integer.valueOf(h), Boolean.TRUE);
        mNativeCopy.invoke(out, src);
        return out;
    }

    private Object newDynamicTexture(Object image) {
        try {
            for (Constructor<?> c : clsDynamic.getConstructors()) {
                Class<?>[] pt = c.getParameterTypes();
                if (pt.length == 1 && pt[0].isAssignableFrom(clsNativeImage)) return c.newInstance(image);
                if (pt.length == 2 && pt[0].isAssignableFrom(clsNativeImage) && pt[1] == boolean.class) {
                    return c.newInstance(image, Boolean.TRUE);
                }
                if (pt.length == 2 && pt[0] == Supplier.class && pt[1].isAssignableFrom(clsNativeImage)) {
                    return c.newInstance(label("aerix_head"), image);
                }
                if (pt.length == 3 && pt[0] == Supplier.class &&
                        pt[1].isAssignableFrom(clsNativeImage) && pt[2] == boolean.class) {
                    return c.newInstance(label("aerix_head"), image, Boolean.TRUE);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Supplier<String> label(final String text) {
        return new Supplier<String>() {
            @Override
            public String get() {
                return text;
            }
        };
    }

    /* ═════════════════════════ Trail ═════════════════════════ */

    private boolean hasLast;
    private double lastX, lastY, lastZ;

    private void tickTrail(Object player) throws Exception {
        if (trailColor.isEmpty()) {
            trailStatus = "off";
            hasLast = false;
            return;
        }
        if (mAddParticle == null || fLevel == null || mGetX == null || mGetY == null || mGetZ == null) {
            trailStatus = "needs this runtime's coordinate/particle API";
            hasLast = false;
            return;
        }
        Object level = fLevel.get(player);
        if (level == null || !clsClientLevel.isInstance(level)) {
            trailStatus = "no client level";
            hasLast = false;
            return;
        }
        Object options = trailOptions();
        if (options == null) {
            trailStatus = "particle type unavailable";
            hasLast = false;
            return;
        }
        double x = ((Double) mGetX.invoke(player)).doubleValue();
        double y = ((Double) mGetY.invoke(player)).doubleValue();
        double z = ((Double) mGetZ.invoke(player)).doubleValue();
        int steps = 0;
        if (hasLast) {
            double dx = x - lastX, dy = y - lastY, dz = z - lastZ;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            steps = (int) Math.ceil(dist / 0.45d);
            if (steps > 14) steps = 14;
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / (double) steps;
                spawnParticle(level, options, lastX + dx * t, lastY + dy * t, lastZ + dz * t);
            }
        } else {
            spawnParticle(level, options, x, y, z);
        }
        lastX = x;
        lastY = y;
        lastZ = z;
        hasLast = true;
        trailStatus = "on (" + trailParticle.toLowerCase(Locale.ROOT) + " " + trailColor +
                (steps > 0 ? ", " + steps + " per hop" : "") + ")";
    }

    private Object trailOptions() throws Exception {
        if ("HEART".equalsIgnoreCase(trailParticle) && heartOptions != null) return heartOptions;
        if (dustOptions == null) return null;
        if (trailColor.equals(dustKey)) return dustOptions;
        // DustParticleOptions takes (Vec3 color, float size); re-tint for this color.
        Class<?> vec = dustOptions.getClass().getConstructors()[0].getParameterTypes()[0];
        Object colorVec = newVec3(vec, channel(trailColor, 0), channel(trailColor, 1), channel(trailColor, 2));
        dustOptions = withColor(dustOptions, colorVec, trailSize);
        dustKey = trailColor;
        return dustOptions;
    }

    private static double channel(String hex, int index) {
        if (hex == null || hex.length() < 6) return 1d;
        int base = index * 2;
        try {
            return Integer.parseInt(hex.substring(base, base + 2), 16) / 255d;
        } catch (Throwable ignored) {
            return 1d;
        }
    }

    private static Object withColor(Object dust, Object colorVec, float size) throws Exception {
        for (Constructor<?> ctor : dust.getClass().getConstructors()) {
            Class<?>[] pt = ctor.getParameterTypes();
            if (pt.length == 2 && pt[1] == float.class) {
                return ctor.newInstance(colorVec, Float.valueOf(size));
            }
        }
        return dust;
    }

    private Object newVec3(Class<?> vecCls, double x, double y, double z) throws Exception {
        for (Constructor<?> ctor : vecCls.getConstructors()) {
            Class<?>[] pt = ctor.getParameterTypes();
            if (pt.length == 3 && pt[0] == double.class) {
                return ctor.newInstance(Double.valueOf(x), Double.valueOf(y), Double.valueOf(z));
            }
        }
        throw new NoSuchMethodException("Vec3(double,double,double)");
    }

    private void spawnParticle(Object level, Object options, double x, double y, double z) throws Exception {
        mAddParticle.invoke(level, options,
                Double.valueOf(x), Double.valueOf(y + 0.05d), Double.valueOf(z),
                Double.valueOf(0d), Double.valueOf(0.012d), Double.valueOf(0d));
    }

    /* ═════════════════════════ Pet ═════════════════════════ */

    private void tickPet(Object player, long now) throws Exception {
        if (petItem.isEmpty()) {
            removePet();
            return;
        }
        if (clsItemEntity == null || mAddEntity == null || mSetPos == null || fLevel == null ||
                mGetX == null || mGetY == null || mGetZ == null) {
            petStatus = "needs this runtime's entity API";
            return;
        }
        Object level = fLevel.get(player);
        if (level == null || !clsClientLevel.isInstance(level)) {
            petStatus = "no client level";
            return;
        }
        if (petEntity != null && level != petLevel) {
            // World changed: the old entity died with its level.
            petEntity = null;
            petLevel = null;
        }
        if (petEntity == null) {
            Object spawned = spawnPet(level, player);
            if (spawned == null) {
                petStatus = "item " + petItem + " not resolvable";
                return;
            }
            petEntity = spawned;
            petLevel = level;
        }
        double x = ((Double) mGetX.invoke(player)).doubleValue();
        double y = ((Double) mGetY.invoke(player)).doubleValue();
        double z = ((Double) mGetZ.invoke(player)).doubleValue();
        double ang = now / 900d;
        double px = x + Math.sin(ang) * 1.35d;
        double py = y + 0.55d + Math.sin(now / 520d) * 0.16d;
        double pz = z + Math.cos(ang) * 1.35d;
        mSetPos.invoke(petEntity, Double.valueOf(px), Double.valueOf(py), Double.valueOf(pz));
        petStatus = "following (" + petItem + ")";
    }

    private Object spawnPet(Object level, Object player) throws Exception {
        ClassLoader cl = CosmeticsBridge.class.getClassLoader();
        Object item = resolveItem(petItem);
        if (item == null) return null;
        Class<?> stackCls = load(cl, "net.minecraft.world.item.ItemStack", "net.minecraft.class_1799");
        if (stackCls == null) return null;
        Object stack = null;
        for (Constructor<?> ctor : stackCls.getConstructors()) {
            Class<?>[] pt = ctor.getParameterTypes();
            if (pt.length == 1 && pt[0].isInstance(item)) {
                stack = ctor.newInstance(item);
                break;
            }
            if (pt.length == 2 && pt[0].isInstance(item) && pt[1] == int.class) {
                stack = ctor.newInstance(item, Integer.valueOf(1));
                break;
            }
        }
        if (stack == null) return null;
        Object x = mGetX.invoke(player);
        Object y = mGetY.invoke(player);
        Object z = mGetZ.invoke(player);
        if (clsItemEntity == null) return null;
        Object entity = null;
        for (Constructor<?> ctor : clsItemEntity.getConstructors()) {
            Class<?>[] pt = ctor.getParameterTypes();
            if (pt.length == 5 && pt[1] == double.class && pt[4].isInstance(stack) &&
                    (clsLevel.isAssignableFrom(pt[0]) || pt[0].isAssignableFrom(clsLevel))) {
                entity = ctor.newInstance(level, x, y, z, stack);
                break;
            }
        }
        if (entity == null) return null;
        mAddEntity.invoke(level, Integer.valueOf(nextPetId++), entity);
        return entity;
    }

    /** @return the Item for a registry name like {@code minecraft:totem_of_undying}, or null. */
    private Object resolveItem(String ident) throws Exception {
        ClassLoader cl = CosmeticsBridge.class.getClassLoader();
        String[] path = ident.split(":", 2);
        String ns = path.length == 2 ? path[0] : "minecraft";
        String name = path.length == 2 ? path[1] : ident;
        Object rl = newResourceLocation(cl, ns, name);
        if (rl == null) return null;
        String[] registries = {
                "net.minecraft.core.registries.BuiltInRegistries",
                "net.minecraft.core.Registry",
                "net.minecraft.class_7923",
                "net.minecraft.class_2378"
        };
        for (String regName : registries) {
            Class<?> reg;
            try {
                reg = Class.forName(regName, false, cl);
            } catch (ClassNotFoundException absent) {
                continue;
            }
            Field itemField = findField(reg, "ITEM");
            if (itemField == null) continue;
            itemField.setAccessible(true);
            Object registry;
            try {
                registry = itemField.get(null);
            } catch (Throwable ignored) {
                continue;
            }
            if (registry == null) continue;
            Object got = invokeGet(registry, rl);
            if (got != null) return got;
        }
        return null;
    }

    private Object newResourceLocation(ClassLoader cl, String ns, String name) {
        String[] candidates = {
                "net.minecraft.resources.ResourceLocation",
                "net.minecraft.util.ResourceLocation",
                "net.minecraft.class_2960"
        };
        for (String cn : candidates) {
            try {
                Class<?> cls = Class.forName(cn, false, cl);
                for (Constructor<?> ctor : cls.getConstructors()) {
                    Class<?>[] pt = ctor.getParameterTypes();
                    if (pt.length == 2 && pt[0] == String.class && pt[1] == String.class) {
                        return ctor.newInstance(ns, name);
                    }
                    if (pt.length == 1 && pt[0] == String.class) {
                        return ctor.newInstance(ns + ":" + name);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private Object invokeGet(Object registry, Object rl) {
        for (Method m : registry.getClass().getMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1 && pt[0].isInstance(rl) && m.getName().equals("get")) {
                try {
                    m.setAccessible(true);
                    Object r = m.invoke(registry, rl);
                    if (r instanceof Optional) return ((Optional<?>) r).orElse(null);
                    return r;
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private void removePet() {
        if (petEntity == null) {
            petStatus = "off";
            return;
        }
        String before = petStatus;
        try {
            boolean removed = false;
            if (mRemoveEntity != null && petLevel != null) {
                mRemoveEntity.invoke(petLevel, Integer.valueOf(nextPetId - 1));
                removed = true;
            }
            if (!removed && mDiscard != null) {
                mDiscard.invoke(petEntity);
                removed = true;
            }
            if (!removed && mSetPos != null) {
                // Last resort: bury it out of sight until the level unloads.
                mSetPos.invoke(petEntity, Double.valueOf(0d), Double.valueOf(-1024d), Double.valueOf(0d));
                petStatus = "parked (no remove API)";
            }
        } catch (Throwable ignored) {
        }
        if (!"parked (no remove API)".equals(petStatus) && !"error".equals(before)) {
            petStatus = "off";
        }
        petEntity = null;
        petLevel = null;
    }

    /* ═════════════════════════ Emote + fist ═════════════════════════ */

    private void tickTrigger(File runDir, long now) {
        File trigger = new File(runDir, "config/aerix_emote.trigger");
        long stamp = trigger.isFile() ? trigger.lastModified() : -1L;
        if (stamp <= 0L || stamp == triggerStamp) return;
        triggerStamp = stamp;
        Properties p = new Properties();
        FileInputStream in = null;
        try {
            in = new FileInputStream(trigger);
            p.load(in);
        } catch (Throwable ignored) {
            return;
        } finally {
            closeQuietly(in);
        }
        String kind = value(p, "kind", "emote");
        if ("fist".equals(kind)) {
            fistDemoUntil = now + 1800L;
            nextFistBurst = 0L;
            fistStatus = "demo";
        } else if (!emoteScript.isEmpty()) {
            emoteRunning = emoteScript;
            emoteUntil = now + 2600L;
            emoteNextAction = now;
            emoteStep = 0;
            emoteStatus = "playing " + emoteScript;
        }
    }

    private void tickEmote(Object player, long now) throws Exception {
        if (emoteUntil == 0L) return;
        if (now >= emoteUntil || emoteRunning.isEmpty()) {
            if (mSetSharedFlag != null) mSetSharedFlag.invoke(player, Integer.valueOf(1), Boolean.FALSE);
            emoteUntil = 0L;
            emoteRunning = "";
            emoteStatus = "idle";
            return;
        }
        if (now < emoteNextAction) return;
        String script = emoteRunning;
        int step = emoteStep++;
        boolean crouch;
        boolean swing;
        int delay;
        if ("BOW".equals(script)) {
            crouch = step < 5;
            swing = false;
            delay = 300;
        } else if ("CHEER".equals(script)) {
            crouch = step % 2 == 0;
            swing = step % 2 == 1;
            delay = 260;
        } else if ("FLEX".equals(script)) {
            crouch = false;
            swing = true;
            delay = 150;
        } else if ("JIG".equals(script)) {
            crouch = step % 2 == 0;
            swing = step % 3 == 2;
            delay = 240;
        } else if ("TAUNT".equals(script)) {
            crouch = step < 4 && step % 2 == 0;
            swing = step >= 4;
            delay = 260;
        } else { // WAVE
            crouch = false;
            swing = true;
            delay = 300;
        }
        if (mSetSharedFlag != null) {
            mSetSharedFlag.invoke(player, Integer.valueOf(1), Boolean.valueOf(crouch));
        }
        if (swing) swing(player);
        emoteNextAction = now + delay;
    }

    private void swing(Object player) throws Exception {
        if (mSwing == null || mainHand == null) return;
        mSwing.invoke(player, mainHand);
    }

    private void tickFist(Object mc, Object player, long now) throws Exception {
        boolean demo = now < fistDemoUntil;
        if (fistBurst.isEmpty() && !demo) {
            fistStatus = "off";
            return;
        }
        if (mAddParticle == null || fLevel == null || mGetX == null) {
            fistStatus = "particle API unavailable";
            return;
        }
        boolean down = demo || isAttackDown(mc);
        if (!down) {
            fistStatus = "armed";
            nextFistBurst = 0L;
            return;
        }
        if (fistCadence > 0 && now < nextFistBurst) return;
        nextFistBurst = now + Math.max(80, fistCadence);
        Object level = fLevel.get(player);
        if (level == null || !clsClientLevel.isInstance(level)) return;
        double x = ((Double) mGetX.invoke(player)).doubleValue();
        double y = ((Double) mGetY.invoke(player)).doubleValue();
        double z = ((Double) mGetZ.invoke(player)).doubleValue();
        // Burst at chest height in the burst colour; the lunge is a small upward jab so it reads
        // even though this bridge never reads the camera yaw.
        Object options = tintedDust(fistBurst);
        if (options != null) {
            for (int i = 0; i < 5; i++) {
                double ox = (Math.random() - 0.5d) * 0.6d;
                double oz = (Math.random() - 0.5d) * 0.6d;
                mAddParticle.invoke(level, options,
                        Double.valueOf(x + ox), Double.valueOf(y + 1.35d), Double.valueOf(z + oz),
                        Double.valueOf(ox * 0.4d), Double.valueOf(0.09d), Double.valueOf(oz * 0.4d));
            }
        }
        if (fistLunge && mPush != null) {
            mPush.invoke(player, Double.valueOf(0d), Double.valueOf(0.16d), Double.valueOf(0d));
        }
        fistStatus = demo ? "demo burst" : "bursting";
    }

    private Object tintedDust(String hex) throws Exception {
        if (dustOptions == null) return null;
        Class<?> vec = dustOptions.getClass().getConstructors()[0].getParameterTypes()[0];
        Object colorVec = newVec3(vec, channel(hex, 0), channel(hex, 1), channel(hex, 2));
        return withColor(dustOptions, colorVec, Math.max(0.6f, trailSize));
    }

    private boolean isAttackDown(Object mc) {
        try {
            if (fAttackKey == null || fOptions == null) return false;
            Object options = fOptions.get(mc);
            if (options == null) return false;
            Object key = fAttackKey.get(options);
            if (key == null) return false;
            if (mAttackIsDown != null) return Boolean.TRUE.equals(mAttackIsDown.invoke(key));
            if (fAttackDown != null) return fAttackDown.getBoolean(key);
        } catch (Throwable ignored) {
        }
        return false;
    }

    /* ═════════════════════════ Small reflection helpers ═════════════════════════ */

    private static Class<?> load(ClassLoader cl, String... names) {
        for (String n : names) {
            try {
                return Class.forName(n, false, cl);
            } catch (ClassNotFoundException ignored) {
            }
        }
        return null;
    }

    /** @param params null for a no-arg lookup; otherwise the exact declared parameter types. */
    private static Method method(Class<?> cls, Class<?>[] params, String... names) {
        if (cls == null) return null;
        Class<?>[] pt = params == null ? new Class<?>[0] : params;
        for (String name : names) {
            if (name == null) continue;
            Method m = findMethod(cls, name, pt);
            if (m != null) return m;
        }
        return null;
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        if (cls == null || name == null) return null;
        for (Class<?> p : params) {
            if (p == null) return null; // an unresolved class name must not NPE the lookup
        }
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        try {
            Method m = cls.getMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException ignored) {
        }
        return null;
    }

    private static Field field(Class<?> cls, String... names) {
        if (cls == null) return null;
        for (String name : names) {
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                }
            }
        }
        return null;
    }

    private static Field findField(Class<?> cls, String... names) {
        return field(cls, names);
    }

    private static Constructor<?> constructor(Class<?> cls, Class<?>... params) {
        if (cls == null) return null;
        try {
            Constructor<?> ctor = cls.getDeclaredConstructor(params);
            ctor.setAccessible(true);
            return ctor;
        } catch (NoSuchMethodException ignored) {
        }
        return null;
    }

    private static Object invokeNoArg(Object target, String... names) throws Exception {
        for (String n : names) {
            if (n == null) continue;
            for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    Method m = c.getDeclaredMethod(n);
                    m.setAccessible(true);
                    return m.invoke(target);
                } catch (Throwable ignored) {
                }
            }
            try {
                Method m = target.getClass().getMethod(n);
                m.setAccessible(true);
                return m.invoke(target);
            } catch (Throwable ignored) {
            }
        }
        throw new NoSuchMethodException("no-arg " + names[0] + " on " + target.getClass().getName());
    }
}

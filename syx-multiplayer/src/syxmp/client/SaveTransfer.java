package syxmp.client;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import game.GAME;
import game.save.GameLoader;
import game.save.GameSaver;
import settlement.main.SETT;
import snake2d.util.file.FilePutter;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Captures the full game state to bytes in memory and applies received state,
 * using the game's own save pipeline. The byte format matches the game's
 * .save files — Deflate(int32 BE rawLength || raw buffer) — so a received
 * blob is loaded by writing it to a temp file and running GameLoader.
 *
 * The reflective route into GameSaver.save(FilePutter) skips the outer
 * GameSaver.save(Path,...) frame-swapping/progress-printing wrapper
 * (GameSaver.java:60-99 in V71.44) but runs the same savable pipeline.
 */
public final class SaveTransfer {

    private static final Method SAVE = ReflectUtil.method(GameSaver.class, "save", FilePutter.class);
    private static final Field BUFFER = ReflectUtil.field(FilePutter.class, "buffer");

    /** Test seam: replaces apply() when set (headless tests have no game to load into). */
    public static java.util.function.Consumer<byte[]> applyOverride;

    /** Set by the script when a fresh SCRIPT_INSTANCE is created for a new GAME. */
    public static volatile boolean newGameCreated;
    /** Number of games created in this process (script instances). */
    public static volatile int gamesCreated;
    private static Runnable pendingAfterLoad;
    /** Runs once after a vanilla (non-transfer) load inside the session completes (GenBattleSync). */
    public static volatile Runnable afterVanillaLoad;
    private static byte[] lastApplied;
    private static boolean warmupDone;
    /** gamesCreated when the current load was started: 0 = no game had ever existed in this process. */
    private static int gamesBeforeApply;

    /**
     * Called on the first frame of every game update while reloading: once
     * the new GAME exists (its script instance has been created), the
     * network load is complete — dismiss the "click to continue" screen and
     * run the continuation.
     */
    public static void finishReloadIfPending() {
        if (!Multiplayer.reloading || !newGameCreated)
            return;
        newGameCreated = false;
        // First game in this process? Load once more: the game's process-level
        // singletons come into being during the first game and later games
        // reuse them, so a first-game client is not equivalent to one that
        // has had a game before (menu joiners desynced where in-game joiners
        // did not). The warm-up load makes every client a "second game".
        // Decided on the count taken BEFORE the load began, not on gamesCreated itself: with no sprite
        // cache yet (a first-ever run) the game constructs GAME twice inside one load (Initer.tryCreate
        // retries createAssets), so the count was already 2 here, the warm-up was skipped and the
        // joiner desynced on the first sub-steps.
        if (!warmupDone && gamesBeforeApply == 0 && lastApplied != null) {
            warmupDone = true;
            MpLog.info("first game in this process: warm-up load done, loading again");
            Runnable r = pendingAfterLoad;
            apply(lastApplied, r);
            return;
        }
        warmupDone = true;
        Multiplayer.reloading = false;
        try {
            view.main.VIEW.inters().load.deactivate();
        } catch (RuntimeException e) {
            MpLog.err("could not dismiss load screen", e);
        }
        Runnable r = pendingAfterLoad;
        pendingAfterLoad = null;
        syxmp.desync.SyncCoordinator.reset();
        BattleSync.reset();
        syxmp.sync.BattleOrderSync.reset();
        syxmp.sync.PlacerLock.reset();
        syxmp.agent.TickGuards.reset();
        syxmp.sync.PromptSync.reset();
        syxmp.sync.WorldBattleSync.reset();
        syxmp.sync.GenBattleSync.reset();
        syxmp.sync.ObjectPaths.invalidate();
        syxmp.dev.RndTrace.endLoad();
        syxmp.ui.MpCursors.clear();
        // Probe: identical on all clients iff RND consumption during the load
        // was identical (unsaved construction-time random state then matches).
        if (Multiplayer.session != null)
            syxmp.sync.TitleSync.apply(Multiplayer.session.hostTitles);
        MpLog.info("state loaded; game recreated at timer " + TickController.timer
                + " rndProbe=" + Integer.toHexString(snake2d.util.rnd.RND.rInt()));
        // Defensive: the first lockstep unit starts from a known state anyway.
        snake2d.util.rnd.RND.setSeed(TickController.mixSeed(Multiplayer.session.rngSeed ^ 0x2B1D5EL, TickController.timer));
        if (r != null)
            r.run();
        Runnable v = afterVanillaLoad;
        afterVanillaLoad = null;
        if (v != null)
            v.run();
    }

    private SaveTransfer() {
    }

    /** A captured state: .save-format bytes plus a hash of the RAW buffer.
     *  The hash is computed pre-deflate because compressed bytes may differ
     *  across JVM zlib versions even for identical state. */
    public static final class Capture {
        public final byte[] saveBytes;
        public final long rawHash;
        public final int rawLength;

        Capture(byte[] saveBytes, long rawHash, int rawLength) {
            this.saveBytes = saveBytes;
            this.rawHash = rawHash;
            this.rawLength = rawLength;
        }
    }

    /** Serialize the running game to .save-format bytes, entirely in memory. */
    public static Capture capture() {
        long start = System.currentTimeMillis();
        StateSettle.run();
        try {
            Path dummy = Files.createTempDirectory("syxmp").resolve("capture.save");
            FilePutter fp = new FilePutter(dummy, 120 * SETT.TAREA);
            ReflectUtil.call(SAVE, GAME.saver(), fp);
            ByteBuffer buf = ReflectUtil.get(BUFFER, fp);
            int len = fp.getPosition();
            long hash = fnv(buf.array(), len);

            ByteArrayOutputStream bos = new ByteArrayOutputStream(len / 4);
            Deflater deflater = new Deflater(Deflater.BEST_SPEED);
            try (DeflaterOutputStream out = new DeflaterOutputStream(bos, deflater, 1 << 16)) {
                // FileGetter expects a big-endian raw length first
                out.write((len >>> 24) & 0xFF);
                out.write((len >>> 16) & 0xFF);
                out.write((len >>> 8) & 0xFF);
                out.write(len & 0xFF);
                out.write(buf.array(), 0, len);
            } finally {
                deflater.end();
            }
            byte[] result = bos.toByteArray();
            MpLog.info("captured state: " + len + "b raw -> " + result.length + "b in "
                    + (System.currentTimeMillis() - start) + "ms");
            return new Capture(result, hash, len);
        } catch (Exception e) {
            throw new IllegalStateException("state capture failed", e);
        }
    }

    static long fnv(byte[] data, int len) {
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < len; i++) {
            hash ^= data[i] & 0xFF;
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    /**
     * Load received state. Recreates the whole GAME (GameLoader semantics) —
     * must be called from the updater thread; the switch happens through
     * CORE.setCurrentState on the next frame.
     */
    public static void apply(byte[] saveBytes, Runnable afterLoad) {
        if (applyOverride != null) {
            applyOverride.accept(saveBytes);
            if (afterLoad != null)
                afterLoad.run();
            return;
        }
        try {
            Path dir = Files.createTempDirectory("syxmp");
            Path file = dir.resolve("network.save");
            Files.write(file, saveBytes);
            // GameLoader recreates GAME (and its GameSaver), so a callback
            // registered on the current saver would never fire. The new
            // game's first frame completes the reload instead (see
            // finishReloadIfPending, called from TickController.gameUpdate).
            Multiplayer.reloading = true;
            pendingAfterLoad = afterLoad == null ? () -> { } : afterLoad;
            newGameCreated = false;
            gamesBeforeApply = gamesCreated;
            lastApplied = saveBytes;
            new GameLoader(file).set();
            MpLog.info("loading received state (" + saveBytes.length + "b)");
        } catch (Exception e) {
            throw new IllegalStateException("state apply failed", e);
        }
    }

}

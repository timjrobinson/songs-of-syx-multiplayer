package syxmp.dev;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import game.GAME;
import game.save.GameSaver;
import game.save.Savable;
import settlement.main.SETT;
import snake2d.util.file.FilePutter;
import snake2d.util.sets.LIST;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Per-subsystem state hashes: runs every registered Savable's save() into a
 * scratch buffer and hashes each one's bytes separately. Logged on every
 * client at the same tick (DEBUG_TOOLS "hash" command, chat "/hash"), the
 * tables are diffed offline to see WHICH subsystem diverged — far more
 * useful than one whole-save hash. Also usable to find save/load
 * round-trip instabilities.
 */
public final class SaveDiff {

    private static final Field BEFORE = ReflectUtil.field(GameSaver.class, "before");
    private static final Field ALL = ReflectUtil.field(GameSaver.class, "all");
    private static final Field BUFFER = ReflectUtil.field(FilePutter.class, "buffer");
    private static final Method SAVE = ReflectUtil.method(Savable.class, "save", FilePutter.class);

    /** Full per-section tables in the log: only when hunting (-Dsyxmp.hashlog=1, or the dev hash flags). */
    private static final boolean VERBOSE = System.getProperty("syxmp.hashlog") != null
            || System.getProperty("syxmp.hashevery") != null || System.getProperty("syxmp.autohash") != null;

    private static Path scratch;

    public record Entry(String key, int length, long hash) {
    }

    private SaveDiff() {
    }

    public static List<Entry> hashes() {
        List<Entry> res = new ArrayList<>();
        try {
            if (scratch == null)
                scratch = Files.createTempDirectory("syxmp-hash").resolve("hash.save");
            Path dummy = scratch; // never written: FilePutter only buffers until close
            FilePutter fp = new FilePutter(dummy, 120 * SETT.TAREA);
            ByteBuffer buf = ReflectUtil.get(BUFFER, fp);
            GameSaver saver = GAME.saver();
            for (Field f : new Field[] {BEFORE, ALL}) {
                LIST<Savable> list = ReflectUtil.get(f, saver);
                for (int i = 0; i < list.size(); i++) {
                    Savable s = list.get(i);
                    int start = fp.getPosition();
                    try {
                        ReflectUtil.call(SAVE, s, fp);
                    } catch (RuntimeException e) {
                        res.add(new Entry(s.key, -1, 0));
                        continue;
                    }
                    int end = fp.getPosition();
                    long h = 0xcbf29ce484222325L;
                    for (int p = start; p < end; p++) {
                        h ^= buf.get(p) & 0xFF;
                        h *= 0x100000001b3L;
                    }
                    res.add(new Entry(s.key, end - start, h));
                    dump(s.key, buf, start, end);
                }
            }
            // SETT is one 20 MB blob (SuperSaver over SETT.SettResource.resources, SETT.java:311):
            // hash each city resource on its own as well, keyed SETT/<key>.
            Field fRes = ReflectUtil.field(SETT.SettResource.class, "resources");
            Field fKey = ReflectUtil.field(SETT.SettResource.class, "key");
            Method mSave = ReflectUtil.method(SETT.SettResource.class, "save", FilePutter.class);
            LIST<SETT.SettResource> rs = ReflectUtil.get(fRes, null);
            for (int i = 0; i < rs.size(); i++) {
                SETT.SettResource r = rs.get(i);
                String key = "SETT/" + ReflectUtil.get(fKey, r);
                int start = fp.getPosition();
                try {
                    ReflectUtil.call(mSave, r, fp);
                } catch (RuntimeException e) {
                    res.add(new Entry(key, -1, 0));
                    continue;
                }
                int end = fp.getPosition();
                long h = 0xcbf29ce484222325L;
                for (int p = start; p < end; p++) {
                    h ^= buf.get(p) & 0xFF;
                    h *= 0x100000001b3L;
                }
                res.add(new Entry(key, end - start, h));
                dump(key, buf, start, end);
            }
            // and the tile map's own layers (TileMap.java:94), keyed TMAP/<resource>
            Class<?> tmRes = Class.forName("settlement.tilemap.TileMap$Resource");
            LIST<Object> layers = ReflectUtil.get(ReflectUtil.field(tmRes, "resources"), null);
            Method mLayerSave = ReflectUtil.method(tmRes, "save", FilePutter.class);
            for (int i = 0; i < layers.size(); i++) {
                Object r = layers.get(i);
                String key = "TMAP/" + r.getClass().getName(); // not toString(): it carries the identity hash
                int start = fp.getPosition();
                try {
                    ReflectUtil.call(mLayerSave, r, fp);
                } catch (RuntimeException e) {
                    res.add(new Entry(key, -1, 0));
                    continue;
                }
                int end = fp.getPosition();
                long h = 0xcbf29ce484222325L;
                for (int p = start; p < end; p++) {
                    h ^= buf.get(p) & 0xFF;
                    h *= 0x100000001b3L;
                }
                res.add(new Entry(key, end - start, h));
                dump(key, buf, start, end);
            }
            // Unsaved, derived maps that the sim reads: path availability (PLACEMENT.placable reads
            // .player, pathing reads solidity) and the room map incl. planning instances.
            res.add(new Entry("X/AVAIL", SETT.TAREA, hashTiles(t -> Double.hashCode(SETT.PATH().availability.get(t).player))));
            res.add(new Entry("X/ROOMMAP", SETT.TAREA, hashTiles(t -> {
                settlement.room.main.Room r = SETT.ROOMS().map.get(t % SETT.TWIDTH, t / SETT.TWIDTH);
                return r == null ? 0 : r.index() * 31 + r.getClass().getName().hashCode();
            })));
        } catch (Exception e) {
            MpLog.err("state hashing failed", e);
        }
        return res;
    }

    /** -Dsyxmp.hashdump=KEY[,KEY]: also write those sections' raw bytes to <logs>/syxmp-dump-<KEY>-<updateI>.bin. */
    private static final String DUMP = System.getProperty("syxmp.hashdump");

    private static void dump(String key, ByteBuffer buf, int start, int end) {
        if (DUMP == null || !java.util.Arrays.asList(DUMP.split(",")).contains(key))
            return;
        try {
            byte[] b = new byte[end - start];
            for (int p = start; p < end; p++)
                b[p - start] = buf.get(p);
            Path dir = syxmp.agent.AgentInstaller.dataDir().resolve("logs");
            Files.createDirectories(dir);
            Files.write(dir.resolve("syxmp-dump-" + key.replaceAll("[^A-Za-z0-9._]", "_") + "-" + GAME.updateI() + ".bin"), b);
        } catch (Exception e) {
            MpLog.err("hash dump failed", e);
        }
    }

    private static long hashTiles(java.util.function.IntUnaryOperator f) {
        long h = 0xcbf29ce484222325L;
        for (int t = 0; t < SETT.TAREA; t++) {
            h ^= f.applyAsInt(t);
            h *= 0x100000001b3L;
        }
        return h;
    }

    /** Log the table; grep "[SyxMP:hash]" in two clients' logs and diff. */
    public static void log(String tag) {
        long start = System.currentTimeMillis();
        List<Entry> entries = hashes();
        StringBuilder sb = new StringBuilder();
        sb.append("[SyxMP:hash] ").append(tag).append(" updateI=").append(GAME.updateI()).append('\n');
        for (Entry e : entries)
            sb.append("[SyxMP:hash] ").append(e.key()).append(' ').append(e.length()).append(' ')
              .append(Long.toHexString(e.hash())).append('\n');
        sb.append("[SyxMP:hash] end (").append(System.currentTimeMillis() - start).append("ms)");
        // The host's table rides along with its next sync opinion; every client compares its own.
        syxmp.desync.SyncCoordinator.recordStateHashes(entries);
        if (VERBOSE) {
            System.out.println(sb);
            MpLog.info(sb.toString()); // also into syxmp.log: stdout is not kept by the Steam launch
        } else {
            MpLog.info("state hashed at " + tag + " updateI=" + GAME.updateI() + " (" + entries.size()
                    + " sections, " + (System.currentTimeMillis() - start) + "ms)");
        }
    }
}

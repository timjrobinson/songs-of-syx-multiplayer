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

    private static Field isReadF;

    /** (lazy: naming a game class in a static initialiser can load it before the agent patches it) */
    private static Field isRead() {
        if (isReadF == null)
            isReadF = ReflectUtil.field(view.ui.message.Message.class, "isRead");
        return isReadF;
    }

    public static List<Entry> hashes() {
        List<Entry> res = new ArrayList<>();
        syxmp.client.StateSettle.run();
        Runnable unmask = maskPerPlayer();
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
                    // The event engine saves its current EventMessage object whole, including the
                    // per-player "I have opened this message" flag: not game state, masked while hashing.
                    Object mess = s instanceof game.event.engine.EVENT_HANDLER eh ? eh.mess() : null;
                    boolean wasRead = mess != null && isRead().getBoolean(mess);
                    try {
                        if (wasRead)
                            isRead().setBoolean(mess, false);
                        ReflectUtil.call(SAVE, s, fp);
                    } catch (RuntimeException e) {
                        res.add(new Entry(s.key, -1, 0));
                        continue;
                    } finally {
                        if (wasRead)
                            isRead().setBoolean(mess, true);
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
            // WORLD is one blob too (SuperSaver over WORLD.RESOURCES()): each world system on its own.
            LIST<world.WORLD.WorldResource> wr = world.WORLD.RESOURCES();
            for (int i = 0; i < wr.size(); i++) {
                world.WORLD.WorldResource r = wr.get(i);
                String key = "WORLD/" + r.getClass().getName().replace("world.", "") + "#" + i;
                int start = fp.getPosition();
                try {
                    r.saver().save(fp);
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
        } finally {
            unmask.run();
        }
        return res;
    }

    /**
     * Saved state that is one player's UI cursor, not game state: the "finished rooms" and "broken
     * rooms" notification queues (ROOMS.stats) are consumed by clicking the notification
     * (UINotifications.java:242/254/267/277) and never read by the simulation. They are emptied
     * while the state is hashed (click-monkey: ROOMS mismatch after a notification click). The same
     * for the profile titles' "new" badge, cleared by hovering a title (Titles$Butt.hoverInfoGet).
     */
    private static Runnable maskPerPlayer() {
        try {
            Field lf = ReflectUtil.field(settlement.room.main.util.RoomStats.RoomStatsList.class, "list");
            Object fin = SETT.ROOMS().stats.finished(), br = SETT.ROOMS().stats.broken();
            Object a = lf.get(fin), b = lf.get(br);
            lf.set(fin, new snake2d.util.sets.QueueInteger(1));
            lf.set(br, new snake2d.util.sets.QueueInteger(1));
            // Profile titles' "new" badge (PTitles saver): cleared by hovering the title on one PC.
            Object pt = game.faction.FACTIONS.player().titles;
            Field tf = ReflectUtil.field(pt.getClass(), "titles");
            snake2d.util.sets.LIST<?> titles = (snake2d.util.sets.LIST<?>) tf.get(pt);
            Field nf = titles.size() > 0 ? ReflectUtil.field(titles.get(0).getClass(), "isNew") : null;
            boolean[] wasNew = new boolean[titles.size()];
            for (int i = 0; i < wasNew.length; i++) {
                wasNew[i] = nf.getBoolean(titles.get(i));
                nf.setBoolean(titles.get(i), false);
            }
            return () -> {
                try {
                    for (int i = 0; i < wasNew.length; i++)
                        nf.setBoolean(titles.get(i), wasNew[i]);
                    lf.set(fin, a);
                    lf.set(br, b);
                } catch (IllegalAccessException e) {
                    MpLog.err("per-player unmask failed", e);
                }
            };
        } catch (ReflectiveOperationException | RuntimeException e) {
            MpLog.err("per-player mask failed", e);
            return () -> { };
        }
    }

    /** -Dsyxmp.entdump=1: at every hash point also write one line per entity (index, type, tile, and
     *  separate hashes of its whole save, its AI and its individual stats) to
     *  <logs>/syxmp-ents-<updateI>.txt; diff two clients' files to name the entity that diverged. */
    private static final boolean ENTDUMP = "1".equals(System.getProperty("syxmp.entdump"));

    private static void entDump() {
        if (!ENTDUMP)
            return;
        try {
            Path dir = syxmp.agent.AgentInstaller.dataDir().resolve("logs");
            Files.createDirectories(dir);
            Path f = dir.resolve("syxmp-ents-" + GAME.updateI() + ".txt");
            FilePutter fp = new FilePutter(Files.createTempFile("syxmp-ent", ".bin"), 1 << 20);
            ByteBuffer buf = ReflectUtil.get(BUFFER, fp);
            Method entSave = ReflectUtil.method(settlement.entity.ENTITY.class, "save", FilePutter.class);
            StringBuilder sb = new StringBuilder();
            settlement.entity.ENTITY[] all = SETT.ENTITIES().getAllEnts();
            for (int i = 0; i < all.length; i++) {
                settlement.entity.ENTITY e = all[i];
                if (e == null)
                    continue;
                sb.append(i).append(' ').append(e.getClass().getSimpleName()).append(" id=").append(e.id())
                  .append(" t=").append(e.physics.tileC().x()).append(',').append(e.physics.tileC().y());
                sb.append(" all=").append(Long.toHexString(part(fp, buf, () -> ReflectUtil.call(entSave, e, fp))));
                if (e instanceof settlement.entity.humanoid.Humanoid h) {
                    Object ai = h.ai();
                    Object ind = h.indu();
                    sb.append(" ai=").append(Long.toHexString(part(fp, buf,
                            () -> ReflectUtil.call(ReflectUtil.method(ai.getClass(), "save", FilePutter.class), ai, fp))));
                    sb.append(" ind=").append(Long.toHexString(part(fp, buf,
                            () -> ReflectUtil.call(ReflectUtil.method(ind.getClass(), "save", FilePutter.class), ind, fp))));
                }
                sb.append((char) 10);
            }
            Files.writeString(f, sb);
        } catch (Exception e) {
            MpLog.err("entity dump failed", e);
        }
    }

    /** -Dsyxmp.rdprobe=1: at every hash point write every region's named data fields (non-zero) to
     *  <logs>/syxmp-rd-<updateI>.txt; diff two clients' files to name the region field that differs. */
    private static final boolean RDPROBE = "1".equals(System.getProperty("syxmp.rdprobe"));

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void rdProbe() {
        if (!RDPROBE)
            return;
        try {
            Object rd = ReflectUtil.field(world.region.RD.class, "self").get(null);
            Object init = ReflectUtil.field(world.region.RD.class, "init").get(rd);
            Object count = ReflectUtil.field(init.getClass(), "count").get(init);
            Object entries = ReflectUtil.field(util.data.DataO.class, "entries").get(count);
            Iterable<Object> list = (Iterable<Object>) ReflectUtil.field(entries.getClass(), "entries").get(entries);
            StringBuilder sb = new StringBuilder();
            for (world.map.regions.Region r : world.WORLD.REGIONS().all()) {
                sb.append("region ").append(r.index());
                for (Object e : list) {
                    String key = (String) ReflectUtil.field(e.getClass(), "key").get(e);
                    util.data.LONG_O.LONG_OE acc = (util.data.LONG_O.LONG_OE) ReflectUtil.field(e.getClass(), "ii").get(e);
                    long v = acc.get(r);
                    if (v != 0)
                        sb.append(' ').append(key).append('=').append(v);
                }
                sb.append((char) 10);
            }
            Path dir = syxmp.agent.AgentInstaller.dataDir().resolve("logs");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("syxmp-rd-" + GAME.updateI() + ".txt"), sb);
        } catch (Exception e) {
            MpLog.err("region probe failed", e);
        }
    }

    /** -Dsyxmp.tileprobe=x,y;x,y: log the room and furniture sprite data at those tiles at every hash point. */
    private static final String TILEPROBE = System.getProperty("syxmp.tileprobe");

    private static void tileProbe() {
        if (TILEPROBE == null)
            return;
        StringBuilder sb = new StringBuilder("[probe] TWIDTH=" + SETT.TWIDTH + " u" + GAME.updateI());
        for (String xy : TILEPROBE.split(";")) {
            String[] p = xy.split(",");
            int x = Integer.parseInt(p[0].trim()), y = Integer.parseInt(p[1].trim());
            settlement.room.main.Room r = SETT.ROOMS().map.get(x, y);
            sb.append(" | ").append(x).append(',').append(y).append(' ')
              .append(r == null ? "-" : r.blueprint().key + "#" + r.index())
              .append(" sd=").append(SETT.ROOMS().fData.spriteData.get(x, y))
              .append(" sd2=").append(SETT.ROOMS().fData.spriteData2.get(x, y))
              .append(" item=").append(SETT.ROOMS().fData.item.get(x, y) == null ? "-" : SETT.ROOMS().fData.item.get(x, y).group.index());
        }
        MpLog.info(sb.toString());
        try { // a house under the first probed tile: its variant and every tile's sprite + data
            String[] p0 = TILEPROBE.split(";")[0].split(",");
            settlement.room.main.Room r = SETT.ROOMS().map.get(Integer.parseInt(p0[0].trim()), Integer.parseInt(p0[1].trim()));
            if (r != null && r.getClass().getName().endsWith("HomeInstance")) {
                StringBuilder hb = new StringBuilder("[probe-house] u" + GAME.updateI());
                hb.append(" random=").append(ReflectUtil.field(r.getClass(), "random").get(r));
                hb.append(" bitData=").append(ReflectUtil.field(r.getClass(), "bitData").get(r));
                Method sp = r.getClass().getDeclaredMethod("sprite", int.class, int.class);
                sp.setAccessible(true);
                snake2d.util.datatypes.RECTANGLE tb = (snake2d.util.datatypes.RECTANGLE) ReflectUtil.field(r.getClass(), "tiles").get(r);
                hb.append(" body=").append(tb.x1()).append(',').append(tb.y1()).append('+').append(tb.width()).append('x').append(tb.height());
                for (int y = tb.y1(); y < tb.y2(); y++)
                    for (int x = tb.x1(); x < tb.x2(); x++) {
                        if (SETT.ROOMS().map.get(x, y) != r)
                            continue;
                        Object spr = sp.invoke(r, x, y);
                        hb.append(" | ").append(x).append(',').append(y).append(' ')
                          .append(spr == null ? "-" : Integer.toHexString(System.identityHashCode(spr) & 0xfff) + ":" + spr.getClass().getName().replace("settlement.room.home.house.", ""))
                          .append('=').append(SETT.ROOMS().fData.spriteData.get(x, y));
                    }
                MpLog.info(hb.toString());
            }
        } catch (Exception e) {
            MpLog.err("house probe failed", e);
        }
    }

    private static long part(FilePutter fp, ByteBuffer buf, Runnable save) {
        int start = fp.getPosition();
        try {
            save.run();
        } catch (RuntimeException e) {
            return -1;
        }
        int end = fp.getPosition();
        long h = 0xcbf29ce484222325L;
        for (int p = start; p < end; p++) {
            h ^= buf.get(p) & 0xFF;
            h *= 0x100000001b3L;
        }
        buf.position(start); // reuse the buffer
        return h ^ (end - start);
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
        entDump();
        tileProbe();
        rdProbe();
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

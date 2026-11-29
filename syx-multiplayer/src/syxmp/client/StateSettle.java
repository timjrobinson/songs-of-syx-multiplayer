package syxmp.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import game.GAME;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Brings lazily computed parts of the saved state into a canonical form before the state is hashed
 * or captured. They are pure functions of other state, but whether they have been computed yet
 * depends on who looked (a UI tooltip does it), and "not computed yet" is saved as a dirty bit:
 * two identical games then hash differently (false state mismatch, TEMP_EVENTS).
 *
 * Runs at synced moments only (a hash command, a join point), on every client.
 */
public final class StateSettle {

    private static boolean broken;

    private StateSettle() {
    }

    public static void run() {
        if (broken)
            return;
        try {
            // game.boosting.tmp.Data: a saved dirty flag + add/mul tables rebuilt by cache().
            Object boost = GAME.BOOST();
            Field datasF = ReflectUtil.field(boost.getClass(), "datas");
            Object[] datas = (Object[]) datasF.get(boost);
            Method hasAny = null;
            for (Object d : datas) {
                if (d == null)
                    continue;
                if (hasAny == null) {
                    hasAny = d.getClass().getDeclaredMethod("hasAny");
                    hasAny.setAccessible(true);
                }
                hasAny.invoke(d);
            }
            // world.region.RDBoostCache (VISUAL_ROADS/MINE/WALL): how the world map draws a region,
            // cached inside the saved region data and filled by whoever looks at the world map.
            world.region.building.RDBuildings b = world.region.RD.BUILDINGS();
            for (world.region.RDBoostCache c : new world.region.RDBoostCache[] {b.levelRoad, b.levelMine, b.levelWall})
                for (world.map.regions.Region r : world.WORLD.REGIONS().all()) {
                    // (invalidate first: a value cached earlier in this 32-tick epoch would be kept)
                    c.cache.set(r, ((GAME.updateI() >> 5) & 1) ^ 1);
                    c.get(r);
                }
            // world.region.pop.RDRaces.Visuals: which race's villages the world map draws in a
            // region, cached in the saved region data and keyed on the local FRAME counter, so it can
            // never be equal on two PCs: put it in a canonical (empty) state; the next frame refills it.
            Object vis = world.region.RD.RACES().visuals;
            for (String fn : new String[] {"cRace", "cacheI"}) {
                @SuppressWarnings("unchecked")
                util.data.INT_O.INT_OE<world.map.regions.Region> d =
                        (util.data.INT_O.INT_OE<world.map.regions.Region>) ReflectUtil.field(vis.getClass(), fn).get(vis);
                for (world.map.regions.Region r : world.WORLD.REGIONS().all())
                    d.set(r, 0);
            }
            @SuppressWarnings("unchecked")
            Iterable<util.data.INT_O.INT_OE<world.map.regions.Region>> vv =
                    (Iterable<util.data.INT_O.INT_OE<world.map.regions.Region>>) ReflectUtil.field(vis.getClass(), "vVill").get(vis);
            for (util.data.INT_O.INT_OE<world.map.regions.Region> d : vv)
                for (world.map.regions.Region r : world.WORLD.REGIONS().all())
                    d.set(r, 0);
            // EventCitizenEmmigrate.shouldEmigrate zeroes a saved counter as a side effect of being
            // asked (the immigration panel asks every frame).
            for (init.race.Race r : init.race.RACES.all())
                GAME.events().riot.shouldEmigrate(r);
            armies();
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            MpLog.err("state settle failed; disabled", e);
        }
    }

    private static boolean armiesBroken;

    /**
     * Every Timer unit, in simulation context (TickController): compute the lazily cached army
     * values the moment they go stale, so a player's tooltip on the world map never is the first
     * reader. world.army.ADSupply keeps a saved "computed" bit plus the derived supply needs per
     * army and faction; world.army.ADPower caches army and faction power the same way, and the
     * faction value includes morale as of the moment it was computed - so who computes it first
     * (one PC's UI, or the simulation later) changed the value the AI works with (click-monkey
     * seed 77: WORLD/army.AD + WEntities mismatch, no command sent).
     */
    public static void armies() {
        if (armiesBroken)
            return;
        try {
            world.army.ADPower power = world.army.AD.power();
            snake2d.util.sets.LIST<world.entity.army.WArmy> rebels = world.army.AD.army(null).all();
            for (game.faction.Faction f : game.faction.FACTIONS.all()) {
                if (f == null)
                    continue;
                for (world.army.ADSupply s : world.army.AD.supplies().all)
                    s.minimumAmount(f);
                power.get(f);
            }
            for (int i = 0; i < rebels.size(); i++) {
                world.entity.army.WArmy a = rebels.get(i);
                for (world.army.ADSupply s : world.army.AD.supplies().all)
                    s.minimumAmount(a);
                power.get(a);
            }
            // game.raiding.RaidingMap: per-region player army power, refreshed at most every 100
            // game seconds by the first reader (the raids panel included), and a dirty-flag rebuild
            // of the raid routes. The raid chance per region (UpdaterRegions) is computed from it.
            if (!world.WORLD.REGIONS().all().isEmpty())
                GAME.raiders().entry.get(world.WORLD.REGIONS().all().get(0));
        } catch (RuntimeException e) {
            armiesBroken = true;
            MpLog.err("army cache settle failed; disabled", e);
        }
    }
}

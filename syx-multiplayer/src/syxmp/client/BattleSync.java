package syxmp.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import game.GAME;
import game.battle.thread.BattleThreads;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Battle AI workers, driven synchronously.
 *
 * Vanilla starts five wall-clock worker threads for EVERY game (battle or
 * not — BattleThreads unpauses in addBeforeGameStarts): status, division
 * centres, trajectories, orders and the strategist. They read and write
 * simulation state on their own schedule, and soldiers' AI reads their
 * output, so two clients can never stay in step while they run. In
 * multiplayer the threads are never started (unpause is intercepted) and
 * their jobs run here, inside the lockstep sub-step, at the same nominal
 * rates: deterministic and identical on every client.
 */
public final class BattleSync {

    private static final String[] FIELDS = {"status", "centres", "trajs", "orders", "strat"};
    private static final double[] INTERVALS = {0.5, 1.0 / 60, 1.0 / 60, 1.0 / 60, 1.0 / 120};

    private static Object[] workers;
    private static Method[] jobs;
    private static final double[] accum = new double[FIELDS.length];
    private static BattleThreads boundTo;
    private static boolean broken;

    private BattleSync() {
    }

    /** Forget the previous game's workers (called when a game is (re)loaded). */
    public static void reset() {
        boundTo = null;
        workers = null;
        for (int i = 0; i < accum.length; i++)
            accum[i] = 0;
    }

    /** Called once per sub-step after GAME.update. */
    public static void step(double ds) {
        if (broken)
            return;
        try {
            BattleThreads bt = GAME.BATTLE_THREADS();
            if (bt == null)
                return;
            if (bt != boundTo)
                bind(bt);
            boolean justBound = false;
            if (TRACE && traceLeft == 0 && bt != tracedFor) {
                tracedFor = bt;
                traceLeft = 400;
                justBound = true;
            }
            if (justBound)
                trace("after bind");
            for (int i = 0; i < workers.length; i++) {
                accum[i] += ds;
                int runs = 0;
                while (accum[i] >= INTERVALS[i] && runs++ < 16) {
                    accum[i] -= INTERVALS[i];
                    jobs[i].invoke(workers[i]);
                    if (TRACE && traceLeft > 0 && i == 3)
                        trace("orders run " + runs);
                }
            }
            if (traceLeft > 0)
                traceLeft--;
        } catch (Throwable t) {
            broken = true;
            MpLog.err("battle worker sync failed; disabled", t);
        }
    }

    /** -Dsyxmp.battletrace=1: log the battle-order worker's per-division path/plan state for the first
     *  400 sub-steps after each (re)load, to <logs>/syxmp-battle.txt (diff two clients' files). */
    private static final boolean TRACE = "1".equals(System.getProperty("syxmp.battletrace"));
    private static int traceLeft;
    private static BattleThreads tracedFor;
    private static java.io.PrintWriter traceOut;

    private static void trace(String what) {
        try {
            if (traceOut == null) {
                java.nio.file.Path dir = syxmp.agent.AgentInstaller.dataDir().resolve("logs");
                java.nio.file.Files.createDirectories(dir);
                traceOut = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(dir.resolve("syxmp-battle.txt")), true);
            }
            Object ordersW = workers[3];
            Object[] orders = (Object[]) ReflectUtil.field(ordersW.getClass(), "orders").get(ordersW);
            Object plans = ReflectUtil.field(ordersW.getClass(), "plans").get(ordersW);
            Object[] datas = (Object[]) ReflectUtil.field(plans.getClass(), "datas").get(plans);
            StringBuilder sb = new StringBuilder();
            sb.append("u").append(GAME.updateI()).append(' ').append(what).append(" sec=").append(game.time.TIME.currentSecond());
            for (int d = 0; d < orders.length; d++) {
                Object lockedPath = ReflectUtil.field(orders[d].getClass(), "path").get(orders[d]);
                Object path = ReflectUtil.field(lockedPath.getClass(), "t").get(lockedPath);
                int dCount = ReflectUtil.field(path.getClass(), "dCount").getInt(path);
                int length = ReflectUtil.field(path.getClass(), "length").getInt(path);
                int current = ReflectUtil.field(path.getClass(), "current").getInt(path);
                int planI = ReflectUtil.field(datas[d].getClass(), "planI").getInt(datas[d]);
                int last = ReflectUtil.field(datas[d].getClass(), "lastUpdate").getInt(datas[d]);
                game.battle.div.Div div = GAME.ARMIES().division((short) d);
                if (dCount != 0 || length != 0 || div.active())
                    sb.append(" | d").append(d).append(div.active() ? "A" : "i").append(" men=").append(div.menNrOf())
                      .append(" dC=").append(dCount).append(" len=").append(length).append(" cur=").append(current)
                      .append(" plan=").append(planI).append(" last=").append(last);
            }
            traceOut.println(sb);
        } catch (Throwable t) {
            MpLog.err("battle trace failed", t);
            traceLeft = 0;
        }
    }

    private static void bind(BattleThreads bt) throws ReflectiveOperationException {
        scrubStaticScratch();
        workers = new Object[FIELDS.length];
        jobs = new Method[FIELDS.length];
        for (int i = 0; i < FIELDS.length; i++) {
            Field f = ReflectUtil.field(BattleThreads.class, FIELDS[i]);
            workers[i] = f.get(bt);
            Method init = ReflectUtil.method(workers[i].getClass(), "init");
            init.invoke(workers[i]);
            jobs[i] = ReflectUtil.method(workers[i].getClass(), "doThreadJob");
            accum[i] = 0;
        }
        boundTo = bt;
        MpLog.info("battle workers bound synchronously");
    }

    /**
     * The order worker computes in process-wide static scratch objects (BattleOrderUpdater.Plan.task/
     * dest/path/prev/current and a few flags) that survive from one game to the next. init() writes the
     * scratch task into the first inactive division's order before anything refills it, so a client
     * that had another game in this process saved a different (dead, but hashed) attack target than a
     * client that had not. Reset the scratch to construction state before the workers are (re)bound.
     */
    private static void scrubStaticScratch() {
        try {
            Class<?> plan = Class.forName("game.battle.thread.order.BattleOrderUpdater$Plan");
            for (String name : new String[] {"current", "dest", "task", "path", "prev"}) {
                Field f = ReflectUtil.field(plan, name);
                Object scratch = f.get(null);
                java.lang.reflect.Constructor<?> c = scratch.getClass().getDeclaredConstructor();
                c.setAccessible(true);
                Object fresh = c.newInstance();
                Method copy = null;
                for (Method m : scratch.getClass().getMethods())
                    if (m.getName().equals("copy") && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isInstance(fresh) && !m.isBridge())
                        copy = m;
                if (copy == null)
                    throw new NoSuchMethodException(scratch.getClass() + ".copy");
                copy.setAccessible(true);
                copy.invoke(scratch, fresh);
            }
            for (String name : new String[] {"charging", "shouldBreak", "chargeSpeed"})
                ReflectUtil.field(plan, name).setBoolean(null, false);
            for (String name : new String[] {"men", "unreachable"})
                ReflectUtil.field(plan, name).setInt(null, 0);
            for (String name : new String[] {"m", "order", "div", "a", "nextPos"})
                ReflectUtil.field(plan, name).set(null, null);
            ReflectUtil.field(Class.forName("game.battle.thread.order.BattleOrderUpdater"), "inter").setInt(null, 0);
            ReflectUtil.field(Class.forName("game.battle.thread.order.PlanWalkAbs"), "amountOfPaths").setInt(null, 0);
        } catch (Throwable t) {
            MpLog.err("could not reset the battle order scratch state", t);
        }
    }

    /** Stop the vanilla worker threads of a running game (hosting from single-player). */
    public static void pauseVanillaThreads() {
        try {
            BattleThreads bt = GAME.BATTLE_THREADS();
            if (bt != null)
                bt.pause();
        } catch (RuntimeException e) {
            MpLog.err("could not pause battle threads", e);
        }
    }
}

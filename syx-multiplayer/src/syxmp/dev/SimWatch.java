package syxmp.dev;

import java.util.HashSet;
import java.util.Set;

import syxmp.client.Multiplayer;
import syxmp.util.MpLog;

/**
 * Dev only (-Dsyxmp.simwatch=1): entry hook on simulation-state writers (an entity's direction,
 * speed). In multiplayer they must only run inside a sub-step or a command; a call from anywhere
 * else (rendering, UI, hover) changes state on one PC only. Each distinct call site is logged once
 * with its stack. Never cancels the call.
 */
public final class SimWatch {

    private static final Set<String> seen = new HashSet<>();

    private SimWatch() {
    }

    public static boolean hit() {
        if (!Multiplayer.active() || Multiplayer.ticking || Multiplayer.executingCmds || Multiplayer.reloading
                || !syxmp.client.TickController.inLockstep())
            return false;
        StackTraceElement[] st = new Throwable().getStackTrace();
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (StackTraceElement e : st) {
            String c = e.getClassName();
            if (c.startsWith("syxmp.") || c.startsWith("java."))
                continue;
            sb.append(shown == 0 ? "" : " < ").append(c).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber());
            if (++shown == 9)
                break;
        }
        String key = sb.toString();
        synchronized (seen) {
            if (!seen.add(key))
                return false;
        }
        MpLog.err("SIM WRITE OUTSIDE THE SIMULATION [" + Thread.currentThread().getName() + "]: " + key);
        return false;
    }

    private static final java.util.Map<String, Integer> sitesPerField = new java.util.HashMap<>();

    /**
     * -Dsyxmp.writewatch=1: called before every field / array store in the simulation classes
     * (MpTransformer). Outside a sub-step or a command, on the game thread, that store is one PC
     * changing simulation state by itself (rendering, hover, a click that is not a command): the
     * field and the call stack are logged, up to three distinct call sites per field, to the log
     * and <logs>/syxmp-writes.txt. Lazy caches the tick guards already handle show up too; the
     * list is for review, not a verdict.
     */
    public static void write(String field) {
        if (Multiplayer.ticking || Multiplayer.executingCmds)
            return;
        if (!Multiplayer.active() || Multiplayer.reloading || Multiplayer.gameThread != Thread.currentThread()
                || !syxmp.client.TickController.inLockstep())
            return;
        StackTraceElement[] st = new Throwable().getStackTrace();
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (StackTraceElement e : st) {
            String c = e.getClassName();
            if (c.startsWith("syxmp.") || c.startsWith("java."))
                continue;
            sb.append(shown == 0 ? "" : " < ").append(c).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber());
            if (++shown == 7)
                break;
        }
        String key = field + " @ " + sb;
        synchronized (seen) {
            if (!seen.add(key))
                return;
            int n = sitesPerField.merge(field, 1, Integer::sum);
            if (n > 3)
                return;
        }
        MpLog.err("WRITE OUTSIDE SIM: " + key);
        try {
            java.nio.file.Files.writeString(
                    syxmp.agent.AgentInstaller.dataDir().resolve("logs").resolve("syxmp-writes.txt"),
                    key + System.lineSeparator(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException | RuntimeException e) {
            // log only
        }
    }
}

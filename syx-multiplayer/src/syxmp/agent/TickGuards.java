package syxmp.agent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Registry of the tick-keyed caches rewritten by TickGuardVisitor. Plain Java on purpose: it is
 * used from inside the class transformer, where touching a game class can define the class being
 * transformed (LinkageError). The policy that uses it is Determinism.tickGuard.
 */
public final class TickGuards {

    private static final List<String> names = new ArrayList<>();
    /** Per cache: the simulation has read it since the last (re)load (drives the forced refresh). */
    public static volatile boolean[] simRead = new boolean[256];
    /**
     * Per cache: the simulation owns it, so the UI may never refresh it. True from the start for
     * everything in the simulation packages except display-only code, and learned for the rest the
     * first time the simulation reads it (sticky for the process).
     */
    public static volatile boolean[] simOwned = new boolean[256];
    /** Diagnostics: UI reads that wanted a refresh and were refused / simulation reads, per cache. */
    public static final int[] uiRefused = new int[1024], simReads = new int[1024];

    private TickGuards() {
    }

    /**
     * Display-only caches: nothing in the simulation reads them and they are not part of the saved
     * state, so the UI may keep refreshing them (production overview, the environment view, room
     * panels). If the simulation ever does read one, it becomes simulation-owned at that moment.
     */
    static boolean displayOnly(String field) {
        String owner = field.substring(0, field.lastIndexOf('.'));
        return owner.contains("/Gui") || owner.endsWith("UI")
                || owner.startsWith("settlement/room/industry/module/RoomProduction")
                || owner.startsWith("settlement/environment/SettEnvMap$SettEnv");
    }

    /** Transform time: one id per key field (all methods guarding the same key share it). */
    public static synchronized int register(String field) {
        int i = names.indexOf(field);
        if (i < 0) {
            names.add(field);
            i = names.size() - 1;
            if (i >= simRead.length) {
                simRead = Arrays.copyOf(simRead, simRead.length * 2);
                simOwned = Arrays.copyOf(simOwned, simOwned.length * 2);
            }
            simOwned[i] = !displayOnly(field);
        }
        return i;
    }

    public static synchronized List<String> names() {
        return new ArrayList<>(names);
    }

    /** Stand-in for the frame counter in simulation context (never repeats; reset with the guards). */
    public static int simRenderI = Integer.MIN_VALUE;

    /** Every (re)load: forget which caches the simulation has read (same moment on every client). */
    public static void reset() {
        Arrays.fill(simRead, false);
        simRenderI = Integer.MIN_VALUE;
    }

    /** Diagnostics (-Dsyxmp.guardlog=1): one line per cache that was used. */
    public static synchronized String report() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size() && i < uiRefused.length; i++)
            if (uiRefused[i] > 0 || simReads[i] > 0)
                sb.append("\n  ").append(names.get(i)).append(" simReads=").append(simReads[i])
                  .append(" uiRefused=").append(uiRefused[i]).append(simOwned[i] ? "" : " (display-only)");
        return sb.toString();
    }
}

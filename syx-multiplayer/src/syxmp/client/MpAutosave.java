package syxmp.client;

import game.GAME;
import syxmp.util.MpLog;
import view.main.VIEW;

/**
 * Host-side autosave for multiplayer. Vanilla's autosave is switched off in a session (it is driven
 * by each client's wall clock), which left a long co-op game with no protection against a crash.
 * Here the host alone writes a rotating "MP-AutoSave" every few minutes; saving does not change the
 * simulation (the same save pipeline produces join points and state hashes), so only the host
 * hitches for a moment. Any of these saves can be hosted again from the multiplayer menu.
 *
 * -Dsyxmp.autosave.minutes=N sets the interval (default 10, 0 = off).
 */
public final class MpAutosave {

    private static final long INTERVAL_MS =
            (long) (Double.parseDouble(System.getProperty("syxmp.autosave.minutes", "10")) * 60_000);
    private static final int KEEP = Integer.getInteger("syxmp.autosave.files", 3);
    private static long nextAt;
    private static int deferred;

    private MpAutosave() {
    }

    /** Once per frame, on the updater thread. */
    public static void frame() {
        if (INTERVAL_MS <= 0 || !Multiplayer.active() || !Multiplayer.session.isHost) {
            nextAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (nextAt == 0)
            nextAt = now + INTERVAL_MS;
        // During a join or resync: wait, keeping the schedule (restarting it on every rejoin meant no
        // autosave at all in a session with frequent resyncs).
        if (!TickController.inLockstep() || Multiplayer.reloading || TickController.desynced
                || TickController.simulatingTarget >= 0)
            return;
        if (now < nextAt)
            return;
        try {
            boolean can = VIEW.canSave(), good = VIEW.current().uiManager.isGoodTimeToSave();
            if (!can || !good) {
                nextAt = now + 5_000; // a dialog or tool is in the way: try again shortly
                if (++deferred % 12 == 1)
                    MpLog.info("multiplayer autosave deferred (canSave=" + can + " goodTime=" + good + ")");
                return;
            }
            deferred = 0;
        } catch (RuntimeException e) {
            nextAt = now + 5_000;
            if (++deferred % 12 == 1)
                MpLog.err("multiplayer autosave: cannot tell if saving is possible", e);
            return;
        }
        nextAt = now + INTERVAL_MS;
        boolean prev = Multiplayer.dontSync;
        Multiplayer.dontSync = true; // nothing the save path touches is player input
        long start = System.currentTimeMillis();
        try {
            boolean ok = GAME.saver().saveNamed("MP-AutoSave", KEEP, true);
            MpLog.info("multiplayer autosave " + (ok ? "written" : "FAILED") + " ("
                    + (System.currentTimeMillis() - start) + "ms)");
        } catch (RuntimeException e) {
            MpLog.err("multiplayer autosave failed", e);
        } finally {
            Multiplayer.dontSync = prev;
        }
    }
}

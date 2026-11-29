package syxmp.desync;

import syxmp.client.ClientCommands;
import syxmp.client.Multiplayer;
import syxmp.client.TickController;

/**
 * Periodic full-state check in normal play. The RNG fingerprints of the sync opinions catch a
 * simulation that consumed randomness differently, but saved state can drift without that (seen
 * in two-PC tests). Every few minutes the host issues the hash command; every client hashes its
 * state per subsystem at the same tick and compares with the host's table (SyncCoordinator).
 *
 * Cost: one in-memory save per check (about a second on a mid-size city) on every client.
 * -Dsyxmp.statecheck.minutes=N sets the interval (default 5, 0 = off).
 */
public final class StateCheck {

    private static final long INTERVAL_MS =
            (long) (Double.parseDouble(System.getProperty("syxmp.statecheck.minutes", "5")) * 60_000);
    private static long nextAt;

    private StateCheck() {
    }

    /** Once per frame. */
    public static void frame() {
        if (INTERVAL_MS <= 0 || !Multiplayer.active() || !Multiplayer.session.isHost) {
            nextAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (nextAt == 0)
            nextAt = now + INTERVAL_MS;
        // Busy (a join or resync in progress, nobody else here): keep the schedule and check once it
        // is over. Restarting the interval here meant that with a rejoin every few minutes the check
        // never came due (one check in a 15-minute two-player session).
        if (!TickController.inLockstep() || Multiplayer.reloading || TickController.desynced
                || TickController.simulatingTarget >= 0 || Multiplayer.session.players.size() < 2)
            return;
        if (now < nextAt)
            return;
        nextAt = now + INTERVAL_MS;
        syxmp.net.ByteWriter w = new syxmp.net.ByteWriter(1);
        w.writeByte(0);
        ClientCommands.send(syxmp.common.CommandType.DEBUG_TOOLS, w);
    }
}

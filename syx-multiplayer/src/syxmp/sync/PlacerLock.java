package syxmp.sync;

import settlement.main.SETT;
import settlement.room.main.placement.RoomPlacer;
import syxmp.client.Multiplayer;
import syxmp.client.MultiplayerSession.PlayerListEntry;
import syxmp.util.MpLog;

/**
 * The room placer is ONE shared simulation object: staging a blueprint (RoomPlacer.init) clears
 * whatever plan is in it. In co-op that means a player opening any room from the build menu wiped
 * the room another player was in the middle of designing.
 *
 * This is an advisory, issuer-side lock: whoever put the first tile into the current plan owns it,
 * and other players cannot stage a blueprint while that plan is non-empty and its owner has been
 * active recently. It gates UI only (no simulation state), so it needs no determinism: each client
 * derives it from the same command stream and its own wall clock.
 */
public final class PlacerLock {

    /** A plan whose owner issued no command for this long can be taken over. */
    private static final long IDLE_MS = Long.getLong("syxmp.placerlock.idle", 120_000);

    private static int owner = -1;
    private static long lastTouch;
    private static long lastNotice;

    private PlacerLock() {
    }

    public static void reset() {
        owner = -1;
    }

    public static boolean planNonEmpty() {
        try {
            RoomPlacer p = SETT.ROOMS().placement.placer;
            return p.blueprint() != null && (p.size() > 0 || p.hasHistory());
        } catch (RuntimeException e) {
            return false; // no settlement yet
        }
    }

    /** After every executed command (same order on every client). */
    public static void afterCommand(int playerId) {
        if (!planNonEmpty()) {
            owner = -1;
            return;
        }
        if (owner == -1)
            owner = playerId;
        if (owner == playerId)
            lastTouch = System.currentTimeMillis();
    }

    /** @return the name of the player whose plan would be wiped by staging now, or null if free. */
    public static String blockedBy() {
        if (!Multiplayer.active() || owner == -1 || owner == Multiplayer.session.playerId)
            return null;
        if (!planNonEmpty() || System.currentTimeMillis() - lastTouch > IDLE_MS)
            return null;
        for (PlayerListEntry e : Multiplayer.session.players)
            if (e.id == owner)
                return e.username;
        return null; // the owner left
    }

    /** Entry-hook handler for the UI methods that stage a blueprint: cancel while locked. */
    public static boolean refuse(Object self, Object[] args) {
        String who = blockedBy();
        if (who == null)
            return false;
        long now = System.currentTimeMillis();
        if (now - lastNotice > 1500) {
            lastNotice = now;
            MpLog.info("room planning refused: " + who + " has a room plan in progress");
            syxmp.client.state.ClientPlayingState.ChatLog.add("*",
                    who + " is planning a room. Wait until they build or cancel it.");
        }
        return true;
    }
}

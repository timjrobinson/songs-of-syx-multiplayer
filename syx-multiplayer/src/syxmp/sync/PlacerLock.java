package syxmp.sync;

import settlement.main.SETT;
import settlement.room.main.RoomBlueprintImp;
import settlement.room.main.placement.RoomPlacer;
import syxmp.client.Multiplayer;
import syxmp.client.MultiplayerSession.PlayerListEntry;
import syxmp.util.MpLog;

/**
 * The room placer is ONE shared simulation object: staging a blueprint (RoomPlacer.init) replaces
 * whatever is in it, and init(null) empties it. In co-op that meant a player opening (or closing)
 * the build menu wiped the room another player was designing, and the other player's still-open
 * placement tool then rendered against an empty placer and crashed the game (NPE in
 * PlacerArea.isPlacable, first two-player test).
 *
 * Two parts, both UI-only (no simulation state, so no determinism needed):
 * - Ownership: whoever last staged a blueprint owns the placer until it is emptied (built or
 *   cancelled) or they are idle for 2 minutes. Other players cannot stage or clear it meanwhile.
 * - Guard: after every command, if the placer no longer holds what this player's open room tool
 *   was working on, that tool is closed (with a chat note) instead of drawing against it.
 */
public final class PlacerLock {

    /** An owner that issued no command for this long can be taken over. */
    private static final long IDLE_MS = Long.getLong("syxmp.placerlock.idle", 120_000);

    private static int owner = -1;
    private static long lastTouch;
    private static long lastNotice;
    private static RoomBlueprintImp lastBlueprint;

    private PlacerLock() {
    }

    public static void reset() {
        owner = -1;
        lastBlueprint = null;
    }

    private static RoomPlacer placer() {
        return SETT.ROOMS().placement.placer;
    }

    public static boolean planNonEmpty() {
        try {
            RoomPlacer p = placer();
            return p.blueprint() != null && (p.size() > 0 || p.hasHistory());
        } catch (RuntimeException e) {
            return false; // no settlement yet
        }
    }

    private static int me() {
        return Multiplayer.session == null ? -2 : Multiplayer.session.playerId;
    }

    /** The issuer staged locally at once (AutoSync.stagePlacer): it owns the placer. */
    public static void stagedLocally() {
        try {
            lastBlueprint = placer().blueprint();
            owner = lastBlueprint == null ? -1 : me();
            lastTouch = System.currentTimeMillis();
        } catch (RuntimeException e) {
            // no settlement
        }
    }

    /** After every executed command (same order on every client). */
    public static void afterCommand(int playerId) {
        RoomBlueprintImp bp;
        try {
            bp = placer().blueprint();
        } catch (RuntimeException e) {
            return;
        }
        if (bp != lastBlueprint) {
            lastBlueprint = bp;
            owner = bp == null ? -1 : playerId;
            lastTouch = System.currentTimeMillis();
            if (playerId != me())
                closeLocalRoomTool(bp == null ? null : playerName(playerId));
        } else if (bp != null && playerId == owner) {
            lastTouch = System.currentTimeMillis();
        } else if (bp != null && owner == -1) {
            owner = playerId;
            lastTouch = System.currentTimeMillis();
        }
        // (A change by this player's own command is its own UI flow: building re-stages the same
        // blueprint right after create, and that tool must stay open.)
    }

    /** Close this player's room-placement tool if one is open (it would draw against a changed placer). */
    private static void closeLocalRoomTool(String takenBy) {
        try {
            view.tool.Tool t = view.main.VIEW.s().tools.current();
            if (!(t instanceof view.tool.ToolPlacer tp))
                return;
            Object p = tp.getCurrent();
            if (p == null || !p.getClass().getName().startsWith("settlement.room.main.placement."))
                return;
            view.main.VIEW.s().tools.place(null);
            if (takenBy != null)
                syxmp.client.state.ClientPlayingState.ChatLog.add("*", takenBy + " started planning a room; your room tool was closed.");
            MpLog.info("closed the local room tool: the shared placer changed");
        } catch (RuntimeException e) {
            MpLog.err("could not close the local room tool", e);
        }
    }

    private static String playerName(int id) {
        if (Multiplayer.session != null)
            for (PlayerListEntry e : Multiplayer.session.players)
                if (e.id == id)
                    return e.username;
        return "another player";
    }

    /** @return the name of the player whose plan would be replaced by staging now, or null if free. */
    public static String blockedBy() {
        if (!Multiplayer.active() || owner == -1 || owner == me())
            return null;
        try {
            if (placer().blueprint() == null)
                return null;
        } catch (RuntimeException e) {
            return null;
        }
        if (System.currentTimeMillis() - lastTouch > IDLE_MS)
            return null;
        for (PlayerListEntry e : Multiplayer.session.players)
            if (e.id == owner)
                return e.username;
        return null; // the owner left
    }

    /** Entry-hook handler for the calls that stage or clear the placer: cancel while someone else owns it. */
    public static boolean refuse(Object self, Object[] args) {
        String who = blockedBy();
        if (who == null)
            return false;
        long now = System.currentTimeMillis();
        boolean opening = args != null && args.length > 0 && args[0] != null;
        if (opening && now - lastNotice > 1500) {
            lastNotice = now;
            MpLog.info("room planning refused: " + who + " has the room planner");
            syxmp.client.state.ClientPlayingState.ChatLog.add("*",
                    who + " is planning a room. Wait until they build or cancel it.");
        }
        return true;
    }
}

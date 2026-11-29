package syxmp.desync;

import java.util.ArrayDeque;
import java.util.Deque;

import syxmp.client.JoinPoints;
import syxmp.client.Multiplayer;
import syxmp.client.TickController;
import syxmp.common.Packets;
import syxmp.net.ByteWriter;
import syxmp.util.MpLog;

/**
 * Collects local sync opinions, exchanges them (host is the reference, like
 * RW-MP without an arbiter), and flags desyncs. Port of SyncCoordinator.
 */
public final class SyncCoordinator {

    private static final int KEEP = 30;

    private static ClientSyncOpinion current;
    private static final Deque<ClientSyncOpinion> local = new ArrayDeque<>();
    private static final Deque<ClientSyncOpinion> remote = new ArrayDeque<>();

    private SyncCoordinator() {
    }

    public static void reset() {
        current = null;
        local.clear();
        remote.clear();
    }

    /** Called at every Timer unit boundary from TickController. */
    public static void onTimerUnit(int timer) {
        if (current != null && timer - current.startTimer >= ClientSyncOpinion.WINDOW)
            finishWindow();
        if (current == null) {
            current = new ClientSyncOpinion(timer - timer % ClientSyncOpinion.WINDOW);
            current.simulating = TickController.simulatingTarget >= 0;
            if (JoinPoints.lastJoinPointTimer >= current.startTimer) {
                current.joinPointTimer = JoinPoints.lastJoinPointTimer;
                current.joinPointHash = JoinPoints.lastJoinPointHash;
            }
        }
    }

    public static void recordSubStep(int fingerprint, int updateI, int timer) {
        if (current != null) {
            current.subStepStates.add(fingerprint);
            current.subStepUpdateI.add(updateI);
            current.subStepTimer.add(timer);
        }
    }

    /** Called by dev.SaveDiff when a hash command executed (same tick on every client). */
    public static void recordStateHashes(java.util.List<syxmp.dev.SaveDiff.Entry> entries) {
        if (current == null)
            return;
        current.stateKeys = new java.util.ArrayList<>();
        current.stateHashes = new java.util.ArrayList<>();
        // While a room plan is in progress its issuer's copy carries UI-only tile flags (item hover /
        // preview bits in the planning instance); they vanish at construct or cancel. Not comparable.
        boolean planning = syxmp.sync.PlacerLock.planNonEmpty();
        for (syxmp.dev.SaveDiff.Entry e : entries) {
            if (planning && (e.key().equals("SETT") || e.key().equals("SETT/TMAP")
                    || e.key().equals("TMAP/settlement.room.main.ROOMS")))
                continue;
            current.stateKeys.add(e.key());
            current.stateHashes.add(e.hash() * 31 + e.length());
        }
    }

    /** Number of state-hash comparisons made against the host this session, and how many differed. */
    public static int stateChecks, stateMismatches;

    public static void recordCommand(int fingerprint) {
        if (current != null)
            current.commandStates.add(fingerprint);
    }

    private static void finishWindow() {
        ClientSyncOpinion finished = current;
        current = null;
        local.add(finished);
        while (local.size() > KEEP)
            local.poll();

        // The host's opinion is the reference everyone compares against
        if (Multiplayer.session != null && Multiplayer.session.isHost) {
            ByteWriter w = new ByteWriter(finished.subStepStates.size() * 4 + 64);
            finished.serialize(w);
            Multiplayer.session.connection.send(Packets.CLIENT_SYNC_INFO, w);
        }
        tryCompare();
    }

    public static void addRemoteOpinion(ClientSyncOpinion opinion) {
        remote.add(opinion);
        while (remote.size() > KEEP)
            remote.poll();
        tryCompare();
    }

    private static void tryCompare() {
        java.util.List<ClientSyncOpinion> matched = new java.util.ArrayList<>();
        for (ClientSyncOpinion r : remote) {
            for (ClientSyncOpinion l : local) {
                if (l.startTimer != r.startTimer)
                    continue;
                // Fast-forwarding clients replay commands but their sub-step
                // trace can be incomplete; only equal-footing windows compare.
                if (l.simulating != r.simulating)
                    continue;
                String diff = l.compareTo(r);
                if (diff != null) {
                    onDesync(l.startTimer, diff);
                    return;
                }
                if (l.stateKeys != null && r.stateKeys != null) {
                    // Not (yet) a resync trigger: the RNG fingerprints can agree while saved state
                    // differs. Name the sections so the cause can be found.
                    String sd = l.stateDiff(r);
                    stateChecks++;
                    if (sd != null && sd.trim().equals("MESSAGES")) {
                        // Each player's own message inbox (read, dismissed): differs by design and
                        // never resyncs. Not an error; logged so the check is still visible.
                        MpLog.info("state check ok in window " + l.startTimer + " (per-player messages differ, expected)");
                    } else if (sd != null) {
                        stateMismatches++;
                        MpLog.err("STATE MISMATCH vs host in window " + l.startTimer + ": " + sd);
                        String act = actOnStateMismatch(sd);
                        if (act != null) {
                            onDesync(l.startTimer, "state mismatch in " + act);
                            return;
                        }
                    } else {
                        MpLog.info("state check ok in window " + l.startTimer);
                        mismatchedBeforeResync.clear();
                    }
                }
                matched.add(r);
                break;
            }
        }
        remote.removeAll(matched);
    }

    /** Sections that still differed right after a resync for them: reported, no longer acted on. */
    private static final java.util.Set<String> tolerated = new java.util.HashSet<>();
    private static final java.util.Set<String> mismatchedBeforeResync = new java.util.HashSet<>();
    private static long toleratedSeed;

    /**
     * Decide whether a state mismatch should resync this client. A resync replaces our state with
     * the host's, so a section that differs AGAIN at the first check after one is not simulation
     * drift (it is per-player or load-dependent data): tolerate it for the rest of the session
     * instead of resyncing every few minutes.
     * @return the sections to resync for, or null to only report.
     */
    private static String actOnStateMismatch(String sections) {
        // Tolerance is per host session (a resync makes a new MultiplayerSession but keeps the seed).
        long seed = Multiplayer.session == null ? 0 : Multiplayer.session.rngSeed;
        if (seed != toleratedSeed) {
            toleratedSeed = seed;
            tolerated.clear();
            mismatchedBeforeResync.clear();
        }
        java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList(sections.split(" ")));
        // SETT and SETT/TMAP are aggregates of the SETT/* and TMAP/* sections: act on the leaves.
        boolean leaf = false;
        for (String k : all)
            if (k.startsWith("SETT/") && !k.equals("SETT/TMAP") || k.startsWith("TMAP/"))
                leaf = true;
        if (leaf) {
            all.remove("SETT");
            all.remove("SETT/TMAP");
        }
        for (String k : new java.util.ArrayList<>(all))
            if (k.startsWith("WORLD/"))
                all.remove("WORLD"); // aggregate of the WORLD/* systems
        for (String k : all)
            if (mismatchedBeforeResync.contains(k) && tolerated.add(k))
                MpLog.err("state section " + k + " differs again right after a resync: ignoring it for this session");
        mismatchedBeforeResync.clear();
        // The message log stores per-player UI state (which messages this player has been shown),
        // which flips on each client's own wall clock: report it, never resync for it.
        all.remove("MESSAGES");
        all.removeAll(tolerated);
        if (all.isEmpty() || Multiplayer.session == null || Multiplayer.session.isHost)
            return null;
        mismatchedBeforeResync.addAll(all);
        return String.join(" ", all);
    }

    private static void onDesync(int atTimer, String what) {
        if (TickController.desynced)
            return;
        TickController.desynced = true;
        MpLog.err("DESYNC: " + what);
        syxmp.dev.RndTrace.dumpRing("local detection: " + what);
        java.nio.file.Path report = DesyncReport.write(what, local, remote);
        ByteWriter w = new ByteWriter(8);
        w.writeInt(atTimer);
        Multiplayer.session.connection.send(Packets.CLIENT_DESYNCED, w);
        syxmp.client.state.ClientPlayingState.ChatLog.add("*", "desync detected (" + what + "); resyncing"
                + (report != null ? " — report: " + report.getFileName() : ""));
        try {
            game.GAME.Notify("SyxMP: desync detected, resyncing...");
        } catch (RuntimeException e) {
            // no game
        }
        if (!Multiplayer.session.isHost && !"1".equals(System.getProperty("syxmp.noresync"))) {
            // Rejoin a second later, outside the tick that detected it and after the CLIENT_DESYNCED
            // packet has left (closing the Steam connection at once dropped it: the host never logged it).
            resyncAt = System.currentTimeMillis() + 1000;
            resyncReason = "desync at " + atTimer;
        }
    }

    private static long resyncAt;
    private static String resyncReason;

    /** Once per frame from TickController. */
    public static void frame() {
        if (resyncAt != 0 && System.currentTimeMillis() >= resyncAt) {
            resyncAt = 0;
            syxmp.client.ClientConnect.resync(resyncReason);
        }
    }
}

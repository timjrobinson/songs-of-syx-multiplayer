package syxmp.desync;

import java.util.ArrayList;
import java.util.List;

import syxmp.net.ByteReader;
import syxmp.net.ByteWriter;

/**
 * One window of desync-detection evidence, port of RW-MP's ClientSyncOpinion.
 *
 * We reseed RND per sub-step, so instead of RW's accumulated Rand state we
 * fingerprint each sub-step with one post-step RND draw: it hashes
 * (sessionSeed, updateI, number of draws the sub-step consumed) and diverges
 * the moment any client's simulation consumes the RNG differently. Commands
 * are fingerprinted the same way after execution. A full-state raw-save hash
 * (join points) rides along when available.
 */
public final class ClientSyncOpinion {

    /** Timer units covered per opinion (RW uses 30). */
    public static final int WINDOW = 30;

    public final int startTimer;
    public final List<Integer> subStepStates = new ArrayList<>();
    /** Parallel to subStepStates: GAME.updateI and Timer of each sub-step (diagnostics). */
    public final List<Integer> subStepUpdateI = new ArrayList<>();
    public final List<Integer> subStepTimer = new ArrayList<>();
    public final List<Integer> commandStates = new ArrayList<>();
    public boolean simulating;
    public long joinPointHash;
    public int joinPointTimer = -1;
    /** Per-subsystem state hashes taken inside this window by a hash command (dev.SaveDiff); null if none. */
    public List<String> stateKeys;
    public List<Long> stateHashes;

    public ClientSyncOpinion(int startTimer) {
        this.startTimer = startTimer;
    }

    public void serialize(ByteWriter w) {
        w.writeInt(startTimer);
        w.writeBool(simulating);
        w.writeInt(subStepStates.size());
        for (int i = 0; i < subStepStates.size(); i++) {
            w.writeInt(subStepStates.get(i));
            w.writeInt(subStepUpdateI.get(i));
            w.writeInt(subStepTimer.get(i));
        }
        w.writeInt(commandStates.size());
        for (int s : commandStates)
            w.writeInt(s);
        w.writeInt(joinPointTimer);
        w.writeLong(joinPointHash);
        w.writeInt(stateKeys == null ? 0 : stateKeys.size());
        if (stateKeys != null)
            for (int i = 0; i < stateKeys.size(); i++) {
                w.writeString(stateKeys.get(i));
                w.writeLong(stateHashes.get(i));
            }
    }

    public static ClientSyncOpinion deserialize(ByteReader r) {
        ClientSyncOpinion o = new ClientSyncOpinion(r.readInt());
        o.simulating = r.readBool();
        int n = r.readInt();
        for (int i = 0; i < n; i++) {
            o.subStepStates.add(r.readInt());
            o.subStepUpdateI.add(r.readInt());
            o.subStepTimer.add(r.readInt());
        }
        n = r.readInt();
        for (int i = 0; i < n; i++)
            o.commandStates.add(r.readInt());
        o.joinPointTimer = r.readInt();
        o.joinPointHash = r.readLong();
        n = r.readInt();
        if (n > 0) {
            o.stateKeys = new ArrayList<>();
            o.stateHashes = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                o.stateKeys.add(r.readString());
                o.stateHashes.add(r.readLong());
            }
        }
        return o;
    }

    /** @return a description of the first difference, or null if equivalent. */
    public String compareTo(ClientSyncOpinion other) {
        if (startTimer != other.startTimer)
            return "window mismatch " + startTimer + " vs " + other.startTimer;
        // (The whole-save hash taken at a join point is NOT compared: the save contains per-player
        // sections - achievement counters, camera, which messages were seen - so with two players
        // already in the game it differed at every join point and every third join or /joinpoint
        // was a false desync. The per-section state check does this job, with those sections left out.)
        String r = compareLists(subStepStates, other.subStepStates, "sub-step");
        if (r != null)
            return r + describeSubSteps(other);
        return compareLists(commandStates, other.commandStates, "command");
    }

    /**
     * Sections that legitimately differ per player: achievement counters read from the local
     * profile and each player's own camera/view state. Nothing in the sim reads them.
     */
    private static boolean perPlayerSection(String key) {
        return key.equals("COUNTS") || key.equals("SETT_VIEW") || key.equals("VIEW") || key.startsWith("VIEW_")
                || key.equals("S_BATTLEVIEW") || key.equals("BATTLE_VIEW");
    }

    /**
     * Compare the per-subsystem state hashes both sides took in this window.
     * @return the names of the sections that differ (space separated), or null if none / not comparable.
     */
    public String stateDiff(ClientSyncOpinion other) {
        if (stateKeys == null || other.stateKeys == null)
            return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < stateKeys.size(); i++) {
            String k = stateKeys.get(i);
            if (perPlayerSection(k))
                continue;
            int j = other.stateKeys.indexOf(k);
            if (j < 0 || !stateHashes.get(i).equals(other.stateHashes.get(j)))
                sb.append(sb.length() > 0 ? " " : "").append(k);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private String describeSubSteps(ClientSyncOpinion other) {
        StringBuilder sb = new StringBuilder(" [local: ");
        for (int i = 0; i < subStepStates.size(); i++)
            sb.append(subStepTimer.get(i)).append('/').append(subStepUpdateI.get(i)).append(' ');
        sb.append("| remote: ");
        for (int i = 0; i < other.subStepStates.size(); i++)
            sb.append(other.subStepTimer.get(i)).append('/').append(other.subStepUpdateI.get(i)).append(' ');
        return sb.append(']').toString();
    }

    private String compareLists(List<Integer> a, List<Integer> b, String what) {
        if (a.size() != b.size())
            return what + " count " + a.size() + " vs " + b.size()
                    + " in window " + startTimer;
        for (int i = 0; i < a.size(); i++)
            if (!a.get(i).equals(b.get(i)))
                return what + " state #" + i + " differs in window " + startTimer;
        return null;
    }
}

package syxmp.sync;

import snake2d.util.misc.ACTION;
import syxmp.client.ClientCommands;
import syxmp.client.Multiplayer;
import syxmp.common.CommandType;
import syxmp.net.ByteReader;
import syxmp.net.ByteWriter;
import syxmp.util.MpLog;
import view.main.VIEW;

/**
 * Yes/no prompts the SIMULATION opens (settlement/battle/invasion/Invasion.java:352: "we have
 * routed N enemies, take them prisoner?"). The prompt appears on every PC at the same tick, but its
 * yes/no ACTION objects ran on the clicking PC only, changing the game there alone.
 *
 * The prompt's activation is recorded when it happens in simulation context (same moment and same
 * order on every client, so a counter identifies it); the action's exe() in interface context
 * becomes an ACTION command, and every client then runs its own copy of that action and closes
 * its prompt. First answer wins.
 */
public final class PromptSync {

    private static ACTION pendingYes, pendingNo;
    private static int pendingId;

    private PromptSync() {
    }

    /** Entry hook of IPromtYesNO.activate(message, yes, no, dismissable); never cancels. */
    public static boolean onActivate(Object self, Object[] args) {
        if (Multiplayer.active() && (Multiplayer.ticking || Multiplayer.executingCmds)) {
            pendingId++;
            pendingYes = (ACTION) args[1];
            pendingNo = (ACTION) args[2];
        } else {
            pendingYes = pendingNo = null; // a prompt the player opened: its actions are ordinary UI code
        }
        return false;
    }

    /** Entry hook of the simulation prompt's action classes: in interface context, send instead of run. */
    public static boolean onAnswer(Object self, Object[] args) {
        if (!Multiplayer.shouldSync())
            return false;
        boolean yes = self == pendingYes;
        if (!yes && self != pendingNo) {
            MpLog.err("prompt answer for a prompt that is not pending; ignored: " + self.getClass().getName());
            return true;
        }
        ByteWriter w = new ByteWriter(8);
        w.writeByte(SyncActions.PROMPT_ANSWER);
        w.writeInt(pendingId);
        w.writeBool(yes);
        ClientCommands.send(CommandType.ACTION, w);
        return true;
    }

    static void execute(ByteReader r) {
        int id = r.readInt();
        boolean yes = r.readBool();
        if (id != pendingId || pendingYes == null && pendingNo == null) {
            MpLog.debug("prompt " + id + " already answered");
            return;
        }
        ACTION a = yes ? pendingYes : pendingNo;
        pendingYes = pendingNo = null;
        MpLog.info("prompt " + id + " answered " + (yes ? "yes" : "no"));
        if (a != null)
            a.exe();
        VIEW.inters().yesNo.deactivate(); // (the other players' copy of the prompt)
    }

    /** Dev: is a simulation-opened prompt waiting for an answer? */
    public static boolean pending() {
        return pendingYes != null || pendingNo != null;
    }

    /** Dev (DevAuto -Dsyxmp.autoprompt): click yes/no as the button would (UI context: becomes a command). */
    public static void answerForTest(boolean yes) {
        ACTION a = yes ? pendingYes : pendingNo;
        if (a != null)
            a.exe();
        else
            MpLog.info("prompt has no " + (yes ? "yes" : "no") + " action");
    }

    /** Every (re)load: prompts are not part of the saved game. */
    public static void reset() {
        pendingYes = pendingNo = null;
        pendingId = 0;
    }
}

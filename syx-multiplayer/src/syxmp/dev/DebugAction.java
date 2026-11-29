package syxmp.dev;

import java.lang.reflect.Field;
import java.util.Map;

import snake2d.util.gui.clickable.CLICKABLE;
import snake2d.util.misc.ACTION;
import syxmp.client.ClientCommands;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Dev only: run one of the game's debug-panel actions (IDebugPanel, e.g. "RAIDER appear cap") on
 * EVERY client at the same tick, as a DEBUG_TOOLS command (tool 1). The command reseeds RND first,
 * so actions that roll dice do so identically. Used by scripted two-PC runs to start raids and
 * battles; not reachable from the player UI.
 */
public final class DebugAction {

    private DebugAction() {
    }

    /** Issue the command (any client). */
    public static void send(String name) {
        syxmp.net.ByteWriter w = new syxmp.net.ByteWriter(64);
        w.writeByte(1);
        w.writeString(name);
        ClientCommands.send(syxmp.common.CommandType.DEBUG_TOOLS, w);
    }

    /** Execute (inside the command, every client). */
    public static void run(String name) {
        try {
            // The static registration map is cleared when the previous game is disposed (after a
            // join-point reload it is empty); the panel instance keeps its own copy.
            // The general panel (VIEW.inters().debugpanel) and the city / world panels (IDebugPanelSett:
            // "Invade Small", IDebugPanelWorld) each keep their own items.
            CLICKABLE c = null;
            int known = 0;
            for (Object panel : new Object[] {view.main.VIEW.inters().debugpanel, view.main.VIEW.s().debug,
                    view.main.VIEW.world().debug}) {
                if (panel == null || c != null)
                    continue;
                Object type = ReflectUtil.field(view.interrupter.IDebugPanelAbs.class, "current").get(panel);
                Map<?, ?> items = (Map<?, ?>) ReflectUtil.field(type.getClass(), "items").get(type);
                known += items.size();
                for (Map.Entry<?, ?> e : items.entrySet())
                    if (String.valueOf(e.getKey()).equalsIgnoreCase(name))
                        c = (CLICKABLE) e.getValue();
            }
            if (c == null) {
                MpLog.err("debug action not found: " + name + " (" + known + " known)");
                return;
            }
            Field af = ReflectUtil.field(CLICKABLE.ClickableAbs.class, "clickAction");
            ACTION a = (ACTION) af.get(c);
            if (a == null) {
                MpLog.err("debug action has no action: " + name);
                return;
            }
            a.exe();
            MpLog.info("debug action run: " + name);
        } catch (ReflectiveOperationException | RuntimeException e) {
            MpLog.err("debug action failed: " + name, e);
        }
    }
}

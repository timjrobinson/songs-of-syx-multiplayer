package syxmp.client;

/**
 * The game creates its borderless window as a monitor-sized fullscreen window, and with the
 * launcher's "Iconify" option on (the default) GLFW minimises it whenever it loses focus: clicking
 * another application hid the game. In co-op a minimised game also slows or stalls the shared clock
 * for everyone, so with the mod installed the window never auto-minimises. Set
 * autoIconify=1 in <data>/settings/SyxMultiplayer.txt to get the vanilla behaviour back.
 */
public final class WindowFix {

    private WindowFix() {
    }

    /** Replaces SETTINGS.autoIconify() in snake2d.GraphicContext (the GLFW_AUTO_ICONIFY hint). */
    public static boolean autoIconify(snake2d.SETTINGS s) {
        try {
            if ("1".equals(syxmp.ui.MpSettings.get("autoIconify", "0")))
                return s.autoIconify();
        } catch (Throwable t) {
            // settings unreadable this early: keep the window up
        }
        return false;
    }
}

package syxmp.dev;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import snake2d.CORE;
import snake2d.Input;
import snake2d.MButt;
import snake2d.Mouse;
import snake2d.util.gui.renderable.RENDEROBJ;
import syxmp.client.Multiplayer;
import syxmp.client.TickController;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Dev only: virtual mouse and keyboard that go through the game's REAL input path, for user-like
 * testing. Clicks are appended to snake2d.Mouse's click queue and dispatched by Mouse.poll exactly
 * like GLFW button presses (Menu.mouseClick / VIEW.mouseClick -> every widget handler); the pointer
 * is the CORE mouse coordinate every hover reads. While a robot runs, Mouse.update (which copies the
 * OS cursor) is skipped, so the real cursor neither interferes nor is moved.
 *
 *   -Dsyxmp.uijoin=host:port   join from the main menu by clicking: MULTIPLAYER entry, the name and
 *                              address fields (each clicked twice, then typed into), "join game".
 *   -Dsyxmp.monkey=SEED        in game: random hovers and clicks over the whole screen, a few per
 *                              second, on any client; logged to <logs>/syxmp-monkey.txt. Leaving the
 *                              game is refused, and the Esc menu is closed instead of clicked.
 *   -Dsyxmp.monkey.rate=N      frames between monkey actions (default 12).
 */
public final class UiRobot {

    private static final String UIJOIN = System.getProperty("syxmp.uijoin");
    private static final String MONKEY = System.getProperty("syxmp.monkey");
    /** -Dsyxmp.showcase=1: for README captures: a slow pointer circle (no clicks), one chat line, and
     *  (joiner) the multiplayer panel open for a while. -Dsyxmp.showcase.chat=TEXT sets the line. */
    private static final String SHOWCASE = System.getProperty("syxmp.showcase");
    private static final int RATE = Integer.getInteger("syxmp.monkey.rate", 12);
    /** -Dsyxmp.purity=SEED: UI purity test (see purityTick). */
    private static final String PURITY = System.getProperty("syxmp.purity");
    public static final boolean ACTIVE = UIJOIN != null || MONKEY != null || SHOWCASE != null || PURITY != null;
    /** True while the purity test holds the simulation still (TickController runs no Timer unit). */
    public static volatile boolean holdTicks;

    private static Field fClicks, fClickCurrent, fListener;
    private static Method mAcceptChar;
    private static java.util.Random rnd;
    private static PrintWriter log;

    private UiRobot() {
    }

    // --- primitives ---------------------------------------------------------------------------

    private static Mouse mouse() {
        return CORE.getInput().getMouse();
    }

    public static void move(int x, int y) {
        mouse().getCoo().set(x, y);
    }

    public static void moveTo(RENDEROBJ o) {
        move(o.body().cX(), o.body().cY());
    }

    /** Queue a button press; Mouse.poll dispatches it this frame like a real click. */
    public static void click(MButt b, boolean dbl) {
        try {
            if (fClicks == null) {
                fClicks = ReflectUtil.field(Mouse.class, "clicks");
                fClickCurrent = ReflectUtil.field(Mouse.class, "clickCurrent");
            }
            MButt[] q = (MButt[]) fClicks.get(mouse());
            int n = fClickCurrent.getInt(mouse());
            if (n >= q.length)
                return;
            q[n] = b;
            fClickCurrent.setInt(mouse(), n + 1);
            if (dbl)
                ReflectUtil.field(MButt.class, "isDouble").setBoolean(b, true);
        } catch (ReflectiveOperationException e) {
            MpLog.err("ui robot: cannot queue a click", e);
        }
    }

    /** Type into whichever text field is listening (what a focused field receives from GLFW). */
    public static boolean type(String s) {
        try {
            if (fListener == null) {
                fListener = ReflectUtil.field(snake2d.KeyBoard.class, "listener");
                mAcceptChar = ReflectUtil.method(Input.CHAR_LISTENER.class, "acceptChar", char.class);
            }
            Object l = fListener.get(CORE.getInput().getKeyboard());
            if (l == null)
                return false;
            for (char c : s.toCharArray())
                mAcceptChar.invoke(l, c);
            return true;
        } catch (ReflectiveOperationException e) {
            MpLog.err("ui robot: cannot type", e);
            return false;
        }
    }

    private static void note(String s) {
        MpLog.info("[robot] " + s);
        try {
            if (log == null) {
                Path dir = syxmp.agent.AgentInstaller.dataDir().resolve("logs");
                Files.createDirectories(dir);
                log = new PrintWriter(Files.newBufferedWriter(dir.resolve("syxmp-monkey.txt")), true);
            }
            log.println(System.currentTimeMillis() + " t" + TickController.timer + " " + s);
        } catch (Exception e) {
            // logging only
        }
    }

    /** Entry hook on snake2d.Mouse.update: while a robot runs the OS cursor is not copied in. */
    public static boolean skipMouseUpdate() {
        return ACTIVE;
    }

    // --- menu join flow -----------------------------------------------------------------------

    private static int menuFrames, menuStep;

    /** Once per main-menu frame (MenuDriver), with the Menu instance. */
    public static void menuTick(Object menuSelf) {
        if (UIJOIN == null || menuStep > 20 || Multiplayer.active())
            return;
        menuFrames++;
        if (menuFrames < 60 || menuFrames % 20 != 0)
            return; // one step every 20 frames, so a move is hovered before the click
        try {
            boolean logo = ReflectUtil.field(menuSelf.getClass(), "hasLogo").getBoolean(menuSelf);
            boolean intro = ReflectUtil.field(menuSelf.getClass(), "hasIntro").getBoolean(menuSelf);
            Object current = ReflectUtil.field(menuSelf.getClass(), "current").get(menuSelf);
            boolean onMp = current instanceof menu.SyxMpMenu;
            syxmp.ui.MpMenuScreen sc = syxmp.ui.MpMenuScreen.devLast;
            if (logo || intro) {
                click(MButt.LEFT, false);
                note("click to skip the " + (logo ? "logo" : "intro"));
                return;
            }
            if (menuStep <= 2 && onMp)
                menuStep = 3;
            switch (menuStep) {
                case 0 -> { if (menu.SyxMpMenu.devEntry != null) { moveTo(menu.SyxMpMenu.devEntry); note("hover MULTIPLAYER"); menuStep = 1; } }
                case 1 -> { click(MButt.LEFT, false); note("click MULTIPLAYER"); menuStep = 2; }
                case 2 -> { note("MULTIPLAYER did not open; retrying"); menuStep = 0; }
                case 3 -> { moveTo(sc.devName()); menuStep++; }
                case 4 -> { click(MButt.LEFT, false); note("click name field"); menuStep++; }
                case 5 -> { click(MButt.LEFT, false); note("click name field again (caret)"); menuStep++; }
                case 6 -> {
                    sc.devName().text().clear();
                    note(type("joiner") ? "typed name" : "name field is not listening");
                    menuStep++;
                }
                case 7 -> { moveTo(sc.devAddress()); menuStep++; }
                case 8 -> { click(MButt.LEFT, false); note("click address field"); menuStep++; }
                case 9 -> { click(MButt.LEFT, false); note("click address field again (caret)"); menuStep++; }
                case 10 -> {
                    sc.devAddress().text().clear();
                    note(type(UIJOIN) ? "typed address " + UIJOIN : "address field is not listening");
                    menuStep++;
                }
                case 11 -> { moveTo(sc.devJoin); menuStep++; }
                case 12 -> { click(MButt.LEFT, false); note("click join game"); menuStep++; }
                case 13, 14, 15, 16, 17, 18 -> menuStep++; // give the join a few seconds
                case 19 -> { note("join did not start: retrying the join click"); menuStep = 11; }
                default -> { }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            MpLog.err("ui robot: menu step " + menuStep + " failed", e);
            menuStep = 99;
        }
    }

    // --- in-game monkey ------------------------------------------------------------------------

    private static int gameFrames, clicks;

    /** Once per game frame (TickController), on every client that has the flag. */
    public static void gameTick() {
        if (SHOWCASE != null)
            showcaseTick();
        if (PURITY != null)
            purityTick();
        if (MONKEY == null || !Multiplayer.active() || !TickController.inLockstep() || Multiplayer.reloading
                || TickController.simulatingTarget >= 0)
            return;
        // -Dsyxmp.monkey.hostonly=1: only the host clicks (the other side is the reference).
        if (System.getProperty("syxmp.monkey.hostonly") != null && !Multiplayer.session.isHost)
            return;
        if (Multiplayer.session.players.size() < 2 && System.getProperty("syxmp.monkey.hostonly") != null)
            return;
        if (rnd == null)
            rnd = new java.util.Random(Long.parseLong(MONKEY) ^ (Multiplayer.session.isHost ? 0 : 0x5bd1e995L));
        if (++gameFrames < 300 || gameFrames % RATE != 0)
            return;
        try {
            if (view.main.VIEW.inters().menu.isActivated()) {
                closeEscMenu();
                return;
            }
        } catch (RuntimeException e) {
            return;
        }
        // -Dsyxmp.monkey.view=sbattle|world|sett: keep the monkey in one view (stress that view's UI).
        String pin = System.getProperty("syxmp.monkey.view");
        if (pin != null) {
            try {
                view.main.VIEW.ViewSubSimple want = pin.equals("sbattle") ? view.main.VIEW.s().battle
                        : pin.equals("world") ? view.main.VIEW.world() : view.main.VIEW.s();
                if (!want.isActive())
                    want.activate();
            } catch (RuntimeException e) {
                MpLog.err("monkey: could not switch view", e);
            }
        }
        int w = CORE.getGraphics().nativeWidth, h = CORE.getGraphics().nativeHeight;
        int x = rnd.nextInt(w), y = rnd.nextInt(h);
        move(x, y);
        int roll = rnd.nextInt(100);
        String where = view.main.VIEW.current() == null ? "?" : view.main.VIEW.current().getClass().getSimpleName();
        if (roll < 55) {
            click(MButt.LEFT, false);
            note("#" + (++clicks) + " L " + x + "," + y + " in " + where);
        } else if (roll < 65) {
            click(MButt.RIGHT, false);
            note("#" + (++clicks) + " R " + x + "," + y + " in " + where);
        } // else: hover only (tooltips, hover handlers)
    }

    private static int showFrames;
    private static boolean chatted, panelShown;

    private static void showcaseTick() {
        if (!Multiplayer.active() || !TickController.inLockstep() || Multiplayer.session.players.size() < 2)
            return;
        showFrames++;
        int w = CORE.getGraphics().nativeWidth, h = CORE.getGraphics().nativeHeight;
        double t = showFrames / 90.0 + (Multiplayer.session.isHost ? 0 : Math.PI);
        move((int) (w / 2 + w * 0.22 * Math.cos(t)), (int) (h / 2 + h * 0.22 * Math.sin(t * 1.3)));
        boolean host = Multiplayer.session.isHost;
        if (!chatted && showFrames == (host ? 600 : 900)) {
            chatted = true;
            String msg = System.getProperty("syxmp.showcase.chat", host ? "Ready to build?" : "Ready, let's go!");
            syxmp.net.ByteWriter wr = new syxmp.net.ByteWriter();
            wr.writeString(msg);
            Multiplayer.session.connection.send(syxmp.common.Packets.CLIENT_CHAT, wr);
            note("chat: " + msg);
        }
        if (!host && !panelShown && showFrames == 1500) {
            panelShown = true;
            syxmp.ui.MpPanel.get().open(false);
            note("opened the multiplayer panel");
        }
    }

    // --- UI purity test ------------------------------------------------------------------------

    private static int pFrames, pPhase, pSteps, pHits;
    private static java.util.List<SaveDiff.Entry> pBefore;
    private static String pAction;
    private static final java.util.Map<String, Integer> pSeen = new java.util.TreeMap<>();

    /**
     * One instance (hosting, alone). Repeats: let the game run a moment, HOLD the simulation (no
     * Timer unit, no command, no sub-step), hash the whole saved state per section, do ONE UI thing
     * (hover, click, right-click, camera jump, zoom), let a few frames render, hash again. In
     * multiplayer the UI and the renderer must never change saved state by themselves (player
     * actions become commands, executed later), so any section that changed is a place where one
     * player's screen alters the game on their PC only: a desync source. Logged with the action;
     * results in <logs>/syxmp-monkey.txt and the log ("UI MUTATION").
     */
    private static void purityTick() {
        if (!Multiplayer.active() || !TickController.inLockstep() || Multiplayer.reloading
                || TickController.simulatingTarget >= 0)
            return;
        if (rnd == null)
            rnd = new java.util.Random(Long.parseLong(PURITY));
        pFrames++;
        try {
            switch (pPhase) {
                case 0 -> { // run normally for a while
                    if (pFrames < 300 && pSteps == 0 || pFrames < 25)
                        return;
                    if (view.main.VIEW.inters().menu.isActivated()) {
                        closeEscMenu();
                        return;
                    }
                    holdTicks = true;
                    pFrames = 0;
                    pPhase = 1;
                }
                case 1 -> { // two frames after the hold began: baseline (nothing mid-flight)
                    if (pFrames < 2)
                        return;
                    pBefore = SaveDiff.hashes();
                    pAction = purityAction();
                    pFrames = 0;
                    pPhase = 2;
                }
                case 2 -> {
                    if (pFrames < 4)
                        return;
                    java.util.List<SaveDiff.Entry> after = SaveDiff.hashes();
                    StringBuilder diff = new StringBuilder();
                    for (int i = 0; i < pBefore.size() && i < after.size(); i++) {
                        SaveDiff.Entry a = pBefore.get(i), b = after.get(i);
                        String k = a.key();
                        if (k.equals("COUNTS") || k.contains("VIEW") || k.equals("SETT") || k.equals("SETT/TMAP"))
                            continue; // per-player sections and aggregates
                        if (a.hash() != b.hash() || a.length() != b.length())
                            diff.append(diff.length() > 0 ? " " : "").append(k);
                    }
                    pSteps++;
                    if (diff.length() > 0) {
                        pHits++;
                        String where = view.main.VIEW.current() == null ? "?" : view.main.VIEW.current().getClass().getSimpleName();
                        Object clicked = Mouse.currentClicked;
                        String line = "UI MUTATION [" + diff + "] after " + pAction + " in " + where
                                + (clicked == null ? "" : " clicked=" + clicked.getClass().getName());
                        pSeen.merge(diff.toString(), 1, Integer::sum);
                        MpLog.err(line);
                        note(line);
                    }
                    if (pSteps % 25 == 0)
                        note("purity: " + pSteps + " steps, " + pHits + " mutations " + pSeen);
                    holdTicks = false;
                    pFrames = 0;
                    pPhase = 0;
                }
                default -> pPhase = 0;
            }
        } catch (RuntimeException e) {
            MpLog.err("purity step failed", e);
            holdTicks = false;
            pPhase = 0;
            pFrames = 0;
        }
    }

    private static String purityAction() {
        int w = CORE.getGraphics().nativeWidth, h = CORE.getGraphics().nativeHeight;
        int roll = rnd.nextInt(100);
        if (roll < 12 && view.main.VIEW.s().isActive()) {
            int tx = rnd.nextInt(settlement.main.SETT.TWIDTH), ty = rnd.nextInt(settlement.main.SETT.THEIGHT);
            view.main.VIEW.s().getWindow().centererTile.set(tx, ty);
            return "camera to tile " + tx + "," + ty;
        }
        if (roll < 18 && view.main.VIEW.s().isActive()) {
            // near the middle of the map, where the city is: what a player looks at
            int tx = settlement.main.SETT.TWIDTH / 2 + rnd.nextInt(120) - 60, ty = settlement.main.SETT.THEIGHT / 2 + rnd.nextInt(120) - 60;
            view.main.VIEW.s().getWindow().centererTile.set(tx, ty);
            return "camera to city tile " + tx + "," + ty;
        }
        int x = rnd.nextInt(w), y = rnd.nextInt(h);
        move(x, y);
        if (roll < 55) {
            click(MButt.LEFT, false);
            return "L click " + x + "," + y;
        }
        if (roll < 65) {
            click(MButt.RIGHT, false);
            return "R click " + x + "," + y;
        }
        return "hover " + x + "," + y;
    }

    private static void closeEscMenu() {
        try {
            Method hide = ReflectUtil.method(view.interrupter.Interrupter.class, "hide");
            hide.invoke(view.main.VIEW.inters().menu);
            note("closed the Esc menu");
        } catch (ReflectiveOperationException | RuntimeException e) {
            MpLog.err("ui robot: cannot close the Esc menu", e);
        }
    }

    /** Hook: leaving the game is refused while the monkey runs. */
    public static boolean refuseExit() {
        if (MONKEY == null)
            return false;
        note("refused exit to menu");
        return true;
    }

}

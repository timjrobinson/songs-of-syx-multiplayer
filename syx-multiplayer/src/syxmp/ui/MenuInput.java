package syxmp.ui;

import snake2d.MButt;
import snake2d.Mouse;
import snake2d.util.datatypes.COORDINATE;
import snake2d.util.sprite.text.StringInputSprite;
import util.gui.misc.GInput;

/**
 * A text field for the main-menu screens. Vanilla GInput positions the caret on a second click with
 * VIEW.mouse(), and VIEW does not exist before a game is loaded: clicking into a focused field in
 * the multiplayer menu crashed the game (NullPointerException in VIEW.mouse). This one remembers the
 * pointer from hover() instead and never enters GInput's drag-select (which also reads VIEW.mouse).
 */
public final class MenuInput extends GInput {

    private final StringInputSprite input;
    private int mouseX;

    public MenuInput(StringInputSprite input) {
        super(input);
        this.input = input;
    }

    @Override
    public boolean hover(COORDINATE mCoo) {
        mouseX = mCoo.x();
        return super.hover(mCoo);
    }

    @Override
    public boolean click() {
        if (!hoveredIs() || !activeIs())
            return false;
        Mouse.currentClicked = this;
        if (!input.listening() || MButt.LEFT.isDouble()) {
            input.listen();
            input.selectAll();
        } else {
            input.click(mouseX - body().x1() - 6);
        }
        return true;
    }
}

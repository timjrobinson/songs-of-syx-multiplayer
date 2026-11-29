package syxmp.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import game.GAME;
import syxmp.util.MpLog;
import syxmp.util.ReflectUtil;

/**
 * Brings lazily computed parts of the saved state into a canonical form before the state is hashed
 * or captured. They are pure functions of other state, but whether they have been computed yet
 * depends on who looked (a UI tooltip does it), and "not computed yet" is saved as a dirty bit:
 * two identical games then hash differently (false state mismatch, TEMP_EVENTS).
 *
 * Runs at synced moments only (a hash command, a join point), on every client.
 */
public final class StateSettle {

    private static boolean broken;

    private StateSettle() {
    }

    public static void run() {
        if (broken)
            return;
        try {
            // game.boosting.tmp.Data: a saved dirty flag + add/mul tables rebuilt by cache().
            Object boost = GAME.BOOST();
            Field datasF = ReflectUtil.field(boost.getClass(), "datas");
            Object[] datas = (Object[]) datasF.get(boost);
            Method hasAny = null;
            for (Object d : datas) {
                if (d == null)
                    continue;
                if (hasAny == null) {
                    hasAny = d.getClass().getDeclaredMethod("hasAny");
                    hasAny.setAccessible(true);
                }
                hasAny.invoke(d);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            MpLog.err("state settle failed; disabled", e);
        }
    }
}

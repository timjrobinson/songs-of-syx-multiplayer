package syxmp.agent;

import java.util.ArrayList;
import java.util.List;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Rewrites the game's tick-keyed lazy caches:
 *
 * <pre>
 *   if (key == GAME.updateI()) return cached;      if (key != GAME.updateI()) { key = ...; refresh }
 *   if (Math.abs(key - GAME.updateI()) > N) refresh        (and the same with the operands swapped)
 * </pre>
 *
 * Vanilla refreshes such a cache on whichever read comes first, a UI panel or the simulation, and
 * many of them are incremental (they scan a few entities per refresh, step an index, cancel jobs).
 * In multiplayer a player looking at a panel therefore changed simulation state on their PC only
 * (recipe rates, guard power, production estimates... found by the click-monkey: state mismatch
 * with no command sent).
 *
 * The comparison's GAME.updateI() operand is replaced by Determinism.tickGuard(key, site): see
 * there for the policy (once the simulation has read a cache, UI reads never refresh it again).
 * Only the operand of a comparison or subtraction against an int field / array element is
 * touched; every other use of updateI (timers, cadence masks, assignments) is left alone.
 */
final class TickGuardVisitor extends MethodVisitor {

    private static final String GAME = "game/GAME";
    private static final String DET = "syxmp/client/Determinism";

    private final Runnable onChange;

    /** The previous instruction left an int loaded from a field or an int array on the stack. */
    private boolean prevIntLoad;
    /** Field of the last GETFIELD/GETSTATIC seen (the key, or the array holding it). */
    private String lastField = "?";

    /** updateI() call held back: 1 = key was loaded before it, 2 = key expected after it. */
    private int pending;
    private String pendingField;
    /** Pattern 2: the instructions loading the key, buffered until the comparison shows up. */
    private final List<Runnable> buffered = new ArrayList<>();
    private boolean bufferedIntLoad;
    /** An ISUB of [key, updateI] held until we know it feeds Math.abs (a staleness test, not a timer). */
    private boolean subHeld;

    /** key == TIME.days().bitsSinceStart(): 1 = TIME.x() held, 2 = .bitsSinceStart() held too. */
    private int tState;
    private Runnable tCall1, tCall2;
    private String tField;

    TickGuardVisitor(MethodVisitor mv, Runnable onChange) {
        super(Opcodes.ASM9, mv);
        this.onChange = onChange;
    }

    static boolean applies(String className) {
        if (!(className.startsWith("settlement/") || className.startsWith("game/") || className.startsWith("world/")
                || className.startsWith("init/")))
            return false;
        // UI-only placer caches (refreshed per frame for the construction panel, RoomToolSync)
        // and the caches CacheReset already rebuilds at every synced moment keep their handling.
        return !className.startsWith("settlement/room/main/placement/")
                && !className.startsWith("settlement/room/main/employment/RoomEmploymentIns")
                && !className.startsWith("settlement/environment/EUpdater")
                && !className.startsWith("world/region/RDMilitaryGar$WDivsCapitol")
                && !className.startsWith("world/region/pop/RDRace$RDRacePopulation")
                && !className.equals("game/GAME") && !className.startsWith("game/GAME$"); // GAME.Cache: UI-only helper
    }

    private void emitGuard(String field) {
        int site = TickGuards.register(field);
        super.visitInsn(Opcodes.DUP);
        super.visitLdcInsn(site);
        super.visitMethodInsn(Opcodes.INVOKESTATIC, DET, "tickGuard", "(II)I", false);
        onChange.run();
    }

    private void emitPlainCall() {
        super.visitMethodInsn(Opcodes.INVOKESTATIC, GAME, "updateI", "()I", false);
    }

    /** Something other than the expected continuation: put back what was held. */
    private void flush() {
        if (tState > 0) {
            int t = tState;
            tState = 0;
            tCall1.run();
            if (t == 2)
                tCall2.run();
        }
        if (pending == 0)
            return;
        int p = pending;
        pending = 0;
        emitPlainCall();
        if (p == 2) {
            List<Runnable> b = new ArrayList<>(buffered);
            buffered.clear();
            for (Runnable r : b)
                r.run();
        }
        if (subHeld) {
            subHeld = false;
            super.visitInsn(Opcodes.ISUB);
        }
    }

    private static boolean isIntCompare(int opcode) {
        return opcode >= Opcodes.IF_ICMPEQ && opcode <= Opcodes.IF_ICMPLE;
    }

    /** The comparison (or ISUB) that consumes [key, updateI] or [updateI, key]. */
    private boolean completeAt() {
        if (pending == 1) {
            pending = 0;
            emitGuard(pendingField); // stack: key -> key, guard(key)
            return true;
        }
        if (pending == 2 && bufferedIntLoad) {
            pending = 0;
            List<Runnable> b = new ArrayList<>(buffered);
            buffered.clear();
            for (Runnable r : b)
                r.run();             // stack: key
            emitGuard(pendingField); // key, guard(key)
            super.visitInsn(Opcodes.SWAP); // guard(key), key  (original operand order)
            return true;
        }
        return false;
    }

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
        // VIEW.RI() is the local frame counter: a cache keyed on it inside the simulation packages
        // (Emissaries.penaltyMul, RDLevelsTmp, Deal) holds whatever the last rendered frame computed.
        // In simulation context it becomes a counter that never repeats, so the simulation always
        // recomputes; the UI keeps the real frame counter.
        if (opcode == Opcodes.INVOKESTATIC && owner.equals("view/main/VIEW") && name.equals("RI") && desc.equals("()I")) {
            flush();
            prevIntLoad = false;
            super.visitMethodInsn(Opcodes.INVOKESTATIC, DET, "renderI", "()I", false);
            onChange.run();
            return;
        }
        if (opcode == Opcodes.INVOKESTATIC && owner.equals(GAME) && name.equals("updateI") && desc.equals("()I")) {
            flush();
            pendingField = lastField;
            pending = prevIntLoad ? 1 : 2;
            bufferedIntLoad = false;
            prevIntLoad = false;
            return;
        }
        // The same lazy pattern keyed on a calendar unit: if (day != TIME.days().bitsSinceStart()) roll over.
        if (pending == 0 && tState == 0 && prevIntLoad && opcode == Opcodes.INVOKESTATIC
                && owner.equals("game/time/TIME") && desc.startsWith("()L")) {
            tState = 1;
            tField = lastField;
            tCall1 = () -> super.visitMethodInsn(opcode, owner, name, desc, itf);
            prevIntLoad = false;
            return;
        }
        if (tState == 1 && name.equals("bitsSinceStart") && desc.equals("()I")) {
            tState = 2;
            tCall2 = () -> super.visitMethodInsn(opcode, owner, name, desc, itf);
            return;
        }
        if (subHeld && opcode == Opcodes.INVOKESTATIC && owner.equals("java/lang/Math") && name.equals("abs")
                && desc.equals("(I)I")) {
            subHeld = false;
            completeAt();
            super.visitInsn(Opcodes.ISUB);
            prevIntLoad = false;
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            return;
        }
        flush();
        prevIntLoad = false;
        super.visitMethodInsn(opcode, owner, name, desc, itf);
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String desc) {
        boolean load = opcode == Opcodes.GETFIELD || opcode == Opcodes.GETSTATIC;
        if (pending == 2 && load && desc.equals("I") && !bufferedIntLoad) {
            pendingField = owner + "." + name;
            buffered.add(() -> super.visitFieldInsn(opcode, owner, name, desc));
            bufferedIntLoad = true;
            return;
        }
        flush();
        if (load)
            lastField = owner + "." + name;
        prevIntLoad = load && desc.equals("I");
        super.visitFieldInsn(opcode, owner, name, desc);
    }

    @Override
    public void visitVarInsn(int opcode, int var) {
        if (pending == 2 && opcode == Opcodes.ALOAD && buffered.isEmpty()) {
            buffered.add(() -> super.visitVarInsn(opcode, var));
            return;
        }
        flush();
        prevIntLoad = false;
        super.visitVarInsn(opcode, var);
    }

    @Override
    public void visitInsn(int opcode) {
        if (opcode == Opcodes.ISUB && !subHeld && (pending == 1 || pending == 2 && bufferedIntLoad)) {
            subHeld = true; // decided at the next instruction (Math.abs or not)
            return;
        }
        flush();
        prevIntLoad = opcode == Opcodes.IALOAD;
        super.visitInsn(opcode);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) {
        if (tState == 2 && (opcode == Opcodes.IF_ICMPEQ || opcode == Opcodes.IF_ICMPNE)) {
            tState = 0;
            int site = TickGuards.register(tField);
            super.visitInsn(Opcodes.DUP);          // key, key
            tCall1.run();
            tCall2.run();                          // key, key, now
            super.visitLdcInsn(site);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, DET, "timeGuard", "(III)I", false); // key, guard
            onChange.run();
        } else if (!(isIntCompare(opcode) && completeAt()))
            flush();
        prevIntLoad = false;
        super.visitJumpInsn(opcode, label);
    }

    @Override
    public void visitIntInsn(int opcode, int operand) {
        flush();
        prevIntLoad = false;
        super.visitIntInsn(opcode, operand);
    }

    @Override
    public void visitTypeInsn(int opcode, String type) {
        flush();
        prevIntLoad = false;
        super.visitTypeInsn(opcode, type);
    }

    @Override
    public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
        flush();
        prevIntLoad = false;
        super.visitInvokeDynamicInsn(name, desc, bsm, args);
    }

    @Override
    public void visitLabel(Label label) {
        flush();
        prevIntLoad = false;
        super.visitLabel(label);
    }

    @Override
    public void visitLdcInsn(Object value) {
        flush();
        prevIntLoad = false;
        super.visitLdcInsn(value);
    }

    @Override
    public void visitIincInsn(int var, int increment) {
        flush();
        prevIntLoad = false;
        super.visitIincInsn(var, increment);
    }

    @Override
    public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
        flush();
        prevIntLoad = false;
        super.visitTableSwitchInsn(min, max, dflt, labels);
    }

    @Override
    public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
        flush();
        prevIntLoad = false;
        super.visitLookupSwitchInsn(dflt, keys, labels);
    }

    @Override
    public void visitMultiANewArrayInsn(String desc, int dims) {
        flush();
        prevIntLoad = false;
        super.visitMultiANewArrayInsn(desc, dims);
    }

    @Override
    public void visitLineNumber(int line, Label start) {
        // (a line entry does not touch the stack: keep a held call held)
        if (pending == 2 && !buffered.isEmpty() || pending == 1) {
            super.visitLineNumber(line, start);
            return;
        }
        flush();
        super.visitLineNumber(line, start);
    }

    @Override
    public void visitMaxs(int maxStack, int maxLocals) {
        flush();
        super.visitMaxs(maxStack, maxLocals);
    }

    @Override
    public void visitEnd() {
        flush();
        super.visitEnd();
    }
}

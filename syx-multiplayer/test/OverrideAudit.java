import java.io.InputStream;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Audit tool: the entry hooks behind AutoSyncTable are per declaring class, so a subclass that
 * overrides a synced method runs its own body unhooked. For every table entry this lists the
 * overrides in subclasses that are not themselves in the table, and whether the override calls
 * super (then the base hook fires, but anything the override does before or after the super call
 * still runs on the clicking PC only) or never does (the whole call is local).
 * usage: OverrideAudit <SongsOfSyx.jar>      exit code 1 when an unlisted override exists
 */
public final class OverrideAudit {

    /** Reviewed and harmless: UI widgets, debug panels, the placer's display toggles. */
    static final Set<String> REVIEWED = Set.of(
            "settlement/room/tests/UITradeDebug$1", "util/gui/common/SuperSc$II", "settlement/path/PATHING$5$1",
            "settlement/room/main/placement/RoomPlacer$1", "settlement/room/main/placement/RoomPlacer$2");

    public static void main(String[] a) throws Exception {
        Map<String, String> superOf = new HashMap<>();
        Map<String, List<String>> subs = new HashMap<>();
        Map<String, Set<String>> declared = new HashMap<>();      // class -> name+desc
        Map<String, Boolean> callsSuper = new HashMap<>();         // class.name desc -> invokespecial same
        try (JarFile jar = new JarFile(a[0])) {
            for (Enumeration<JarEntry> e = jar.entries(); e.hasMoreElements();) {
                JarEntry je = e.nextElement();
                if (!je.getName().endsWith(".class") || !je.getName().matches("(settlement|world|game|init|util)/.*"))
                    continue;
                try (InputStream in = jar.getInputStream(je)) {
                    new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                        String cn;

                        @Override
                        public void visit(int v, int acc, String name, String sig, String sup, String[] itf) {
                            cn = name;
                            superOf.put(name, sup);
                            if (sup != null)
                                subs.computeIfAbsent(sup, k -> new ArrayList<>()).add(name);
                        }

                        @Override
                        public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                            if ((acc & (Opcodes.ACC_STATIC | Opcodes.ACC_BRIDGE | Opcodes.ACC_SYNTHETIC)) != 0)
                                return null;
                            String nd = name + " " + desc;
                            declared.computeIfAbsent(cn, k -> new HashSet<>()).add(nd);
                            String key = cn + "." + nd;
                            callsSuper.put(key, false);
                            return new MethodVisitor(Opcodes.ASM9) {
                                @Override
                                public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                                    if (op == Opcodes.INVOKESPECIAL && n.equals(name) && d.equals(desc) && !owner.equals(cn))
                                        callsSuper.put(key, true);
                                }
                            };
                        }
                    }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                }
            }
        }
        Set<String> listed = new HashSet<>();
        List<String> bases = new ArrayList<>(Arrays.asList(syxmp.agent.AutoSyncTable.METHODS));
        // The agent's own entry hooks (PatchTable) are per declaring class too.
        for (syxmp.agent.PatchTable.EntryHook h : syxmp.agent.PatchTable.build().hooks)
            bases.add(h.owner() + " " + h.name() + " " + h.desc());
        for (String m : bases) {
            String[] p = m.split(" ");
            listed.add(p[0] + "." + p[1] + " " + p[2]);
        }
        int n = 0;
        for (String m : bases) {
            String[] p = m.split(" ");
            String nd = p[1] + " " + p[2];
            Deque<String> q = new ArrayDeque<>(subs.getOrDefault(p[0], List.of()));
            Set<String> seen = new HashSet<>();
            while (!q.isEmpty()) {
                String c = q.poll();
                if (!seen.add(c))
                    continue;
                q.addAll(subs.getOrDefault(c, List.of()));
                if (!declared.getOrDefault(c, Set.of()).contains(nd) || listed.contains(c + "." + nd) || REVIEWED.contains(c))
                    continue;
                n++;
                System.out.println((callsSuper.getOrDefault(c + "." + nd, false) ? "calls super  " : "NO SUPER     ")
                        + c + "." + nd + "   (synced: " + p[0] + ")");
            }
        }
        System.out.println(n + " unlisted overrides of synced methods (" + bases.size() + " synced/hooked methods checked)");
        System.exit(n == 0 ? 0 : 1);
    }
}

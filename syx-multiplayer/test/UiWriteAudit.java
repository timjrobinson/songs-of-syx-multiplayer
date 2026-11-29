import java.io.InputStream;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Audit tool: lists simulation methods that write state and are called straight from UI code
 * without being a synced command (AutoSyncTable) - each one is a candidate "one player's click
 * changes the game on their PC only" desync (TOURISM.permit was found this way, after the fact).
 * A callee counts as a writer when it, or any override of it, stores to a field or an array.
 * usage: UiWriteAudit <SongsOfSyx.jar> [all]     (default: only void / setter-like callees)
 */
public final class UiWriteAudit {

    static boolean ui(String c) {
        if (c.startsWith("view/") || c.startsWith("menu/") || c.startsWith("util/gui/"))
            return true;
        String simple = c.substring(c.lastIndexOf('/') + 1);
        return (c.startsWith("settlement/") || c.startsWith("world/") || c.startsWith("game/"))
                && (simple.startsWith("Gui") || simple.startsWith("UI") || simple.contains("Hoverer"));
    }

    static boolean sim(String c) {
        return (c.startsWith("settlement/") || c.startsWith("world/") || c.startsWith("game/")) && !ui(c)
                && !c.startsWith("game/audio") && !c.startsWith("game/debug");
    }

    static boolean util(String c) {
        return c.startsWith("snake2d/util/sets/") || c.startsWith("util/data/") || c.startsWith("snake2d/util/datatypes/")
                || c.startsWith("util/statistics/") || c.startsWith("snake2d/util/bit/");
    }

    /** Does owner.name desc, in the class, a superclass or any subtype, appear in the set? */
    static boolean resolves(String k, Set<String> set, Map<String, String> superOf, Map<String, List<String>> subs) {
        String owner = k.substring(0, k.indexOf('.')), nd = k.substring(k.indexOf('.') + 1);
        for (String c = owner; c != null; c = superOf.get(c))
            if (set.contains(c + "." + nd))
                return true;
        Deque<String> q = new ArrayDeque<>(subs.getOrDefault(owner, List.of()));
        Set<String> seen = new HashSet<>();
        while (!q.isEmpty()) {
            String c = q.poll();
            if (!seen.add(c))
                continue;
            if (set.contains(c + "." + nd))
                return true;
            q.addAll(subs.getOrDefault(c, List.of()));
        }
        return false;
    }

    public static void main(String[] a) throws Exception {
        boolean all = a.length > 1;
        Map<String, String> superOf = new HashMap<>();
        Map<String, List<String>> subs = new HashMap<>();
        Set<String> writers = new HashSet<>();          // owner.name desc that store
        Map<String, Set<String>> calls = new TreeMap<>(); // callee -> ui call sites
        Map<String, Set<String>> callsOf = new HashMap<>(); // method -> callees in utility packages
        try (JarFile jar = new JarFile(a[0])) {
            for (Enumeration<JarEntry> e = jar.entries(); e.hasMoreElements();) {
                JarEntry je = e.nextElement();
                if (!je.getName().endsWith(".class") || je.getName().startsWith("META-INF") || !je.getName().matches("(view|menu|util|settlement|world|game|init|snake2d)/.*"))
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
                            if (itf != null)
                                for (String i : itf)
                                    subs.computeIfAbsent(i, k -> new ArrayList<>()).add(name);
                        }

                        @Override
                        public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                            String me = cn + "." + name + " " + desc;
                            boolean fromUi = ui(cn);
                            return new MethodVisitor(Opcodes.ASM9) {
                                @Override
                                public void visitFieldInsn(int op, String owner, String fn, String fd) {
                                    if (op == Opcodes.PUTFIELD || op == Opcodes.PUTSTATIC)
                                        writers.add(me);
                                }

                                @Override
                                public void visitInsn(int op) {
                                    if (op >= Opcodes.IASTORE && op <= Opcodes.SASTORE)
                                        writers.add(me);
                                }

                                @Override
                                public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                                    if (util(owner) && !n.equals("<init>"))
                                        callsOf.computeIfAbsent(me, k -> new HashSet<>()).add(owner + "." + n + " " + d);
                                    if (fromUi && sim(owner) && !n.equals("<init>"))
                                        calls.computeIfAbsent(owner + "." + n + " " + d, k -> new TreeSet<>()).add(cn + "." + name);
                                }
                            };
                        }
                    }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                }
            }
        }
        // A method also writes when it calls a container/value-holder mutator (queue.poll(), list.add(),
        // bitmap.set()...): utility writers to a fixpoint, then one level into everything else.
        Set<String> utilWriters = new HashSet<>();
        for (String w : writers)
            if (util(w.substring(0, w.indexOf('.'))))
                utilWriters.add(w);
        for (boolean ch = true; ch;) {
            ch = false;
            for (Map.Entry<String, Set<String>> e : callsOf.entrySet())
                if (util(e.getKey().substring(0, e.getKey().indexOf('.'))) && !utilWriters.contains(e.getKey()))
                    for (String c : e.getValue())
                        if (resolves(c, utilWriters, superOf, subs)) {
                            utilWriters.add(e.getKey());
                            ch = true;
                            break;
                        }
        }
        for (Map.Entry<String, Set<String>> e : callsOf.entrySet())
            for (String c : e.getValue())
                if (resolves(c, utilWriters, superOf, subs)) {
                    writers.add(e.getKey());
                    break;
                }
        Set<String> synced = new HashSet<>();
        for (String m : syxmp.agent.AutoSyncTable.METHODS) {
            String[] p = m.split(" ");
            synced.add(p[1] + " " + p[2]);
        }
        int n = 0;
        for (Map.Entry<String, Set<String>> e : calls.entrySet()) {
            String k = e.getKey();
            String owner = k.substring(0, k.indexOf('.')), nd = k.substring(k.indexOf('.') + 1);
            String name = nd.substring(0, nd.indexOf(' ')), desc = nd.substring(nd.indexOf(' ') + 1);
            if (synced.contains(nd))
                continue; // (by name+desc: the table lists the declaring class, calls name any subtype)
            if (!all && !(desc.endsWith(")V") && !desc.startsWith("()")
                    || name.matches("(set|toggle|inc|add|remove|clear|permit|activate|cancel|delete|dismiss|fire|kill|enable|disable).*")))
                continue;
            if (name.matches("(render|hover|update|bind|unbind|debug|appendix|info|problem).*")
                    || desc.contains("SPRITE_RENDERER") || desc.contains("GBox") || desc.contains("GUI_BOX") || desc.contains("Renderer"))
                continue;
            // does the declared method or any override store?
            boolean w = false;
            Deque<String> q = new ArrayDeque<>(List.of(owner));
            Set<String> seen = new HashSet<>();
            for (String c = superOf.get(owner); c != null && !w; c = superOf.get(c))
                w = writers.contains(c + "." + nd);
            while (!q.isEmpty() && !w) {
                String c = q.poll();
                if (!seen.add(c))
                    continue;
                w = writers.contains(c + "." + nd);
                q.addAll(subs.getOrDefault(c, List.of()));
            }
            if (!w)
                continue;
            n++;
            Iterator<String> it = e.getValue().iterator();
            System.out.println(k + "   <- " + it.next() + (e.getValue().size() > 1 ? " (+" + (e.getValue().size() - 1) + ")" : ""));
        }
        System.out.println(n + " unsynced writer callees reached from UI code");
    }
}

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Audit tool: lists every game method whose RND draws the agent moves to the per-client "visual"
 * stream (PatchTable.VISUAL_RND_CLASSES), outside the pure UI packages. Each line is a place where
 * the mod ASSUMES the randomness is cosmetic; anything that feeds saved or simulated state must be
 * excluded (PatchTable.simMethodInVisualClass) or it desyncs. usage: VisualRndAudit <SongsOfSyx.jar>
 */
public final class VisualRndAudit {
    public static void main(String[] a) throws Exception {
        Class<?> pt = Class.forName("syxmp.agent.PatchTable");
        Field f = pt.getDeclaredField("VISUAL_RND_CLASSES");
        f.setAccessible(true);
        String[] patterns = (String[]) f.get(null);
        Method match = pt.getDeclaredMethod("classMatches", String.class, String.class);
        match.setAccessible(true);
        Method sim = pt.getDeclaredMethod("simMethodInVisualClass", String.class, String.class);
        sim.setAccessible(true);
        String[] ui = {"view/", "menu/", "util/gui/", "launcher/", "util/spritecomposer/", "init/sprite/",
                "util/rendering/", "snake2d/", "game/audio/"};
        Map<String, Integer> out = new TreeMap<>();
        try (JarFile jar = new JarFile(a[0])) {
            for (Enumeration<JarEntry> e = jar.entries(); e.hasMoreElements();) {
                JarEntry je = e.nextElement();
                if (!je.getName().endsWith(".class"))
                    continue;
                String cn = je.getName().substring(0, je.getName().length() - 6);
                boolean isUi = false;
                for (String u : ui)
                    isUi |= cn.startsWith(u);
                if (isUi)
                    continue;
                boolean m = false;
                for (String p : patterns)
                    m |= (Boolean) match.invoke(null, p, cn);
                if (!m)
                    continue;
                try (InputStream in = jar.getInputStream(je)) {
                    new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                        @Override
                        public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                            return new MethodVisitor(Opcodes.ASM9) {
                                @Override
                                public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                                    if (owner.equals("snake2d/util/rnd/RND") && !n.equals("seed") && !n.equals("setSeed")
                                            || owner.equals("snake2d/util/datatypes/DEG") && n.equals("setRandom")) {
                                        String tag;
                                        try {
                                            tag = name.equals("<clinit>") ? "clinit(fixed seed)"
                                                    : (Boolean) sim.invoke(null, cn, name) ? "SHARED" : "visual";
                                        } catch (ReflectiveOperationException x) {
                                            tag = "?";
                                        }
                                        out.merge(tag + "  " + cn + "." + name, 1, Integer::sum);
                                    }
                                }
                            };
                        }
                    }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                }
            }
        }
        out.forEach((k, v) -> System.out.println(v + "\t" + k));
    }
}

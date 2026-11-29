import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Audit tool: runs the agent's TickGuardVisitor over the game jar and lists every tick-keyed cache
 * it rewrites (key field, and the methods guarding it). Review after a game update.
 * usage: TickGuardAudit <SongsOfSyx.jar>
 */
public final class TickGuardAudit {
    public static void main(String[] a) throws Exception {
        Class<?> tv = Class.forName("syxmp.agent.TickGuardVisitor");
        Method applies = tv.getDeclaredMethod("applies", String.class);
        applies.setAccessible(true);
        Constructor<?> ctor = tv.getDeclaredConstructor(MethodVisitor.class, Runnable.class);
        ctor.setAccessible(true);
        Map<String, Integer> sites = new TreeMap<>();
        try (JarFile jar = new JarFile(a[0])) {
            for (Enumeration<JarEntry> e = jar.entries(); e.hasMoreElements();) {
                JarEntry je = e.nextElement();
                if (!je.getName().endsWith(".class"))
                    continue;
                String cn = je.getName().substring(0, je.getName().length() - 6);
                if (!(Boolean) applies.invoke(null, cn))
                    continue;
                try (InputStream in = jar.getInputStream(je)) {
                    ClassReader cr = new ClassReader(in);
                    cr.accept(new ClassVisitor(Opcodes.ASM9, new ClassWriter(0)) {
                        @Override
                        public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                            MethodVisitor mv = super.visitMethod(acc, name, desc, sig, ex);
                            try {
                                return (MethodVisitor) ctor.newInstance(mv,
                                        (Runnable) () -> sites.merge(cn + "." + name, 1, Integer::sum));
                            } catch (ReflectiveOperationException x) {
                                throw new IllegalStateException(x);
                            }
                        }
                    }, 0);
                }
            }
        }
        System.out.println("guarded comparisons by method:");
        sites.forEach((k, v) -> System.out.println("  " + v + "  " + k));
        System.out.println("cache keys:");
        for (String n : syxmp.agent.TickGuards.names())
            System.out.println("  " + n);
    }
}

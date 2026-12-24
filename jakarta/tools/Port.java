import java.io.*;
import java.nio.file.*;
import java.util.jar.*;
import java.util.regex.Pattern;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

/** Adapt the selected dependencies of the embedded engine and its integration tests. */
public class Port extends Remapper {
    private static final Pattern EE = Pattern.compile(
        "javax(?=[./](?:persistence|transaction(?![./]xa)|inject|enterprise|xml[./]bind|activation|jms|mail|annotation(?![./]processing))\\b)");

    private final boolean feel;

    Port(String file) {
        feel = file.startsWith("kie-dmn-") || file.startsWith("antlr4-runtime-");
    }

    @Override
    public String map(String type) {
        if (feel) {
            type = type.replace("org/antlr/v4/", "org/jbpm/feel/antlr/v4/")
                       .replace("org.antlr.v4.", "org.jbpm.feel.antlr.v4.");
        }
        return EE.matcher(type).replaceAll("jakarta");
    }

    @Override
    public Object mapValue(Object value) {
        return value instanceof String s ? map(s) : super.mapValue(value);
    }

    private byte[] adapt(byte[] input) {
        ClassReader reader = new ClassReader(input);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassRemapper(writer, this) {
            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                return new FieldVisitor(Opcodes.ASM9, super.visitField(access, name, descriptor, signature, value)) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        AnnotationVisitor av = super.visitAnnotation(desc, visible);
                        // Hibernate 5 legacy AUTO used identity columns in the H2 reference schema.
                        if (!desc.equals("Ljavax/persistence/GeneratedValue;")
                                || !(reader.getClassName().equals("org/drools/persistence/info/SessionInfo")
                                || reader.getClassName().equals("org/drools/persistence/info/WorkItemInfo"))) {
                            return av;
                        }
                        av.visitEnum("strategy", "Ljakarta/persistence/GenerationType;", "IDENTITY");
                        av.visitEnd();
                        return null;
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < args.length; i += 2) {
            Port port = new Port(Path.of(args[i]).getFileName().toString());
            try (JarFile jar = new JarFile(args[i]);
                 JarOutputStream out = new JarOutputStream(Files.newOutputStream(Path.of(args[i + 1])))) {
                for (var entries = jar.entries(); entries.hasMoreElements();) {
                    JarEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (name.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) throw new IOException("Signed jar: " + args[i]);
                    byte[] data;
                    try (InputStream in = jar.getInputStream(entry)) {
                        data = in.readAllBytes();
                    }
                    if (name.endsWith(".class")) data = port.adapt(data);
                    JarEntry target = new JarEntry(port.map(name));
                    target.setTime(entry.getTime());
                    out.putNextEntry(target);
                    out.write(data);
                    out.closeEntry();
                }
            }
        }
    }
}

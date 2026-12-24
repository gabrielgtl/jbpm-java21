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
        boolean drools = reader.getClassName().startsWith("org/drools/persistence/");
        reader.accept(new ClassRemapper(writer, this) {
            private String sequence;

            @Override
            public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                if (!drools || !desc.equals("Ljavax/persistence/SequenceGenerator;")) return super.visitAnnotation(desc, visible);
                return new AnnotationVisitor(Opcodes.ASM9) {
                    @Override
                    public void visit(String name, Object value) {
                        if (name.equals("sequenceName")) sequence = (String) value;
                    }
                };
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                FieldVisitor field = super.visitField(access, name, descriptor, signature, value);
                if (sequence == null) return field;
                return new FieldVisitor(Opcodes.ASM9, field) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (!desc.equals("Ljavax/persistence/GeneratedValue;")) return super.visitAnnotation(desc, visible);
                        // Hibernate 5 resolved AUTO to an identity column or to the named sequence according to the
                        // database. Hibernate 6 always takes the sequence, so ask for the native strategy.
                        AnnotationVisitor generated = super.visitAnnotation(desc, visible);
                        generated.visit("generator", sequence);
                        generated.visitEnd();
                        AnnotationVisitor generic = super.visitAnnotation("Lorg/hibernate/annotations/GenericGenerator;", true);
                        generic.visit("name", sequence);
                        generic.visit("strategy", "native");
                        AnnotationVisitor parameters = generic.visitArray("parameters");
                        for (String[] p : new String[][] {{"sequence_name", sequence}, {"increment_size", "1"}}) {
                            AnnotationVisitor parameter = parameters.visitAnnotation(null, "Lorg/hibernate/annotations/Parameter;");
                            parameter.visit("name", p[0]);
                            parameter.visit("value", p[1]);
                            parameter.visitEnd();
                        }
                        parameters.visitEnd();
                        generic.visitEnd();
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

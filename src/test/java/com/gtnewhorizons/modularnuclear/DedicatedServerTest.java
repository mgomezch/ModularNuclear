package com.gtnewhorizons.modularnuclear;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.AttributedElement;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.gtnewhorizons.modularnuclear.common.util.LoopStateNbt;

import cpw.mods.fml.relauncher.SideOnly;

/*-
Note [Linking on a dedicated server] (generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
A dedicated server has no client code: Forge's SideTransformer refuses to load a class marked @SideOnly(CLIENT) and
strips the members so marked from the others.  The integrated server of a singleplayer game shares the client's
classes, so a game played alone never shows a mistake here.  Common code may still name client classes, in methods
only a client calls, because the JVM looks up what a method refers to when it runs it.  Three things break that:

  - The verifier, which checks a whole class before its first use.  Where a method uses a value of one class as
    another class, such as

        EntityPlayer player = Minecraft.getMinecraft().thePlayer;

    it loads the value's class (EntityClientPlayerMP) to see whether it extends the other.  On a server that fails,
    and so does everything the class does, even if that method never runs.  NuclearReactorGridWidget did this in
    onMousePressed, and "Inspect core" disconnected the player.  ModularUI builds its panels on the server too, so
    widgets have to link there.  Take the player from PanelSyncManager.getPlayer instead.
  - Static initializers and constructors, which run on whichever side uses the class.
  - Methods that sound like the client's but which the server calls.  FML asks every block for getRenderType in
    postInit, so BlockManifold holds its render ID itself and RenderBlockManifold.init sets it.

DedicatedServerTest covers all three through ServerLoader, a class loader that hides client code the same way.  It
can't tell whether any other method that names client code runs on a server: only a real one shows that, such as
mc-fleet's nix-bot-server template with a nix-bot-client connected to it.
*/
class DedicatedServerTest {

    private static final String CLIENT_ONLY = SideOnly.class.descriptorString();
    /** Methods of common classes that a server runs, whatever they are named. */
    private static final Set<String> RUN_ON_SERVER = Set.of("<clinit>", "<init>", "getRenderType");

    private static ServerLoader server;
    private static List<String> commonClasses;

    @BeforeAll
    static void findCommonClasses() throws Exception {
        server = new ServerLoader();
        Path root = Path.of(
            LoopStateNbt.class.getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());
        try (Stream<Path> files = Files.walk(root.resolve("com/gtnewhorizons/modularnuclear"))) {
            commonClasses = files.map(
                f -> root.relativize(f)
                    .toString())
                .filter(f -> f.endsWith(".class"))
                .map(
                    f -> f.substring(0, f.length() - 6)
                        .replace('/', '.'))
                // Loaded by NEI and by the client proxy only
                .filter(n -> !n.contains(".modularnuclear.client.") && !n.contains(".common.nei."))
                .filter(n -> !server.isClientOnly(n))
                .sorted()
                .toList();
        }
        assertTrue(commonClasses.size() > 100, "Only found " + commonClasses);
    }

    @Test
    void loaderHidesClientCode() {
        assertThrows(ClassNotFoundException.class, () -> server.loadClass("net.minecraft.client.Minecraft"));
        assertThrows(
            NoSuchMethodException.class,
            () -> server.loadClass("net.minecraft.item.Item")
                .getDeclaredMethod("getSpriteNumber"));
    }

    @Test
    void commonClassesLink() {
        List<String> failures = new ArrayList<>();
        for (String name : commonClasses) {
            try {
                // Reflecting on a class links it, and so verifies it, without initializing it
                server.loadClass(name)
                    .getDeclaredConstructors();
            } catch (ClassNotFoundException | LinkageError e) {
                failures.add(name + ": " + e);
            }
        }
        assertEquals("", String.join("\n", failures));
    }

    @Test
    void codeTheServerRunsNamesNoClientCode() {
        Set<String> failures = new TreeSet<>();
        for (String name : commonClasses) {
            for (MethodModel method : server.model(name)
                .orElseThrow()
                .methods()) {
                if (!RUN_ON_SERVER.contains(
                    method.methodName()
                        .stringValue())
                    || isClientOnly(method)) continue;
                method.code()
                    .ifPresent(code -> code.forEach(element -> {
                        String owner = switch (element) {
                            case FieldInstruction f -> f.owner()
                                .asInternalName();
                            case InvokeInstruction i -> i.owner()
                                .asInternalName();
                            case NewObjectInstruction n -> n.className()
                                .asInternalName();
                            default -> null;
                        };
                        if (owner != null && server.isClientOnly(owner.replace('/', '.'))) {
                            failures.add(name + "." + method.methodName() + " uses " + owner);
                        }
                    }));
            }
        }
        assertEquals("", String.join("\n", failures));
    }

    private static boolean isClientOnly(AttributedElement element) {
        return element.findAttribute(Attributes.runtimeVisibleAnnotations())
            .stream()
            .flatMap(
                a -> a.annotations()
                    .stream())
            .anyMatch(DedicatedServerTest::isClientOnly);
    }

    private static boolean isClientOnly(Annotation annotation) {
        return annotation.className()
            .equalsString(CLIENT_ONLY)
            && annotation.elements()
                .stream()
                .anyMatch(
                    e -> e.value() instanceof AnnotationValue.OfEnum side && side.constantName()
                        .equalsString("CLIENT"));
    }

    /** Loads its own copy of every class but Java's, with client code hidden as SideTransformer hides it. */
    private static final class ServerLoader extends ClassLoader {

        private final ClassLoader files = DedicatedServerTest.class.getClassLoader();

        ServerLoader() {
            // The platform loader: jvmdowngrader's getPlatformClassLoader returns the system loader itself
            super(
                ClassLoader.getSystemClassLoader()
                    .getParent());
        }

        Optional<ClassModel> model(String name) {
            try (InputStream in = files.getResourceAsStream(name.replace('.', '/') + ".class")) {
                return in == null ? Optional.empty()
                    : Optional.of(
                        ClassFile.of()
                            .parse(in.readAllBytes()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        boolean isClientOnly(String name) {
            return !name.startsWith("java.") && model(name).filter(DedicatedServerTest::isClientOnly)
                .isPresent();
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            ClassModel model = model(name).orElseThrow(() -> new ClassNotFoundException(name));
            if (DedicatedServerTest.isClientOnly(model)) {
                throw new ClassNotFoundException(name + " is client only");
            }
            byte[] bytes = ClassFile.of()
                .transformClass(model, (builder, element) -> {
                    boolean hidden = switch (element) {
                        case MethodModel m -> DedicatedServerTest.isClientOnly(m);
                        case FieldModel f -> DedicatedServerTest.isClientOnly(f);
                        default -> false;
                    };
                    if (!hidden) builder.with(element);
                });
            return defineClass(name, bytes, 0, bytes.length);
        }
    }
}

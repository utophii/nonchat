package com.nonxedy.nonchat.build;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Test;

import com.nonxedy.nonchat.api.IPlatformAdapter;
import com.nonxedy.nonchat.platform.ServerPlatform;
import com.nonxedy.nonchat.platform.paper.PaperPlatform;
import com.nonxedy.nonchat.platform.spigot.SpigotPlatform;

class PluginArtifactsIT {
    private static final String SERVICES = "META-INF/services/";
    private static final Path RESOURCES = Path.of("../plugin/src/main/resources");

    @Test
    void eachJarRegistersOnlyItsOwnPlatform() throws IOException {
        try (var paper = paperJar(); var spigot = spigotJar()) {
            assertProvider(paper, PaperPlatform.class);
            assertProvider(spigot, SpigotPlatform.class);
        }
    }

    @Test
    void distributionsSharePluginResourcesAndVersionAdapters() throws IOException {
        try (var paper = paperJar(); var spigot = spigotJar(); var paths = Files.walk(RESOURCES)) {
            assertSameResource(paper, spigot, SERVICES + IPlatformAdapter.class.getName());
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                String name = RESOURCES.relativize(path).toString().replace(File.separatorChar, '/');
                assertSameResource(paper, spigot, name);
            }
        }
    }

    @Test
    void spigotRelocatesAdventureAndExcludesPaperAndGson() throws IOException {
        try (var spigot = spigotJar()) {
            assertNotNull(spigot.getJarEntry("com/nonxedy/nonchat/libs/kyori/adventure/text/Component.class"),
                    "Spigot must bundle relocated Adventure");
            var entries = spigot.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (!name.endsWith(".class")) {
                    continue;
                }
                assertFalse(name.startsWith("net/kyori/") || name.startsWith("com/google/gson/")
                        || name.startsWith("com/nonxedy/nonchat/platform/paper/"),
                        () -> "Unexpected class in Spigot jar: " + name);

                // A one-to-one byte mapping preserves the ASCII package names in the constant pool.
                String bytecode = new String(read(spigot, name), ISO_8859_1);
                assertFalse(bytecode.contains("net/kyori/"), () -> "Unrelocated Adventure reference in " + name);
                // FastStats guards its optional Paper integrations at runtime.
                if (!name.startsWith("com/nonxedy/nonchat/libs/faststats/")) {
                    assertFalse(bytecode.contains("io/papermc/") || bytecode.contains("com/destroystokyo/"),
                            () -> "Paper reference in " + name);
                }
            }
        }
    }

    private static JarFile paperJar() throws IOException {
        return openJar(Path.of("../plugin/target"), "nonchat-*.jar");
    }

    private static JarFile spigotJar() throws IOException {
        return openJar(Path.of("../plugin-spigot/target"), "nonchat-spigot-*.jar");
    }

    private static JarFile openJar(Path directory, String pattern) throws IOException {
        try (var matches = Files.newDirectoryStream(directory, pattern)) {
            var jars = new ArrayList<Path>();
            matches.forEach(jars::add);
            assertEquals(1, jars.size(), () -> "Expected one " + pattern + " in " + directory + ", found " + jars);
            return new JarFile(jars.getFirst().toFile());
        }
    }

    private static void assertProvider(JarFile jar, Class<? extends ServerPlatform> expected) throws IOException {
        String provider = new String(read(jar, SERVICES + ServerPlatform.class.getName()), UTF_8).strip();
        assertEquals(expected.getName(), provider, jar.getName());
        assertNotNull(jar.getJarEntry(provider.replace('.', '/') + ".class"),
                () -> "Missing provider " + provider + " in " + jar.getName());
    }

    private static void assertSameResource(JarFile paper, JarFile spigot, String name) throws IOException {
        assertArrayEquals(read(paper, name), read(spigot, name), name);
    }

    private static byte[] read(JarFile jar, String name) throws IOException {
        var entry = jar.getJarEntry(name);
        assertNotNull(entry, () -> "Missing " + name + " in " + jar.getName());
        try (var input = jar.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }
}

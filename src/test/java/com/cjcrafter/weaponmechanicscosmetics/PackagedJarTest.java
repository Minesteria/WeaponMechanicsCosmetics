/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the JAR that server owners install.
 */
class PackagedJarTest {

    private static final String PACKAGE = "com/cjcrafter/weaponmechanicscosmetics/";

    private static JarFile open() throws IOException {
        return new JarFile(System.getProperty("cosmetics.shadowJar"));
    }

    private static String read(JarFile jar, String path) throws IOException {
        assertNotNull(jar.getEntry(path), path);
        try (InputStream in = jar.getInputStream(jar.getEntry(path))) {
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test
    void containsResources() throws IOException {
        try (JarFile jar = open()) {
            for (String lang : List.of("en_US", "fr_FR", "ru_RU", "ua_UA"))
                assertTrue(read(jar, "WeaponMechanicsCosmetics/lang/Lang_" + lang + ".properties").contains("skin-success"), lang);
            assertTrue(read(jar, "WeaponMechanicsCosmetics/config.yml").contains("Survival_Pumpkin"));

            String descriptor = read(jar, "paper-plugin.yml");
            assertTrue(descriptor.contains("26.3"), descriptor);
            for (String plugin : List.of("packetevents", "MechanicsCore", "WeaponMechanics", "VivecraftSpigot"))
                assertTrue(descriptor.contains(plugin + ":"), descriptor);
        }
    }

    @Test
    void containsOnlyOwnClasses() throws IOException {
        try (JarFile jar = open()) {
            assertNotNull(jar.getEntry(PACKAGE + "lib/math/mxparser/Expression.class"));
            List<String> foreign = jar.stream().map(Object::toString)
                .filter(name -> name.endsWith(".class") && !name.startsWith(PACKAGE)).toList();
            assertEquals(List.of(), foreign);
        }
    }

    @Test
    void referencesAreRelocated() throws IOException {
        try (JarFile jar = open()) {
            for (var entry : jar.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                String bytes = read(jar, entry.getName());
                for (String library : List.of("org/mariuszgromada/math", "com/cjcrafter/foliascheduler", "dev/jorel/commandapi",
                    "com/cryptomorin/xseries", "org/bstats", "Lkotlin/", "kotlin/jvm"))
                    assertFalse(bytes.contains(library), entry.getName() + " uses " + library);
            }
        }
    }
}

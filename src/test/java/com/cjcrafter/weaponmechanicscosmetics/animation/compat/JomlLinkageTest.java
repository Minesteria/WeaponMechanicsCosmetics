/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat;

import com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.invoke.MethodType;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JOML is provided by the server. Its methods sometimes change their parameters between versions, which
 * compiles, but is a {@link NoSuchMethodError} on the server.
 */
class JomlLinkageTest {

    /**
     * From META-INF/libraries.list of paper-26.3-278.jar. Update this and build.gradle.kts for a new server version.
     */
    private static final String SERVER_JOML = "feca4db853371704338621c120acc5cc32300d8af635fa42414b6213301e216b";

    private static Path location(Class<?> type) throws URISyntaxException {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    @Test
    void usesTheJomlOfTheServer() throws Exception {
        byte[] jar = Files.readAllBytes(location(Vector3f.class));
        assertEquals(SERVER_JOML, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar)), location(Vector3f.class).toString());
    }

    @Test
    void everyJomlMemberExists() throws Exception {
        Set<String> used = new TreeSet<>();
        Set<String> missing = new TreeSet<>();
        try (Stream<Path> files = Files.walk(location(WeaponMechanicsCosmetics.class))) {
            for (Path file : files.filter(file -> file.toString().endsWith(".class")).toList())
                check(file, used, missing);
        }
        assertTrue(used.size() > 30, used.toString());
        assertEquals(Set.of(), missing);
    }

    @Test
    void findsMissingMembers() throws Exception {
        // This is what broke on the server: the old version of JOML had dot(Quaternionf)
        assertFalse(exists("org.joml.Quaternionf", "dot", "(Lorg/joml/Quaternionf;)F", false));
        assertTrue(exists("org.joml.Quaternionf", "dot", "(Lorg/joml/Quaternionfc;)F", false));
        assertTrue(exists("org.joml.Vector3f", "<init>", "(FFF)V", false));
        assertTrue(exists("org.joml.Vector3f", "x", "F", true));
    }

    private static void check(Path file, Set<String> used, Set<String> missing) throws IOException, ClassNotFoundException {
        for (PoolEntry entry : ClassFile.of().parse(file).constantPool()) {
            if (!(entry instanceof MemberRefEntry member))
                continue;
            String owner = member.owner().asInternalName().replace('/', '.');
            if (!owner.startsWith("org.joml."))
                continue;

            String name = member.name().stringValue();
            String descriptor = member.type().stringValue();
            String description = owner + "." + name + descriptor;
            used.add(description);
            if (!exists(owner, name, descriptor, member instanceof FieldRefEntry))
                missing.add(description + " in " + file.getFileName());
        }
    }

    private static boolean exists(String owner, String name, String descriptor, boolean isField) throws ClassNotFoundException {
        Class<?> type = Class.forName(owner);
        if (isField)
            return Arrays.stream(type.getFields()).anyMatch(field -> field.getName().equals(name) && field.getType().descriptorString().equals(descriptor));
        if (name.equals("<init>"))
            return Arrays.stream(type.getConstructors()).anyMatch(method -> MethodType.methodType(void.class, method.getParameterTypes()).toMethodDescriptorString().equals(descriptor));
        return Stream.concat(Arrays.stream(type.getMethods()), Arrays.stream(Object.class.getMethods())).anyMatch(method -> method.getName().equals(name)
            && MethodType.methodType(method.getReturnType(), method.getParameterTypes()).toMethodDescriptorString().equals(descriptor));
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat;

import com.github.retrooper.packetevents.protocol.item.ItemStack;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the factory in a class loader without the ItemsAdder and ModelEngine APIs, like on a server
 * that has neither plugin.
 */
class MissingPluginsTest {

    private static final String PACKAGE = CompatFactory.class.getPackageName();
    private static final List<String> PLUGIN_CLASSES = List.of(
        "dev.lone.itemsadder.api.CustomStack", "com.ticxo.modelengine.api.ModelEngineAPI");

    private static URLClassLoader withoutPlugins() throws Exception {
        List<URL> urls = new ArrayList<>();
        int removed = 0;
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            String name = new File(entry).getName();
            if (name.startsWith("itemsadder-api") || name.startsWith("ModelEngine"))
                removed++;
            else
                urls.add(new File(entry).toURI().toURL());
        }
        assertEquals(2, removed, "Both API JARs should be on the normal test classpath");
        return new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
    }

    @Test
    void apisAreMissing() throws Exception {
        try (URLClassLoader loader = withoutPlugins()) {
            for (String name : PLUGIN_CLASSES) {
                assertDoesNotThrow(() -> Class.forName(name, false, MissingPluginsTest.class.getClassLoader()));
                assertThrows(ClassNotFoundException.class, () -> Class.forName(name, false, loader));
            }

            // Makes sure that the other tests would notice when the wrong class is used
            for (String name : List.of(".itemsadder.ItemsAdderBridge", ".modelengine.ModelEngineProvider"))
                assertThrows(NoClassDefFoundError.class, () -> Class.forName(PACKAGE + name, true, loader).getDeclaredMethods());
        }
    }

    @Test
    void factoryWorksWithoutPlugins() throws Exception {
        try (URLClassLoader loader = withoutPlugins()) {
            Class<?> scenario = Class.forName(Scenario.class.getName(), true, loader);
            assertSame(loader, scenario.getClassLoader());
            try {
                scenario.getMethod("run").invoke(null);
            } catch (InvocationTargetException ex) {
                fail(ex.getCause());
            }
        }
    }

    /**
     * MechanicsCore loads each class of our JAR like this, to look for mechanics.
     */
    @Test
    void everyClassCanBeSearched() throws Exception {
        Path root = Path.of(CompatFactory.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (URLClassLoader loader = withoutPlugins(); Stream<Path> files = Files.walk(root.resolve(PACKAGE.replace('.', '/')))) {
            List<String> names = files.map(root::relativize).map(Path::toString).filter(name -> name.endsWith(".class"))
                .map(name -> name.substring(0, name.length() - 6).replace(File.separatorChar, '.')).toList();
            assertTrue(names.size() > 8, names.toString());
            for (String name : names)
                assertDoesNotThrow(() -> Class.forName(name, false, loader), name);
        }
    }

    /**
     * Loaded by the class loader without the plugins.
     */
    public static final class Scenario {

        public static void run() {
            List<String> asked = new ArrayList<>();
            PluginManager manager = proxy(PluginManager.class, (method, args) -> {
                if (!method.equals("isPluginEnabled"))
                    throw new AssertionError(method + Arrays.toString(args));
                asked.add((String) args[0]);
                return false;
            });
            Server server = proxy(Server.class, (method, args) -> manager);
            Plugin plugin = proxy(Plugin.class, (method, args) -> {
                if (!method.equals("getServer"))
                    throw new AssertionError("Should do nothing without the plugins, but used " + method);
                return server;
            });

            assertNull(CompatFactory.create(plugin));
            assertEquals(List.of("ItemsAdder", "ModelEngine"), asked);

            // A null item proves that it is not touched
            CompatFactory.applyTemplate(new CompatConfig("guns:g19", null), (ItemStack) null);
        }

        private interface Handler {
            Object call(String method, Object[] args);
        }

        private static <T> T proxy(Class<T> type, Handler handler) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (self, method, args) -> handler.call(method.getName(), args)));
        }
    }
}

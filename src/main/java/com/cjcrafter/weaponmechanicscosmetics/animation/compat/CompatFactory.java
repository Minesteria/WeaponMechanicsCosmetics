/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat;

import com.cjcrafter.foliascheduler.ServerImplementation;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.itemsadder.ItemsAdderBridge;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.itemsadder.TemplateCache;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine.ModelEngineBackend;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine.ModelEngineProvider;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.ObserverBackend;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemModel;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import me.deecaad.core.MechanicsPlugin;
import me.deecaad.weaponmechanics.WeaponMechanics;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.logging.Level;

/**
 * The only entry point to the optional ItemsAdder and ModelEngine support.
 *
 * <p>
 * ItemsAdderBridge and ModelEngineProvider have types of those plugins, so they are only touched after
 * checking that the plugin is enabled.
 */
public final class CompatFactory {

    private static volatile @Nullable TemplateCache templates;

    private CompatFactory() {
    }

    /**
     * Call on the main thread on enable and after each reload, after shutting down the previous backend.
     *
     * @return the backend, or null when neither plugin is present.
     */
    public static @Nullable ObserverBackend create(@NotNull Plugin plugin) {
        templates = null;
        TemplateCache cache = isEnabled(plugin, "ItemsAdder") ? connectItemsAdder(plugin) : null;
        ModelEngineBackend models = isEnabled(plugin, "ModelEngine") ? connectModelEngine(plugin) : null;
        templates = cache;

        return cache == null && models == null ? null : new Backend(cache, models);
    }

    /**
     * Gives the visual copy the item model of the ItemsAdder template, when there is one. No other
     * component is changed. Thread safe.
     */
    public static void applyTemplate(@NotNull CompatConfig config, @NotNull ItemStack visualCopy) {
        TemplateCache cache = templates;
        if (cache == null || config.itemsAdderTemplate() == null)
            return;

        String itemModel = cache.get(config.itemsAdderTemplate());
        if (itemModel != null)
            visualCopy.setComponent(ComponentTypes.ITEM_MODEL, new ItemModel(new ResourceLocation(itemModel)));
    }

    private static boolean isEnabled(Plugin plugin, String name) {
        return plugin.getServer().getPluginManager().isPluginEnabled(name);
    }

    private static @Nullable TemplateCache connectItemsAdder(Plugin plugin) {
        try {
            return ItemsAdderBridge.connect(plugin, scheduler(plugin), findTemplates());
        } catch (RuntimeException | LinkageError ex) {
            reportFailure(plugin, "ItemsAdder", ex);
            return null;
        }
    }

    private static @Nullable ModelEngineBackend connectModelEngine(Plugin plugin) {
        try {
            return new ModelEngineBackend(new ModelEngineProvider(plugin), scheduler(plugin), plugin.getLogger());
        } catch (RuntimeException | LinkageError ex) {
            reportFailure(plugin, "ModelEngine", ex);
            return null;
        }
    }

    private static List<String> findTemplates() {
        return WeaponMechanics.getInstance().getWeaponConfigurations().values().stream()
            .filter(WeaponAnimation.class::isInstance)
            .map(WeaponAnimation.class::cast)
            .filter(WeaponAnimation::isEnabled)
            .map(animation -> animation.getCompat().itemsAdderTemplate())
            .filter(Objects::nonNull)
            .toList();
    }

    private static void reportFailure(Plugin plugin, String name, Throwable ex) {
        plugin.getLogger().log(Level.WARNING, "Could not connect to " + name + ". Is it an unsupported version? Weapons use their normal models.", ex);
    }

    private static ServerImplementation scheduler(Plugin plugin) {
        return ((MechanicsPlugin) plugin).getFoliaScheduler();
    }

    private record Backend(@Nullable TemplateCache cache, @Nullable ModelEngineBackend models) implements ObserverBackend {

        @Override
        public @Nullable View open(@NotNull Context context) {
            return models == null ? null : models.open(context);
        }

        @Override
        public void shutdown() {
            if (cache != null) {
                cache.close();
                if (templates == cache)
                    templates = null;
            }
            if (models != null)
                models.shutdown();
        }
    }
}

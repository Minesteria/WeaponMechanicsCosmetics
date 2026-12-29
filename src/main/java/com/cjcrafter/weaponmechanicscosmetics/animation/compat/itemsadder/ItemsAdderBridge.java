/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.itemsadder;

import com.cjcrafter.foliascheduler.ServerImplementation;
import dev.lone.itemsadder.api.CustomStack;
import dev.lone.itemsadder.api.Events.ItemsAdderLoadDataEvent;
import dev.lone.itemsadder.api.ItemsAdder;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/**
 * Has ItemsAdder types, so do not load this class before checking that ItemsAdder is enabled.
 */
public final class ItemsAdderBridge implements Listener {

    private final TemplateCache cache;

    private ItemsAdderBridge(TemplateCache cache) {
        this.cache = cache;
    }

    public static @NotNull TemplateCache connect(@NotNull Plugin plugin, @NotNull ServerImplementation scheduler, @NotNull Collection<String> ids) {
        TemplateCache cache = new TemplateCache(ItemsAdderBridge::findItemModel, scheduler.global()::execute, plugin.getLogger()::warning);
        ids.forEach(cache::get); // so they are known before the first weapon is shown
        plugin.getServer().getPluginManager().registerEvents(new ItemsAdderBridge(cache), plugin);

        // The event does not happen again when only our plugin is reloaded
        if (ItemsAdder.areItemsLoaded())
            cache.refreshNow();
        return cache;
    }

    @EventHandler
    public void onLoad(ItemsAdderLoadDataEvent event) {
        cache.refresh();
    }

    /**
     * Only reads the model from a copy of the ItemsAdder item. Everything else about that item is ignored.
     */
    private static String findItemModel(String id) {
        CustomStack template = CustomStack.getInstance(id);
        if (template == null)
            throw new IllegalArgumentException("ItemsAdder has no item with this id");

        return requireOwnModel(template.getItemStack().clone().getData(DataComponentTypes.ITEM_MODEL));
    }

    /**
     * Vanilla item models choose their texture with the first float of the custom model data, which
     * belongs to the skin of the weapon.
     */
    static @NotNull String requireOwnModel(@Nullable Key itemModel) {
        if (itemModel == null || itemModel.namespace().equals(Key.MINECRAFT_NAMESPACE))
            throw new IllegalArgumentException("the item needs its own item_model, but it has '" + itemModel + "'");
        return itemModel.asString();
    }
}

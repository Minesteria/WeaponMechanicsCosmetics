/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.User;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/**
 * Everything that {@link AnimationManager} needs from the server and from WeaponMechanics.
 */
interface AnimationAccess {

    interface Task {
        void cancel();
    }

    int currentTick();

    long nanoTime();

    @NotNull Collection<? extends Player> onlinePlayers();

    boolean isOwnedByCurrentRegion(@NotNull Entity entity);

    /**
     * Runs during the next tick of the entity, unless it is removed before.
     */
    void run(@NotNull Entity entity, @NotNull Runnable task);

    @NotNull Task runTimer(@NotNull Entity entity, long period, @NotNull Runnable task);

    @Nullable WeaponAnimation findAnimation(@Nullable String title);

    @Nullable String getTitle(@NotNull org.bukkit.inventory.ItemStack stack);

    @NotNull Collection<String> getAttachments(@NotNull org.bukkit.inventory.ItemStack stack);

    /**
     * Whether the weapon has 0 ammo. False when it has no magazine.
     */
    boolean isEmpty(@NotNull org.bukkit.inventory.ItemStack stack);

    /**
     * Whether the slide or bolt was opened by the firearm action.
     */
    boolean isFirearmOpen(@NotNull String title, @NotNull org.bukkit.inventory.ItemStack stack);

    /**
     * See {@link WeaponIdentity}.
     */
    @Nullable Object getIdentity(@NotNull LivingEntity entity, @NotNull org.bukkit.inventory.ItemStack stack);

    boolean isZooming(@NotNull LivingEntity entity, boolean isMainHand);

    /**
     * Returns the magnification, which is 1 when not aiming.
     */
    double getZoom(@NotNull LivingEntity entity, boolean isMainHand);

    /**
     * Whether the player aims by holding the weapon in front of their head, which has no events.
     */
    boolean isVR(@NotNull Player player);

    @NotNull ItemStack convert(@NotNull org.bukkit.inventory.ItemStack stack);

    /**
     * Returns null for NPCs, and for clients that cannot see frames.
     */
    @Nullable User getFrameUser(@NotNull Player player);
}

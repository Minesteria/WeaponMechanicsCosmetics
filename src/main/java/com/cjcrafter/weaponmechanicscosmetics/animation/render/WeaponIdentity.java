/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Tells apart items that look the same.
 *
 * <p>
 * WeaponMechanics modifies the ammo and other tags of a weapon in place, so the server's item object stays
 * the same as long as it is the same weapon in the same slot. Moving, swapping or replacing an item puts
 * another object in the slot. This way, no id has to be saved on the real item. When a plugin replaces the
 * weapon by a copy of itself, then the only consequence is that its animation restarts.
 *
 * <p>
 * The equipment of other entities is copied whenever it is read, so there is no object to compare. Their
 * weapon stays the same as long as the same hand has the same weapon title.
 */
final class WeaponIdentity {

    private static final @Nullable MethodHandle HANDLE = findHandle();

    private WeaponIdentity() {
    }

    private static @Nullable MethodHandle findHandle() {
        try {
            Class<?> clazz = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            return MethodHandles.publicLookup().unreflectGetter(clazz.getField("handle")).asType(MethodType.methodType(Object.class, ItemStack.class));
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    static boolean isSupported() {
        return HANDLE != null;
    }

    private record Title(String title) {
    }

    /**
     * Identifies the weapon in the hand of an entity. Use this for items from the equipment and for items from
     * events, and compare the results with {@link #isSame}.
     *
     * @param title The weapon title of the stack, or null when it is not a weapon.
     */
    static @Nullable Object of(@NotNull LivingEntity entity, @NotNull ItemStack stack, @Nullable String title) {
        if (entity instanceof Player)
            return of(stack);
        return title == null ? null : new Title(title);
    }

    static boolean isSame(@Nullable Object identity, @Nullable Object other) {
        return identity != null && (identity == other || (identity instanceof Title title && title.equals(other)));
    }

    /**
     * Returns an object that has to be compared using ==, or null when the stack is only a copy.
     *
     * @param stack An item from the equipment of an entity, or from an event.
     */
    static @Nullable Object of(@NotNull ItemStack stack) {
        try {
            return HANDLE == null ? null : (Object) HANDLE.invokeExact(stack);
        } catch (ClassCastException ex) {
            return null; // not a CraftItemStack
        } catch (Throwable ex) {
            throw new IllegalStateException("Could not read the handle of an item", ex);
        }
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponParts;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ShotSnapshot;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A discharge, and where the shooter was looking at that moment.
 *
 * @param eye       The eye location of the shooter, including the direction.
 * @param leftArm   Whether the weapon was held with the left arm.
 * @param armRaised Whether others see the arm in the pose of a drawn bow.
 * @param aim       How far the weapon was aimed, 0..1.
 * @param zoom      The magnification of the scope, or 1 when not aiming.
 * @param nanoTime  When this happened, since shots don't wait for the next tick.
 */
public record Shot(@NotNull ShotSnapshot snapshot, @NotNull LivingEntity shooter, @NotNull String weaponTitle,
                   @Nullable ItemStack weaponStack, @NotNull WeaponAnimation animation, @NotNull WeaponParts parts,
                   @NotNull Location eye, float bodyYaw, boolean leftArm, boolean armRaised, double aim, double zoom, long nanoTime) {

    /**
     * How long after the shot the casing leaves the weapon, when the motion of the weapon doesn't tell.
     */
    public static final double CASING_DELAY_MILLIS = 40.0;

    public double ageMillis(long now) {
        return (now - nanoTime) / 1.0e6;
    }
}

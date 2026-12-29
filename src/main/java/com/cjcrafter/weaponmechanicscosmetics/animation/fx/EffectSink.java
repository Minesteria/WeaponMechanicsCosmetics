/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import org.bukkit.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;

/**
 * Plays the effects of weapons. Receives each shot once for its muzzle, and at most once for its casing.
 */
public interface EffectSink {

    void shot(@NotNull Shot shot);

    /**
     * @param ageMillis How long ago the casing should have left the weapon.
     */
    void casing(@NotNull Shot shot, double ageMillis);

    /**
     * Returns the effects of the muzzle with the current settings.
     */
    default @NotNull MuzzleOptions getOptions(@NotNull MuzzleEffect effect) {
        return effect.options();
    }

    /**
     * Shows a light or laser for a moment.
     */
    void device(@NotNull DeviceType type, @NotNull LivingEntity shooter, @NotNull WeaponAnimation animation, boolean leftArm, boolean armRaised);

    void foley(@NotNull LivingEntity shooter, @NotNull FoleySound sound);
}

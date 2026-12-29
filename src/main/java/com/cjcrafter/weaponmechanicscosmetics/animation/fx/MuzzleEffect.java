/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import me.deecaad.core.mechanics.MechanicManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Everything that comes out of a muzzle, except for the projectile.
 *
 * @param report     The mechanics for the sound of the shot, or null.
 * @param flashItems The item models of a separate flash, which is only used when the weapon model has no flash.
 */
public record MuzzleEffect(@NotNull MuzzleType type, @NotNull MuzzleOptions options, @Nullable MechanicManager report,
                           @NotNull List<String> flashItems) {

    public static final int MAX_PARTICLES = 16;

    private static final int MAX_HIDER_SMOKE = 2;
    private static final double MAX_HIDER_SCALE = 1.0;

    /**
     * Limits the configured options to what the type of muzzle allows. A suppressor has at most a faint
     * wisp of smoke, and a flash hider has no sparks. How small and dim its flash is depends on the model.
     */
    public static @NotNull MuzzleOptions limit(@NotNull MuzzleType type, @NotNull MuzzleOptions options) {
        return switch (type) {
            case SUPPRESSOR -> new MuzzleOptions(false, 0.0, Math.min(options.smoke(), 1), 0);
            case FLASH_HIDER -> new MuzzleOptions(options.flash(), Math.min(options.flashScale(), MAX_HIDER_SCALE), Math.min(options.smoke(), MAX_HIDER_SMOKE), 0);
            case STOCK -> new MuzzleOptions(options.flash(), options.flashScale(), Math.min(options.smoke(), MAX_PARTICLES), Math.min(options.sparks(), MAX_PARTICLES));
        };
    }

    /**
     * Returns the value of the flash channel for the next shot, or 0 for no flash. The variants are used in
     * turn, but a flash hider only uses the last one. Its model makes that one small and dim.
     */
    public static int flashVariant(@NotNull MuzzleType type, @NotNull MuzzleOptions options, long shot) {
        if (!options.flash() || type == MuzzleType.SUPPRESSOR)
            return 0;
        return type == MuzzleType.FLASH_HIDER ? 3 : 1 + (int) Math.floorMod(shot, 3L);
    }
}

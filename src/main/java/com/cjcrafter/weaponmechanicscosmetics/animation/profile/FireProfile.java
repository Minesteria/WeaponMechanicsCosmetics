/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;

/**
 * The per-weapon animation options.
 *
 * @param enabled      Whether the weapon is animated.
 * @param aimInTicks   Duration from hip to aimed, or 0 to use the length of the ads_in clip.
 * @param aimOutTicks  Duration from aimed to hip, or 0 to use the length of the ads_out clip.
 * @param fireTicks    Duration of the fire clips, or 0 to use the length of each clip.
 * @param maxKick      The largest kick that repeated shots can reach, 0..1.
 * @param kickPerShot  The kick added by each shot, 0..1.
 * @param openOnEmpty  Whether the last round holds the action open.
 * @param roles        The moving parts of the weapon. Missing parts have no channel and no cues.
 * @param muzzles      The effects for each muzzle key. Unlisted muzzles use "stock".
 * @param casing       How ejected casings behave, or null. The item is not a part of this.
 */
public record FireProfile(boolean enabled, int aimInTicks, int aimOutTicks, int fireTicks, double maxKick,
                          double kickPerShot, boolean openOnEmpty, @NotNull Set<Role> roles,
                          @NotNull Map<String, MuzzleOptions> muzzles, @Nullable CasingOptions casing) {

    public static final int DEFAULT_AIM_IN_TICKS = 5;
    public static final int DEFAULT_AIM_OUT_TICKS = 4;

    public FireProfile {
        requireTicks("aimInTicks", aimInTicks);
        requireTicks("aimOutTicks", aimOutTicks);
        requireTicks("fireTicks", fireTicks);
        requireUnit("maxKick", maxKick);
        requireUnit("kickPerShot", kickPerShot);
        roles = Set.copyOf(roles);
        muzzles = Map.copyOf(muzzles);
    }

    /**
     * Returns the options of the muzzle, falling back to "stock", and then to
     * {@link MuzzleOptions#DEFAULT}.
     */
    public @NotNull MuzzleOptions muzzle(@Nullable String key) {
        MuzzleOptions options = key == null ? null : muzzles.get(key);
        return options != null ? options : muzzles.getOrDefault(RuntimeMap.STOCK, MuzzleOptions.DEFAULT);
    }

    /**
     * Returns true when the weapon has a part which uses the slide channel.
     */
    public boolean hasAction() {
        return roles.contains(Role.SLIDE) || roles.contains(Role.BOLT);
    }

    private static void requireTicks(String name, int ticks) {
        if (ticks < 0)
            throw new IllegalArgumentException(name + " must be at least 0, got " + ticks);
    }

    private static void requireUnit(String name, double value) {
        if (!(value >= 0.0 && value <= 1.0))
            throw new IllegalArgumentException(name + " must be 0..1, got " + value);
    }

    /**
     * A moving part of a weapon. SLIDE and BOLT both move the slide channel.
     */
    public enum Role {
        SLIDE,
        BOLT,
        TRIGGER,
        CASING,
        MAGAZINE
    }

    /**
     * The visible effects of a muzzle, with particle counts for smoke and sparks. When flash is false, the flash channel stays at 0.
     */
    public record MuzzleOptions(boolean flash, double flashScale, int smoke, int sparks) {

        public static final MuzzleOptions DEFAULT = new MuzzleOptions(true, 1.0, 0, 0);
    }

    public record CasingOptions(int lifetimeTicks, double viewDistance) {
    }
}

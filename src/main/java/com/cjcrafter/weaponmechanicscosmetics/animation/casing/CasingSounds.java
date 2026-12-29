/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * The sounds of casings that hit something.
 *
 * @param sounds         Surfaces without a sound are silent.
 * @param minSpeed       Slower impacts are silent, in blocks/s.
 * @param cooldownMillis The time between 2 sounds of the same casing.
 * @param distance       How far away players hear it, in blocks.
 * @param pitchNoise     The largest random change of the pitch.
 */
record CasingSounds(@NotNull Map<Surface, Sound> sounds, double minSpeed, double cooldownMillis, double distance, double pitchNoise) {

    static final CasingSounds SILENT = new CasingSounds(Map.of(), 0.0, 0.0, 0.0, 0.0);

    // There is no vanilla sound for this. A high pitched chain is the closest one
    static final Map<Surface, Sound> DEFAULTS = Map.of(
        Surface.METAL, new Sound("minecraft:block.chain.hit", 0.25f, 1.9f),
        Surface.STONE, new Sound("minecraft:block.chain.hit", 0.2f, 1.7f),
        Surface.WOOD, new Sound("minecraft:block.chain.hit", 0.15f, 1.4f));

    record Sound(@NotNull String key, float volume, float pitch) {
    }

    CasingSounds {
        sounds = Map.copyOf(sounds);
    }

    /**
     * @param sinceLast The time since the last sound of the casing in milliseconds.
     */
    boolean isAudible(double speed, double sinceLast) {
        return !sounds.isEmpty() && speed >= minSpeed && sinceLast >= cooldownMillis;
    }

    /**
     * Returns the sound of a surface, or null if it is silent.
     */
    @Nullable Sound get(@NotNull Surface surface) {
        return surface == Surface.SOFT ? null : sounds.get(surface);
    }
}

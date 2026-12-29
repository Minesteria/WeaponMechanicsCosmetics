/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The devices that can be mounted on a rail.
 */
public enum DeviceType {

    LIGHT,
    LASER;

    /**
     * Guesses the type from the name of the attachment, like "G19_Laser". Returns null when it has no beam.
     */
    public static @Nullable DeviceType guess(@NotNull String rail) {
        String name = rail.toLowerCase(Locale.ROOT);
        if (name.contains("laser"))
            return LASER;
        return name.contains("light") || name.contains("lamp") ? LIGHT : null;
    }
}

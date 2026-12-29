/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * What a muzzle attachment does to the effects of a shot.
 */
public enum MuzzleType {

    STOCK,
    FLASH_HIDER,
    SUPPRESSOR;

    /**
     * Guesses the type of a muzzle that is not configured from its name, like "G19_Suppressor".
     */
    public static @NotNull MuzzleType guess(@NotNull String muzzle) {
        String name = muzzle.toLowerCase(Locale.ROOT);
        if (name.contains("suppress") || name.contains("silencer"))
            return SUPPRESSOR;
        return name.contains("hider") ? FLASH_HIDER : STOCK;
    }
}

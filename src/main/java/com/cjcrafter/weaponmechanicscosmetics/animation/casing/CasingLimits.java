/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import me.deecaad.core.file.Configuration;
import org.jetbrains.annotations.NotNull;

/**
 * How many casings can exist at the same time.
 *
 * @param perViewer How many casings each player can see.
 */
public record CasingLimits(int perShooter, int perViewer, int total) {

    public static final CasingLimits DEFAULT = new CasingLimits(24, 64, 256);

    public CasingLimits {
        perShooter = Math.clamp(perShooter, 0, 256);
        perViewer = Math.clamp(perViewer, 0, 512);
        total = Math.clamp(total, 0, 4096);
    }

    /**
     * @param config The config.yml of the plugin.
     */
    public static @NotNull CasingLimits parse(@NotNull Configuration config) {
        return new CasingLimits(config.getInt("Weapon_Animations.Casings.Max_Per_Shooter", DEFAULT.perShooter),
            config.getInt("Weapon_Animations.Casings.Max_Per_Viewer", DEFAULT.perViewer),
            config.getInt("Weapon_Animations.Casings.Max_Total", DEFAULT.total));
    }

    boolean isDisabled() {
        return perShooter == 0 || perViewer == 0 || total == 0;
    }
}

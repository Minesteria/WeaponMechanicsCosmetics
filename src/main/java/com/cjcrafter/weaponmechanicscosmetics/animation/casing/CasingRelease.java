/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An ejection port at the moment when a casing leaves it. The locations have the yaw and pitch of the weapon.
 *
 * @param shotId            Each shot releases at most 1 casing.
 * @param owner             The ejection port as the shooter sees it in first person, or null.
 * @param observer          The ejection port as others see it.
 * @param inheritedVelocity The velocity of the shooter in blocks/s.
 * @param ageMillis         How long ago the casing should have been released.
 */
public record CasingRelease(long shotId, @NotNull String weaponTitle, @NotNull LivingEntity shooter, @Nullable Location owner,
                            @NotNull Location observer, @NotNull Vector inheritedVelocity, double ageMillis) {

    /**
     * Casings that are released later than this don't catch up completely.
     */
    public static final double MAX_AGE_MILLIS = 200.0;
}

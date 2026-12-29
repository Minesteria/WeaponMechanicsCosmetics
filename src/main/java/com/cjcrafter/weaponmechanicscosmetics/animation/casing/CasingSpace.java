/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * What a casing can collide with.
 */
interface CasingSpace {

    /**
     * Adds every box that touches the given area.
     *
     * @return false if a part of the area is not available, like a chunk that is not loaded.
     */
    boolean collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, @NotNull List<Box> boxes);

    boolean isFluid(double x, double y, double z);
}

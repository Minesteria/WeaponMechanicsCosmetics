/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

/**
 * A solid part of a block, in world coordinates.
 */
record Box(int blockX, int blockY, int blockZ, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

    double min(int axis) {
        return axis == 0 ? minX : axis == 1 ? minY : minZ;
    }

    double max(int axis) {
        return axis == 0 ? maxX : axis == 1 ? maxY : maxZ;
    }

    /**
     * Returns how much of the way can be used before a sphere touches this box, 0..1.
     */
    double getFreePart(@NotNull Vector3d from, @NotNull Vector3d to, double radius) {
        double enter = 0.0;
        double exit = 1.0;
        for (int axis = 0; axis < 3; axis++) {
            double start = from.get(axis);
            double move = to.get(axis) - start;
            double min = min(axis) - radius;
            double max = max(axis) + radius;
            if (move == 0.0) {
                if (start <= min || start >= max)
                    return 1.0;
                continue;
            }
            enter = Math.max(enter, ((move > 0.0 ? min : max) - start) / move);
            exit = Math.min(exit, ((move > 0.0 ? max : min) - start) / move);
        }
        return enter < exit ? enter : 1.0;
    }
}

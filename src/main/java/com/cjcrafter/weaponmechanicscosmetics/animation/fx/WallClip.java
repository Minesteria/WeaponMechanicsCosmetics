/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.function.Predicate;

/**
 * Keeps effects on the shooter's side of walls.
 */
public final class WallClip {

    private static final double MARGIN = 0.05;
    private static final double STEP = 8.0;

    private WallClip() {
    }

    /**
     * Returns the target, or a point right in front of the first block between the eye and the target.
     */
    public static @NotNull Location clamp(@NotNull Location eye, @NotNull Location target, @NotNull Predicate<Location> isAccessible) {
        Vector path = target.toVector().subtract(eye.toVector());
        double distance = path.length();
        World world = eye.getWorld();
        if (world == null || distance < 1.0e-6 || !isAccessible.test(target))
            return target;

        // The effect itself has a size, so also look slightly behind the target
        Vector direction = path.multiply(1.0 / distance);
        RayTraceResult hit = world.rayTraceBlocks(eye, direction, distance + MARGIN, FluidCollisionMode.NEVER, true);
        if (hit == null)
            return target;

        double hitDistance = hit.getHitPosition().distance(eye.toVector());
        Location clamped = eye.clone().add(direction.multiply(Math.max(0.0, hitDistance - MARGIN)));
        clamped.setYaw(target.getYaw());
        clamped.setPitch(target.getPitch());
        return clamped;
    }

    /**
     * Returns how far one can look without reaching a chunk that isn't loaded, or that belongs to another thread.
     */
    public static double getAccessibleRange(@NotNull Location eye, @NotNull Vector direction, double range, @NotNull Predicate<Location> isAccessible) {
        double accessible = 0.0;
        while (accessible < range) {
            double next = Math.min(range, accessible + STEP);
            if (!isAccessible.test(eye.clone().add(direction.clone().multiply(next))))
                return accessible;
            accessible = next;
        }
        return range;
    }
}

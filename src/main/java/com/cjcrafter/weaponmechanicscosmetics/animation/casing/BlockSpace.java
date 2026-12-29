/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the blocks of an area, and reads every block at most once. Create a new instance each tick, so blocks
 * that changed are noticed.
 */
abstract class BlockSpace implements CasingSpace {

    // Fences and walls are taller than their block
    private static final double MAX_OVERHANG = 0.5;

    private record Position(int x, int y, int z) {
    }

    private final Map<Position, List<Box>> cache = new HashMap<>();

    /**
     * Returns the boxes in world coordinates, or null if the block is not available.
     */
    abstract @Nullable List<Box> read(int x, int y, int z);

    @Override
    public final boolean collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, @NotNull List<Box> boxes) {
        int endX = floor(maxX);
        int endY = floor(maxY);
        int endZ = floor(maxZ);
        for (int x = floor(minX); x <= endX; x++) {
            for (int z = floor(minZ); z <= endZ; z++) {
                for (int y = floor(minY - MAX_OVERHANG); y <= endY; y++) {
                    Position position = new Position(x, y, z);
                    List<Box> block = cache.get(position);
                    if (block == null) {
                        block = read(x, y, z);
                        if (block == null)
                            return false;
                        cache.put(position, block);
                    }
                    for (Box box : block) {
                        if (box.minX() <= maxX && box.maxX() >= minX && box.minY() <= maxY && box.maxY() >= minY && box.minZ() <= maxZ && box.maxZ() >= minZ)
                            boxes.add(box);
                    }
                }
            }
        }
        return true;
    }

    static int floor(double value) {
        return (int) Math.floor(value);
    }
}

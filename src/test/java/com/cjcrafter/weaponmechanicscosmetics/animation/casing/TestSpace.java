/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Blocks without a server. Blocks can be changed at any time.
 */
final class TestSpace implements CasingSpace {

    private final Map<List<Integer>, List<Box>> blocks = new HashMap<>();
    double fluidHeight = Double.NEGATIVE_INFINITY;
    IntPredicate isLoaded = chunkX -> true;

    TestSpace block(int x, int y, int z) {
        return part(x, y, z, 0, 0, 0, 1, 1, 1);
    }

    TestSpace part(int x, int y, int z, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        blocks.computeIfAbsent(List.of(x, y, z), ignore -> new ArrayList<>())
            .add(new Box(x, y, z, x + minX, y + minY, z + minZ, x + maxX, y + maxY, z + maxZ));
        return this;
    }

    /**
     * Adds a floor with its surface at the given height.
     */
    TestSpace floor(int height) {
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++)
                block(x, height - 1, z);
        }
        return this;
    }

    void remove(int x, int y, int z) {
        blocks.remove(List.of(x, y, z));
    }

    @Override
    public boolean collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<Box> boxes) {
        return new BlockSpace() {
            @Override
            List<Box> read(int x, int y, int z) {
                return isLoaded.test(x >> 4) ? blocks.getOrDefault(List.of(x, y, z), List.of()) : null;
            }

            @Override
            public boolean isFluid(double x, double y, double z) {
                return false;
            }
        }.collect(minX, minY, minZ, maxX, maxY, maxZ, boxes);
    }

    @Override
    public boolean isFluid(double x, double y, double z) {
        return y < fluidHeight;
    }
}

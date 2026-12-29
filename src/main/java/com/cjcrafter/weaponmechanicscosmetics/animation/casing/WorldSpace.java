/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import io.papermc.paper.block.fluid.FluidData;
import org.bukkit.Fluid;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The blocks of a world. Never loads chunks, and never reads chunks of other threads.
 */
final class WorldSpace extends BlockSpace {

    interface ChunkOwner {
        boolean isOwned(int chunkX, int chunkZ);
    }

    private final World world;
    private final ChunkOwner owner;
    private boolean hasChunk;
    private boolean isAvailable;
    private int chunkX;
    private int chunkZ;

    WorldSpace(@NotNull World world, @NotNull ChunkOwner owner) {
        this.world = world;
        this.owner = owner;
    }

    private boolean isAvailable(int x, int z) {
        if (!hasChunk || x >> 4 != chunkX || z >> 4 != chunkZ) {
            hasChunk = true;
            chunkX = x >> 4;
            chunkZ = z >> 4;
            isAvailable = owner.isOwned(chunkX, chunkZ) && world.isChunkLoaded(chunkX, chunkZ);
        }
        return isAvailable;
    }

    @Override
    @Nullable List<Box> read(int x, int y, int z) {
        // Nothing comes back from the void
        if (y < world.getMinHeight() - 1 || !isAvailable(x, z))
            return null;
        if (y < world.getMinHeight() || y >= world.getMaxHeight())
            return List.of();

        Collection<BoundingBox> shape = world.getBlockAt(x, y, z).getCollisionShape().getBoundingBoxes();
        if (shape.isEmpty())
            return List.of();
        List<Box> boxes = new ArrayList<>(shape.size());
        for (BoundingBox box : shape)
            boxes.add(new Box(x, y, z, x + box.getMinX(), y + box.getMinY(), z + box.getMinZ(), x + box.getMaxX(), y + box.getMaxY(), z + box.getMaxZ()));
        return boxes;
    }

    @Override
    public boolean isFluid(double x, double y, double z) {
        int blockX = floor(x);
        int blockY = floor(y);
        int blockZ = floor(z);
        if (blockY < world.getMinHeight() || blockY >= world.getMaxHeight() || !isAvailable(blockX, blockZ))
            return false;

        FluidData fluid = world.getFluidData(blockX, blockY, blockZ);
        return fluid.getFluidType() != Fluid.EMPTY && y - blockY < fluid.computeHeight(new Location(world, blockX, blockY, blockZ));
    }
}

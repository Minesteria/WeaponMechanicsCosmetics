/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

/**
 * What {@link Casings} needs from the server.
 */
interface CasingHost {

    /**
     * Whether casings can be shown on this version of the server.
     */
    boolean isSupported();

    @NotNull CasingDisplay createDisplay(@NotNull Location location, @Nullable ItemStack item, @NotNull Quaterniond rotation, double scale);

    /**
     * Returns the blocks at this moment. Only use it during the current tick.
     */
    @NotNull CasingSpace getSpace(@NotNull World world);

    @NotNull Surface getSurface(@NotNull World world, @NotNull Box box);

    /**
     * Runs the task each tick, on the thread that owns the chunk.
     *
     * @return Cancels the task.
     */
    @NotNull Runnable repeat(@NotNull World world, int chunkX, int chunkZ, @NotNull Runnable task);

    /**
     * Returns the ticks per second that the server aims for, see <code>/tick rate</code>.
     */
    default float getTickRate() {
        return 20f;
    }

    void register(@NotNull Listener listener);

    void warn(@NotNull String message, @NotNull Throwable error);
}

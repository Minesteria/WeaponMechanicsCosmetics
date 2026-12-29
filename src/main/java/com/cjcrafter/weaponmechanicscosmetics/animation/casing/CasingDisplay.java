/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * A casing on the screens of some players. Nothing about it exists on the server.
 */
interface CasingDisplay {

    void show(@NotNull Player viewer);

    void hide(@NotNull Player viewer);

    /**
     * @param ticks How long clients take to get there.
     */
    void move(@NotNull Vector3d position, int ticks);

    void transform(@NotNull Quaterniond rotation, double scale, int ticks);

    void remove();
}

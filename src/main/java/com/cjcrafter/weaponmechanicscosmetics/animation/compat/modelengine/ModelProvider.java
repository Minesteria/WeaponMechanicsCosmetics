/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;

/**
 * What we need from ModelEngine, without any of its types.
 */
interface ModelProvider {

    /**
     * @param onUnavailable Called on any thread, right before the current models stop working.
     */
    void start(@NotNull Runnable onUnavailable);

    /**
     * Returns false while the models are being generated, and after ModelEngine was disabled.
     */
    boolean isReady();

    boolean hasModel(@NotNull String id);

    /**
     * Spawns a model that nobody can see yet, and which the owner never sees.
     */
    @NotNull Model spawn(@NotNull RigOptions options, @NotNull Player owner, @NotNull Placement placement, @NotNull ModelState state);

    /**
     * @param location The center of the held item.
     * @param rotation The rotation of the held item, relative to the world.
     */
    record Placement(@NotNull Location location, @NotNull Quaternionf rotation) {
    }

    /**
     * All methods are thread safe.
     */
    interface Model {

        void setViewer(@NotNull Player viewer, boolean isViewer);

        /**
         * Returns whether ModelEngine has started to show the model to the viewer, which happens some time after adding them.
         */
        boolean isShownTo(@NotNull Player viewer);

        /**
         * Call every tick, also when nothing has changed.
         *
         * @throws IllegalStateException When the previous update has failed.
         */
        void update(@NotNull Placement placement, @NotNull ModelState state);

        /**
         * Returns false when the model was removed by something else, or when ModelEngine stopped updating it.
         */
        boolean isAlive();

        void remove();
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions.Vec;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Converts from Blockbench, where weapons point at -z, to the space of ModelEngine bones. ModelEngine
 * turns models around, so that they look at +z when the yaw is 0. Its unit is 16 Blockbench units.
 */
final class RigSpace {

    private static final float UNITS_PER_BLOCK = 16.0f;

    private RigSpace() {
    }

    static @NotNull Vector3f position(@NotNull Vec units) {
        return new Vector3f(-units.x(), units.y(), -units.z()).div(UNITS_PER_BLOCK);
    }

    /**
     * Returns how the whole weapon has to turn to be rotated like the held item.
     */
    static @NotNull Quaternionf rotation(@NotNull Quaternionf held) {
        return new Quaternionf(held).rotateY((float) Math.PI);
    }

    /**
     * Returns the position of a top bone, so that the origin of the weapon stays at the location of the model.
     *
     * @param pivot    The position of the bone in the blueprint or clip, in the space of ModelEngine.
     * @param rotation The rotation of the whole weapon.
     */
    static @NotNull Vector3f position(@NotNull Vector3f pivot, @NotNull Vec origin, @NotNull Quaternionf rotation) {
        return rotation.transform(new Vector3f(pivot).sub(position(origin)));
    }
}

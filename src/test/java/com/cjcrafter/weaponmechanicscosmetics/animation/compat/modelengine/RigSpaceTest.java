/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions.Vec;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RigSpaceTest {

    private static final Vec ORIGIN = new Vec(0, 18, 0);
    private static final Vec PIVOT = new Vec(0, 20, 12);

    /**
     * Where a point of the blueprint ends up, relative to the location of the model.
     */
    private static Vector3f place(Vec point, Quaternionf held) {
        Vector3f pivot = RigSpace.position(PIVOT);
        Quaternionf rotation = RigSpace.rotation(held);
        Vector3f position = RigSpace.position(pivot, ORIGIN, rotation);
        return rotation.transform(RigSpace.position(point).sub(pivot)).add(position);
    }

    @Test
    void clipsTurnTheWeaponInTheHand() {
        // The same as when the weapon was already tilted around the bone in Blockbench
        Quaternionf held = new Quaternionf().rotateY(0.7f).rotateX(-0.4f);
        Quaternionf tilt = new Quaternionf().rotateX(-0.24f).rotateZ(0.27f);
        Vector3f pivot = RigSpace.position(PIVOT);
        Quaternionf hand = RigSpace.rotation(held);
        Vector3f muzzle = RigSpace.position(new Vec(0, 28.875f, -23.36f)).sub(pivot);

        Vector3f tilted = tilt.transform(new Vector3f(muzzle)).add(pivot).sub(RigSpace.position(ORIGIN));
        Vector3f expected = hand.transform(tilted);
        Vector3f actual = hand.mul(tilt, new Quaternionf()).transform(new Vector3f(muzzle)).add(RigSpace.position(pivot, ORIGIN, hand));
        assertVector(expected.x, expected.y, expected.z, actual);
    }

    private static void assertVector(double x, double y, double z, Vector3f actual) {
        assertEquals(0.0, actual.distance((float) x, (float) y, (float) z), 1.0e-5, actual.toString());
    }

    @Test
    void weaponIsPlacedLikeTheHeldItem() {
        Quaternionf held = new Quaternionf().rotateY(0.7f).rotateX(-0.4f).rotateZ(0.2f);
        assertVector(0, 0, 0, place(ORIGIN, held));

        Vec muzzle = new Vec(0, 28.875f, -23.36f);
        Vector3f expected = held.transform(new Vector3f(0, 10.875f, -23.36f).div(16));
        assertVector(expected.x, expected.y, expected.z, place(muzzle, held));
    }
}

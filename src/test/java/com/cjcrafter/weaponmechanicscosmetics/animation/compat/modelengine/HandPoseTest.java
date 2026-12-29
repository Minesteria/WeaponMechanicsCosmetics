/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions.Vec;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable.Animation;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HandPoseTest {

    private static final Vec NONE = new Vec(0, 0, 0);

    private static HandPose bow(float bodyYaw, float headYaw, float pitch, boolean isCrouching, boolean isLeftArm) {
        return HandPose.of(bodyYaw, headYaw, pitch, isCrouching, isLeftArm, Animation.BOW, NONE);
    }

    private static Vector3f barrel(HandPose pose) {
        return pose.rotation().transform(new Vector3f(0, 0, -1));
    }

    private static Vector3f up(HandPose pose) {
        return pose.rotation().transform(new Vector3f(0, 1, 0));
    }

    private static void assertVector(double x, double y, double z, Vector3f actual, double tolerance) {
        assertEquals(0.0, actual.distance((float) x, (float) y, (float) z), tolerance, () -> x + " " + y + " " + z + " but was " + actual);
    }

    @Test
    void barrelPointsWhereThePlayerLooks() {
        // Yaw 0 looks at +z, and 90 at -x. The arm of a bow is always 0.1 radians off
        assertVector(0, 0, 1, barrel(bow(0, 0, 0, false, false)), 0.11);
        assertVector(-1, 0, 0, barrel(bow(90, 90, 0, false, false)), 0.11);
        assertVector(0, -1, 0, barrel(bow(0, 0, 90, false, false)), 0.11);
        assertVector(0, 1, 0, barrel(bow(0, 0, -90, false, false)), 0.11);
        assertVector(0, 1, 0, up(bow(0, 0, 0, false, false)), 1.0e-5);
    }

    @Test
    void armPointsInwards() {
        // The right hand is at -x, so inwards is +x
        assertEquals(Math.sin(0.1), barrel(bow(0, 0, 0, false, false)).x, 1.0e-5);
        assertEquals(-Math.sin(0.1), barrel(bow(0, 0, 0, false, true)).x, 1.0e-5);
    }

    @Test
    void handIsInFrontOfTheShoulder() {
        Vector3f hand = bow(0, 0, 0, false, false).offset();
        assertEquals(-0.3, hand.x, 0.08);
        assertEquals(1.41, hand.y, 0.02);
        assertEquals(0.6, hand.z, 0.1);

        Vector3f left = bow(0, 0, 0, false, true).offset();
        assertVector(-hand.x, hand.y, hand.z, left, 1.0e-5);
    }

    @Test
    void everythingTurnsWithThePlayer() {
        Vector3f south = bow(0, 0, 30, false, false).offset();
        Vector3f west = bow(90, 90, 30, false, false).offset();
        assertVector(-south.z, south.y, south.x, west, 1.0e-5);
        // Crossing the 180 degrees border doesn't matter
        assertVector(0, 0, 0, bow(179, -179, 0, false, false).offset().sub(bow(-181, 181 - 360, 0, false, false).offset()), 1.0e-5);
    }

    @Test
    void onlyTheShoulderFollowsTheBody() {
        HandPose straight = bow(0, 0, 0, false, false);
        HandPose turned = bow(40, 0, 0, false, false);
        assertVector(0, 0, 0, barrel(straight).sub(barrel(turned)), 1.0e-5);
        assertTrue(straight.offset().distance(turned.offset()) > 0.05);
    }

    @Test
    void crouchingLowersTheArm() {
        HandPose standing = bow(0, 0, 0, false, false);
        HandPose crouching = bow(0, 0, 0, true, false);
        assertTrue(crouching.offset().y < standing.offset().y - 0.3);
        assertEquals(-Math.sin(0.4), barrel(crouching).y, 1.0e-5);
    }

    @Test
    void translationFollowsTheItem() {
        HandPose plain = bow(0, 0, 0, false, false);
        HandPose moved = HandPose.of(0, 0, 0, false, false, Animation.BOW, new Vec(0, 16, 0));
        assertVector(0, HandPose.PLAYER_SCALE, 0, moved.offset().sub(plain.offset(), new Vector3f()), 1.0e-5);
    }

    @Test
    void walkingAnimationsAreUnknown() {
        for (Animation animation : new Animation[]{Animation.NONE, Animation.EAT, Animation.BLOCK, Animation.CROSSBOW, Animation.BRUSH})
            assertNull(HandPose.of(0, 0, 0, false, false, animation, NONE));
        assertNotNull(HandPose.of(0, 0, 0, false, false, Animation.SPYGLASS, NONE));
        assertNotNull(HandPose.of(0, 0, 0, false, false, Animation.TOOT_HORN, NONE));
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where a client draws the held item of another player, calculated in the same steps as the client.
 *
 * <p>
 * This is only possible for poses that don't depend on the walking animation, since every client
 * calculates that on its own. The small idle movement of the arm is ignored.
 *
 * @param offset   The center of the held item, relative to the feet, in blocks.
 * @param rotation The rotation of the item, where the item points at -z and up is +y.
 */
record HandPose(@NotNull Vector3f offset, @NotNull Quaternionf rotation) {

    /**
     * Everything of a player is slightly smaller than the units of its model.
     */
    static final float PLAYER_SCALE = 0.9375f;

    private static final float HALF_PI = (float) (Math.PI / 2.0);

    /**
     * @param headYaw     The absolute yaw of the camera, in degrees.
     * @param pitch       The pitch of the camera, in degrees.
     * @param armPose     How observers see the arm.
     * @param translation The third person translation of the item, in pixels.
     * @return null when the location of the hand is not known for this pose.
     */
    static @Nullable HandPose of(float bodyYaw, float headYaw, float pitch, boolean isCrouching, boolean isLeftArm,
                                 @NotNull ItemConsumable.Animation armPose, @NotNull RigOptions.Vec translation) {
        float side = isLeftArm ? -1.0f : 1.0f;
        float headX = (float) Math.toRadians(pitch);
        float headY = (float) Math.toRadians(wrap(headYaw - bodyYaw));

        float armX;
        float armY;
        switch (armPose) {
            case BOW -> {
                armX = headX - HALF_PI;
                armY = headY - side * 0.1f;
            }
            case SPYGLASS -> {
                armX = Math.clamp(headX - 1.9198622f - (isCrouching ? 0.2617994f : 0.0f), -2.4f, 3.3f);
                armY = headY - side * 0.2617994f;
            }
            case TOOT_HORN -> {
                armX = Math.clamp(headX, -1.2f, 1.2f) - 1.4835298f;
                armY = headY - side * 0.5235988f;
            }
            default -> {
                return null;
            }
        }
        if (isCrouching)
            armX += 0.4f;

        Matrix4f matrix = new Matrix4f()
            .translate(0.0f, isCrouching ? -0.125f : 0.0f, 0.0f)
            .rotateY((float) Math.toRadians(180.0f - bodyYaw))
            .scale(-1.0f, -1.0f, 1.0f)
            .scale(PLAYER_SCALE)
            .translate(0.0f, -1.501f, 0.0f)
            // The model of the player, in pixels and with y pointing down
            .translate(-side * 5.0f / 16.0f, (isCrouching ? 5.2f : 2.0f) / 16.0f, 0.0f)
            .rotateY(armY)
            .rotateX(armX)
            // The item in the hand
            .rotateX(-HALF_PI)
            .rotateY((float) Math.PI)
            .translate(side / 16.0f, 2.0f / 16.0f, -10.0f / 16.0f)
            .translate(side * translation.x() / 16.0f, translation.y() / 16.0f, translation.z() / 16.0f);

        return new HandPose(matrix.getTranslation(new Vector3f()), matrix.getUnnormalizedRotation(new Quaternionf()));
    }

    private static float wrap(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f)
            return wrapped - 360.0f;
        return wrapped < -180.0f ? wrapped + 360.0f : wrapped;
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.HandPoint;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.Point;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.Vec;
import org.bukkit.Location;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Finds where a point of a held weapon is in the world.
 */
public final class HeldPoint {

    private static final double HAND_FOV = 70.0;

    // The right shoulder of a standing player, relative to the eye. Used when the map doesn't have it
    private static final Vec SHOULDER = new Vec(0.293, -0.33, 0.0);

    private HeldPoint() {
    }

    /**
     * Returns the point as seen by the shooter in first person.
     *
     * @param aim      How far the weapon is aimed, 0..1.
     * @param fovScale See {@link #fovScale}.
     */
    public static @NotNull Location owner(@NotNull Location eye, @NotNull Point point, double aim, @Nullable String anchor, boolean leftArm, double fovScale) {
        HandPoint hand = point.hand(leftArm);
        Vec hip = hand.ownerHip();
        Vec ads = anchor == null ? hip : hand.ownerAds().getOrDefault(anchor, hip);
        return offset(eye, eye.getYaw(), eye.getPitch(), new Vec(lerp(hip.x(), ads.x(), aim) * fovScale,
            lerp(hip.y(), ads.y(), aim) * fovScale, lerp(hip.z(), ads.z(), aim)));
    }

    /**
     * The client always draws the hand with a FOV of 70 degrees, but the world (including particles and casings)
     * with the FOV from the settings, divided by the zoom of WeaponMechanics. Returns how much closer to the
     * center something in the world has to be, so that it is drawn at the same place as the hand.
     *
     * @param baseFov The FOV from the settings. The server cannot know this.
     * @param zoom    The magnification of the scope, or 1.
     */
    public static double fovScale(double baseFov, double zoom) {
        return Math.tan(Math.toRadians(baseFov / Math.max(1.0, zoom) / 2.0)) / Math.tan(Math.toRadians(HAND_FOV / 2.0));
    }

    /**
     * Returns the point as seen by others. A lowered arm follows the body instead of the head. Sneaking players are
     * treated like standing ones, although their shoulder is slightly lower.
     *
     * @param isArmRaised Whether the arm is in the pose of a drawn bow, where it turns around the shoulder to
     *                    follow the head.
     */
    public static @NotNull Location observer(@NotNull Location eye, float bodyYaw, @NotNull RuntimeMap map, @NotNull Point point, boolean leftArm, boolean isArmRaised) {
        if (!isArmRaised)
            return offset(eye, bodyYaw, 0f, point.hand(leftArm).observer());

        Vec aimed = point.hand(leftArm).observerAimed();
        Vec shoulder = map.observerAimedPivot(leftArm);
        if (shoulder == null)
            shoulder = leftArm ? new Vec(-SHOULDER.x(), SHOULDER.y(), SHOULDER.z()) : SHOULDER;
        Location pivot = offset(eye, bodyYaw, 0f, shoulder);
        return offset(pivot, eye.getYaw(), eye.getPitch(), new Vec(aimed.x() - shoulder.x(), aimed.y() - shoulder.y(), aimed.z() - shoulder.z()));
    }

    /**
     * Returns the size of the weapon in the hand, compared to its model. Other models at the weapon, like a flash,
     * need the same size.
     *
     * @param position Where a point is seen, for example by the shooter.
     */
    public static double scale(@NotNull RuntimeMap map, @NotNull Function<Point, Vec> position, double defaultScale) {
        double longest = 0.0;
        double scale = defaultScale;
        List<Point> points = List.copyOf(map.points().values());
        for (int i = 0; i < points.size(); i++) {
            for (int j = i + 1; j < points.size(); j++) {
                // The most distant points have the smallest rounding error
                double length = distance(points.get(i).model(), points.get(j).model()) / 16.0;
                if (length > longest) {
                    longest = length;
                    scale = distance(position.apply(points.get(i)), position.apply(points.get(j))) / length;
                }
            }
        }
        return scale > 0.0 ? scale : defaultScale;
    }

    private static double distance(Vec a, Vec b) {
        return Math.sqrt(square(a.x() - b.x()) + square(a.y() - b.y()) + square(a.z() - b.z()));
    }

    private static double square(double value) {
        return value * value;
    }

    /**
     * Returns the point at the tip of the muzzle, or null when the weapon doesn't have it.
     */
    public static @Nullable Point tip(@NotNull RuntimeMap map, @NotNull String muzzle) {
        String name = map.tip(muzzle);
        return name == null ? null : map.point(name);
    }

    private static double lerp(double from, double to, double progress) {
        return from + (to - from) * progress;
    }

    static @NotNull Location offset(Location eye, float yaw, float pitch, Vec offset) {
        Location result = eye.clone();
        result.setYaw(yaw);
        result.setPitch(pitch);

        double radians = Math.toRadians(yaw);
        Vector forward = result.getDirection();
        Vector right = new Vector(-Math.cos(radians), 0.0, -Math.sin(radians));
        Vector up = right.clone().crossProduct(forward);

        return result.add(right.multiply(offset.x())).add(up.multiply(offset.y())).add(forward.multiply(offset.z()));
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A casing in the world, and everybody who sees it. Hold the lock of this object while using it, except for the
 * distances, since players can leave on another thread than the one that moves the casing.
 */
final class Casing {

    private static final double BLEND_MILLIS = 150.0;
    private static final double WALL_MARGIN = 1.0e-3;
    private static final double MIN_MOVE = 1.0 / 4096.0;
    private static final double MIN_TURN = 1.0e-6;
    private static final double MIN_SCALE = 1.0e-4;

    /**
     * Players who see the casing leave the weapon at the same place. That place blends into the one of the body.
     */
    private static final class View {
        final Vector3d offset;
        final double startScale;
        final List<Player> viewers = new ArrayList<>();
        CasingDisplay display;
        Vector3d shownPosition;
        Quaterniond shownRotation;
        double shownScale;

        View(Vector3d offset, double startScale) {
            this.offset = offset;
            this.startScale = startScale;
        }
    }

    final World world;
    final CasingConfig config;
    long lastTick;
    int ticks;
    double lastSound = Double.NEGATIVE_INFINITY;
    boolean isRemoved;

    private final CasingBody body;
    private final View owner;
    private final View observer;
    private volatile Vector3d position; // never modified, so it is safe to read
    private volatile double distance;

    /**
     * @param observerOffset From the place where the body starts to the place where others see it start.
     */
    Casing(@NotNull World world, @NotNull CasingConfig config, @NotNull CasingBody body, @NotNull Vector3d observerOffset) {
        this.world = world;
        this.config = config;
        this.body = body;
        this.owner = new View(new Vector3d(), config.motion().ownerScale());
        this.observer = new View(observerOffset, config.motion().scale());
        this.position = body.position();
    }

    @NotNull CasingBody body() {
        return body;
    }

    void advance(double millis, @NotNull CasingSpace space, @NotNull CasingBody.ContactListener listener) {
        body.advance(millis, space, listener);
        position = body.position();
    }

    private double getStartPart() {
        double t = Math.clamp(body.age() / Math.max(BLEND_MILLIS, config.motion().durationMillis()), 0.0, 1.0);
        return 1.0 - t * t * (3.0 - 2.0 * t);
    }

    private double getScale(View view, double startPart) {
        double scale = config.motion().scale();
        return scale + (view.startScale - scale) * startPart;
    }

    /**
     * The body never enters blocks, but the way from there to the place that others see can.
     */
    private Vector3d getPosition(View view, double startPart, CasingSpace space) {
        Vector3d position = body.position();
        double length = view.offset.length() * startPart;
        if (length < MIN_MOVE)
            return position;

        Vector3d target = new Vector3d(position).fma(startPart, view.offset);
        double radius = config.physics().radius();
        List<Box> boxes = new ArrayList<>();
        if (!space.collect(Math.min(position.x, target.x) - radius, Math.min(position.y, target.y) - radius, Math.min(position.z, target.z) - radius,
            Math.max(position.x, target.x) + radius, Math.max(position.y, target.y) + radius, Math.max(position.z, target.z) + radius, boxes))
            return position;

        double free = 1.0;
        for (Box box : boxes)
            free = Math.min(free, box.getFreePart(position, target, radius));
        return free == 1.0 ? target : position.lerp(target, Math.max(0.0, free - WALL_MARGIN / length));
    }

    void show(@NotNull CasingHost host, @NotNull CasingSpace space, @NotNull Player viewer, boolean isOwner) {
        View view = isOwner ? owner : observer;
        if (view.display == null) {
            double part = getStartPart();
            view.shownPosition = getPosition(view, part, space);
            view.shownRotation = body.rotation();
            view.shownScale = getScale(view, part);
            view.display = host.createDisplay(new Location(world, view.shownPosition.x, view.shownPosition.y, view.shownPosition.z),
                config.item(), view.shownRotation, view.shownScale);
        }
        view.display.show(viewer);
        view.viewers.add(viewer);
    }

    /**
     * Sends what changed since the last time.
     *
     * @param failures Gets the errors, which don't stop the casing.
     */
    void update(int ticks, @NotNull CasingSpace space, @NotNull Consumer<Throwable> failures) {
        for (View view : List.of(owner, observer)) {
            try {
                update(view, ticks, space);
            } catch (Exception | LinkageError ex) {
                failures.accept(ex);
            }
        }
    }

    private void update(View view, int ticks, CasingSpace space) {
        if (view.viewers.isEmpty())
            return;

        double part = getStartPart();
        Vector3d position = getPosition(view, part, space);
        if (position.distance(view.shownPosition) >= MIN_MOVE) {
            view.shownPosition = position;
            view.display.move(position, ticks);
        }

        Quaterniond rotation = body.rotation();
        double scale = getScale(view, part);
        if (1.0 - Math.abs(rotation.dot(view.shownRotation)) > MIN_TURN || Math.abs(scale - view.shownScale) > MIN_SCALE) {
            view.shownRotation = rotation;
            view.shownScale = scale;
            view.display.transform(rotation, scale, ticks);
        }
    }

    /**
     * Stops showing the casing. The viewer is forgotten even if this throws an exception.
     */
    void hide(@NotNull Player viewer) {
        for (View view : List.of(owner, observer)) {
            if (forget(view, viewer))
                view.display.hide(viewer);
        }
    }

    /**
     * Forgets a viewer who can't receive packets anymore.
     */
    void forget(@NotNull Player viewer) {
        forget(owner, viewer);
        forget(observer, viewer);
    }

    private static boolean forget(View view, Player viewer) {
        return view.viewers.removeIf(player -> player.getUniqueId().equals(viewer.getUniqueId()));
    }

    @NotNull List<Player> getViewers() {
        List<Player> viewers = new ArrayList<>(owner.viewers);
        viewers.addAll(observer.viewers);
        return viewers;
    }

    void remove(@NotNull Consumer<Throwable> failures) {
        isRemoved = true;
        for (View view : List.of(owner, observer)) {
            view.viewers.clear();
            try {
                if (view.display != null)
                    view.display.remove();
            } catch (Exception | LinkageError ex) {
                failures.accept(ex);
            }
        }
    }

    @NotNull Vector3d getPosition() {
        return position;
    }

    /**
     * Returns the distance to the closest viewer.
     */
    double getDistance() {
        return distance;
    }

    void setDistance(double distance) {
        this.distance = distance;
    }

    double getDistance(@NotNull Location location) {
        return location.getWorld() == world ? position.distance(location.getX(), location.getY(), location.getZ()) : Double.POSITIVE_INFINITY;
    }
}

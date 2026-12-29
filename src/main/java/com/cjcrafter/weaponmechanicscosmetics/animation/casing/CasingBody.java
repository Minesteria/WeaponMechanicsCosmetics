/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * The physics of 1 casing. It follows the authored arc until that ends or until it touches something, and flies
 * freely from there. The result only depends on the arguments.
 *
 * <p>
 * Collisions use the center of the casing against boxes which are larger by the radius, so contacts always have
 * the normal of a side, and movement of any speed is checked without gaps.
 */
final class CasingBody {

    enum State { ARC, FREE, RESTING, EXPIRED }

    enum Expiry { LIFETIME, RESTED, UNAVAILABLE, STUCK }

    /**
     * @param box   What was hit.
     * @param speed The speed towards the surface in blocks/s.
     */
    record Contact(@NotNull Box box, double speed) {
    }

    interface ContactListener {
        void contact(@NotNull Contact contact);
    }

    static final int MAX_IMPACTS = 8; // for each call of advance

    private static final double SUBSTEP = 10.0;
    private static final int MAX_SUBSTEPS = 32;
    private static final double SEPARATION = 1.0e-3;
    private static final double MAX_SPEED = 100.0;
    private static final double MAX_ANCHOR_DISTANCE = 3.0;
    private static final double MIN_BOUNCE_SPEED = 0.5;
    private static final double FLUID_GRAVITY = 0.4;

    private static final double GROUND_DAMPING = 15.0;
    private static final double GROUND_MEMORY = 60.0;
    private static final double LEVEL_RATE = 14.0;
    private static final double SLEEP_SPEED = 0.05;
    private static final double SLEEP_SPIN = 0.5;
    private static final double SLEEP_TILT = 0.03;
    private static final double SLEEP_DELAY = 50.0;
    private static final double SUPPORT_INTERVAL = 250.0;

    private final CasingMotion motion;
    private final CasingPhysics physics;
    private final Vector3d port;
    private final Quaterniond weapon;
    private final Vector3d inherited;
    private final Vector3d anchor;
    private final double minBounceSpeed;

    private final Vector3d position = new Vector3d();
    private final Vector3d velocity = new Vector3d();
    private final Vector3d spin = new Vector3d();
    private final Quaterniond rotation = new Quaterniond();
    private final List<Box> boxes = new ArrayList<>();

    private State state = State.ARC;
    private Expiry expiry;
    private boolean isStarted;
    private double age;
    private int bounces;
    private int impactsLeft;
    private double groundedAge = Double.NEGATIVE_INFINITY;
    private double calm;
    private double rested;
    private double sinceSupport;
    private int sleeps;

    // The closest hit of the last sweep
    private Box hitBox;
    private double hitTime;
    private int hitAxis;
    private double hitSide;

    /**
     * @param port      The ejection port at the release.
     * @param weapon    Rotates from the axes of the weapon to the world.
     * @param inherited The velocity of the shooter in blocks/s.
     * @param anchor    A point outside of walls. When there is a wall between this and the ejection port, the
     *                  casing starts in front of that wall.
     */
    CasingBody(@NotNull CasingMotion motion, @NotNull CasingPhysics physics, @NotNull Vector3d port, @NotNull Quaterniond weapon,
               @NotNull Vector3d inherited, @Nullable Vector3d anchor) {
        this.motion = motion;
        this.physics = physics;
        this.port = new Vector3d(port);
        this.weapon = new Quaterniond(weapon);
        this.inherited = new Vector3d(inherited);
        this.anchor = anchor == null ? null : new Vector3d(anchor);
        // Gravity adds speed in every step, which must never look like an impact
        this.minBounceSpeed = Math.max(MIN_BOUNCE_SPEED, 3.0 * physics.gravity() * SUBSTEP / 1000.0);
        followArc(0.0);
    }

    State state() {
        return state;
    }

    @Nullable Expiry expiry() {
        return expiry;
    }

    /**
     * The time since the release in milliseconds.
     */
    double age() {
        return age;
    }

    int sleeps() {
        return sleeps;
    }

    @NotNull Vector3d position() {
        return new Vector3d(position);
    }

    @NotNull Vector3d velocity() {
        return new Vector3d(velocity);
    }

    /**
     * An axis with a length in radians/s.
     */
    @NotNull Vector3d angularVelocity() {
        return new Vector3d(spin);
    }

    @NotNull Quaterniond rotation() {
        return new Quaterniond(rotation);
    }

    private void followArc(double millis) {
        arcPosition(millis, position);
        weapon.transform(motion.velocity(millis), velocity).add(inherited);
        weapon.transform(motion.angularVelocity(millis), spin);
        weapon.mul(motion.rotation(millis), rotation);
    }

    private Vector3d arcPosition(double millis, Vector3d destination) {
        return weapon.transform(motion.position(millis), destination).add(port).fma(millis / 1000.0, inherited);
    }

    void advance(double millis, @NotNull CasingSpace space, @NotNull ContactListener listener) {
        impactsLeft = MAX_IMPACTS;
        if (!isStarted) {
            isStarted = true;
            start(space, listener);
        }

        double remaining = millis;
        for (int i = 0; i < MAX_SUBSTEPS && remaining > 1.0e-9 && state != State.EXPIRED; i++) {
            double step = Math.min(remaining, SUBSTEP);
            double used = switch (state) {
                case ARC -> stepArc(step, space, listener);
                case FREE -> stepFree(step, space, listener);
                default -> stepRest(remaining, space);
            };
            remaining -= used;
            age += used;
            if (state != State.EXPIRED && age >= physics.lifetimeMillis())
                expire(Expiry.LIFETIME);
        }
    }

    private void start(CasingSpace space, ContactListener listener) {
        if (anchor == null || anchor.distance(position) > MAX_ANCHOR_DISTANCE)
            return;

        Vector3d target = new Vector3d(position);
        position.set(anchor);
        if (!prepare(target, space))
            return;
        if (sweep(target)) {
            moveToHit(target);
            impact(listener);
            state = State.FREE;
        } else {
            position.set(target);
        }
    }

    private double stepArc(double step, CasingSpace space, ContactListener listener) {
        double end = Math.min(age + step, motion.durationMillis());
        Vector3d target = arcPosition(end, new Vector3d());
        Vector3d start = new Vector3d(position);
        if (!prepare(target, space))
            return step;

        // It was inside of a block, so it isn't on the arc anymore
        if (start.distanceSquared(position) > 0.0) {
            state = State.FREE;
            return 0.0;
        }

        double used = end - age;
        if (sweep(target)) {
            used *= hitTime;
            followArc(age + used);
            position.set(start);
            moveToHit(target);
            impact(listener);
            state = State.FREE;
            return used;
        }

        followArc(end);
        if (end >= motion.durationMillis())
            state = State.FREE;
        return used;
    }

    private double stepFree(double step, CasingSpace space, ContactListener listener) {
        boolean isFluid = space.isFluid(position.x, position.y, position.z);
        boolean isGrounded = age - groundedAge <= GROUND_MEMORY;

        double seconds = step / 1000.0;
        double fluidDrag = isFluid ? physics.waterDrag() : 0.0;
        Vector3d next = new Vector3d(velocity);
        next.y -= physics.gravity() * (isFluid ? FLUID_GRAVITY : 1.0) * seconds;
        next.mul(Math.exp(-(physics.drag() + fluidDrag) * seconds));
        double speed = next.length();
        if (speed > MAX_SPEED)
            next.mul(MAX_SPEED / speed);

        // The average velocity is exact for a parabola
        Vector3d target = new Vector3d(velocity).add(next).mul(0.5 * seconds).add(position);
        if (!prepare(target, space))
            return step;

        double part = 1.0;
        boolean isHit = sweep(target);
        if (isHit) {
            part = hitTime;
            moveToHit(target);
        } else {
            position.set(target);
        }

        velocity.lerp(next, part);
        rotate(seconds * part);
        spin.mul(Math.exp(-(physics.angularDamping() + fluidDrag + (isGrounded ? GROUND_DAMPING : 0.0)) * seconds * part));
        if (isHit)
            impact(listener);
        if (isGrounded)
            settle(step * part);

        // Too many contacts in a corner. Wait there for the rest of this time
        if (isHit && impactsLeft <= 0) {
            velocity.zero();
            return step;
        }
        return step * part;
    }

    private void rotate(double seconds) {
        double speed = spin.length();
        if (speed * seconds > 1.0e-9)
            rotation.premul(new Quaterniond().rotationAxis(speed * seconds, spin.x / speed, spin.y / speed, spin.z / speed)).normalize();
    }

    /**
     * A casing on the ground tips over until it lies on its side, and then stops.
     */
    private void settle(double millis) {
        Vector3d axis = rotation.transform(new Vector3d(0.0, 0.0, 1.0));
        double tilt = Math.abs(axis.y);
        if (tilt > 1.0e-6) {
            Vector3d flat = new Vector3d(axis.x, 0.0, axis.z);
            if (flat.lengthSquared() < 1.0e-6) {
                rotation.transform(flat.set(0.0, 1.0, 0.0));
                flat.y = 0.0;
            }
            flat.normalize();
            Quaterniond level = new Quaterniond().rotationTo(axis, flat);
            rotation.premul(new Quaterniond().slerp(level, 1.0 - Math.exp(-LEVEL_RATE * millis / 1000.0))).normalize();
        }

        boolean isCalm = tilt < SLEEP_TILT && Math.hypot(velocity.x, velocity.z) < SLEEP_SPEED
            && Math.abs(velocity.y) < minBounceSpeed && spin.length() < SLEEP_SPIN;
        calm = isCalm ? calm + millis : 0.0;
        if (calm >= SLEEP_DELAY) {
            state = State.RESTING;
            velocity.zero();
            spin.zero();
            calm = 0.0;
            rested = 0.0;
            sinceSupport = 0.0;
            sleeps++;
        }
    }

    private double stepRest(double remaining, CasingSpace space) {
        double step = Math.clamp(Math.min(physics.restMillis() - rested, physics.lifetimeMillis() - age), 0.0, remaining);
        rested += step;
        sinceSupport += step;
        if (rested >= physics.restMillis()) {
            expire(Expiry.RESTED);
        } else if (sinceSupport >= SUPPORT_INTERVAL) {
            sinceSupport = 0.0;
            // The block below may be gone
            Vector3d below = new Vector3d(position).sub(0.0, 4.0 * SEPARATION, 0.0);
            if (prepare(below, space) && !sweep(below)) {
                state = State.FREE;
                groundedAge = Double.NEGATIVE_INFINITY;
            }
        }
        return step;
    }

    private void expire(Expiry reason) {
        state = State.EXPIRED;
        expiry = reason;
    }

    /**
     * Finds the blocks between the casing and the target, and moves the casing out of blocks that contain it.
     *
     * @return false if the casing expired.
     */
    private boolean prepare(Vector3d target, CasingSpace space) {
        double margin = physics.radius() + 2.0 * SEPARATION;
        for (int i = 0; i < 4; i++) {
            boxes.clear();
            if (!space.collect(Math.min(position.x, target.x) - margin, Math.min(position.y, target.y) - margin, Math.min(position.z, target.z) - margin,
                Math.max(position.x, target.x) + margin, Math.max(position.y, target.y) + margin, Math.max(position.z, target.z) + margin, boxes)) {
                expire(Expiry.UNAVAILABLE);
                return false;
            }
            if (!pushOut())
                return true;
        }
        expire(Expiry.STUCK);
        return false;
    }

    private boolean pushOut() {
        double radius = physics.radius();
        for (Box box : boxes) {
            double left = position.x - (box.minX() - radius);
            double right = box.maxX() + radius - position.x;
            double down = position.y - (box.minY() - radius);
            double up = box.maxY() + radius - position.y;
            double north = position.z - (box.minZ() - radius);
            double south = box.maxZ() + radius - position.z;
            double depth = Math.min(Math.min(Math.min(left, right), Math.min(down, up)), Math.min(north, south));
            if (depth <= 0.0)
                continue;

            // Up is first, so nothing is pushed into the ground without a reason
            if (depth == up)
                position.y += depth + SEPARATION;
            else if (depth == down)
                position.y -= depth + SEPARATION;
            else if (depth == left)
                position.x -= depth + SEPARATION;
            else if (depth == right)
                position.x += depth + SEPARATION;
            else if (depth == north)
                position.z -= depth + SEPARATION;
            else
                position.z += depth + SEPARATION;
            return true;
        }
        return false;
    }

    /**
     * Finds the first box on the way to the target.
     */
    private boolean sweep(Vector3d target) {
        double radius = physics.radius();
        hitBox = null;
        hitTime = Double.POSITIVE_INFINITY;
        for (Box box : boxes) {
            double enter = Double.NEGATIVE_INFINITY;
            double exit = Double.POSITIVE_INFINITY;
            int enterAxis = -1;
            for (int axis = 0; axis < 3; axis++) {
                double start = position.get(axis);
                double move = target.get(axis) - start;
                double min = box.min(axis) - radius;
                double max = box.max(axis) + radius;
                if (move == 0.0) {
                    if (start <= min || start >= max)
                        exit = Double.NEGATIVE_INFINITY;
                    continue;
                }
                double near = ((move > 0.0 ? min : max) - start) / move;
                if (near > enter) {
                    enter = near;
                    enterAxis = axis;
                }
                exit = Math.min(exit, ((move > 0.0 ? max : min) - start) / move);
            }
            if (enterAxis == -1 || enter < 0.0 || enter > 1.0 || enter >= exit || enter >= hitTime)
                continue;

            hitBox = box;
            hitTime = enter;
            hitAxis = enterAxis;
            hitSide = target.get(enterAxis) > position.get(enterAxis) ? -1.0 : 1.0;
        }
        return hitBox != null;
    }

    private void moveToHit(Vector3d target) {
        position.lerp(target, hitTime);
        double distance = physics.radius() + SEPARATION;
        position.setComponent(hitAxis, hitSide > 0.0 ? hitBox.max(hitAxis) + distance : hitBox.min(hitAxis) - distance);
    }

    private void impact(ContactListener listener) {
        impactsLeft--;
        double towards = -hitSide * velocity.get(hitAxis);
        boolean isImpact = towards >= minBounceSpeed;
        boolean isBounce = isImpact && bounces < physics.maxBounces();
        if (hitAxis == 1 && hitSide > 0.0 && !isBounce)
            groundedAge = age;
        if (towards <= 0.0)
            return;

        double bounce = isBounce ? physics.bounce() : 0.0;
        velocity.setComponent(hitAxis, 0.0);
        double sliding = velocity.length();
        double friction = physics.friction() * (1.0 + bounce) * towards;
        velocity.mul(sliding <= friction ? 0.0 : 1.0 - friction / sliding);
        velocity.setComponent(hitAxis, hitSide * bounce * towards);

        if (isImpact) {
            bounces++;
            spin.mul(physics.spinRetention());
            listener.contact(new Contact(hitBox, towards));
        }
    }
}

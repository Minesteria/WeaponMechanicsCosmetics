/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingBody.Contact;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingBody.Expiry;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingBody.State;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CasingBodyTest {

    private static final CasingMotion G19 = CasingMotionTest.createG19();
    private static final CasingPhysics PHYSICS = CasingPhysics.DEFAULT;
    private static final double RADIUS = PHYSICS.radius();

    private final TestSpace space = new TestSpace();
    private final List<Contact> contacts = new ArrayList<>();

    /**
     * The weapon looks at -z, so the casing flies to +x.
     */
    private static CasingBody create(CasingMotion motion, double x, double y, double z) {
        return new CasingBody(motion, PHYSICS, new Vector3d(x, y, z), new Quaterniond(), new Vector3d(), null);
    }

    /**
     * Starts with the given velocity, without a noticeable arc.
     */
    private static CasingBody launch(CasingPhysics physics, Vector3d position, Vector3d velocity) {
        CasingMotion motion = new CasingMotion(new double[]{0, 1}, new double[][]{{0, 0, 0, 0, 0, 0}, {velocity.x / 1000, velocity.y / 1000, velocity.z / 1000, 1, 0, 0}}, 1, 1);
        return new CasingBody(motion, physics, position, new Quaterniond(), new Vector3d(), null);
    }

    private void run(CasingBody body, int ticks) {
        for (int i = 0; i < ticks; i++)
            body.advance(50, space, contacts::add);
    }

    private void runToRest(CasingBody body) {
        for (int i = 0; i < 80 && body.state() != State.RESTING; i++)
            run(body, 1);
        assertEquals(State.RESTING, body.state());
    }

    @Test
    void followsEverySampleOnce() {
        CasingBody body = create(G19, 0, 10, 0);
        for (double[] sample : CasingMotionTest.SAMPLES) {
            Vector3d expected = new Vector3d(sample[0], sample[1], sample[2]).mul(0.0146484375).add(0, 10, 0);
            assertEquals(0.0, body.position().distance(expected), 1e-9);
            body.advance(20, space, contacts::add);
        }
        assertEquals(State.FREE, body.state());
    }

    @Test
    void followsTheWeaponAndTheShooter() {
        Quaterniond weapon = new Quaterniond().rotateY(1.0).rotateX(0.3);
        CasingBody body = new CasingBody(G19, PHYSICS, new Vector3d(1, 10, 2), weapon, new Vector3d(0, 0, 5), null);
        body.advance(100, space, contacts::add);
        assertEquals(0.0, body.position().distance(weapon.transform(G19.position(100)).add(1, 10, 2.5)), 1e-9);
        CasingMotionTest.assertRotation(new Quaterniond(weapon).mul(G19.rotation(100)), body.rotation(), 1e-12);
    }

    @Test
    void continuesWithoutAJump() {
        CasingBody body = create(G19, 0, 10, 0);
        body.advance(160, space, contacts::add);
        assertEquals(State.FREE, body.state());
        assertEquals(0.0, body.position().distance(G19.position(160).add(0, 10, 0)), 1e-9);
        assertEquals(0.0, body.velocity().distance(G19.velocity(160)), 1e-9);
        assertEquals(0.0, body.angularVelocity().distance(G19.angularVelocity(160)), 1e-9);

        // Neither the position nor the speed changes more than gravity can explain
        body = create(G19, 0, 10, 0);
        Vector3d position = body.position();
        Vector3d velocity = body.velocity();
        Quaterniond rotation = body.rotation();
        for (int i = 0; i < 300; i++) {
            body.advance(1, space, contacts::add);
            assertTrue(body.velocity().distance(velocity) < 0.03, "velocity at " + body.age());
            assertEquals(0.0, body.position().distance(new Vector3d(position).fma(0.001, velocity)), 1e-4);
            double turn = 2 * Math.acos(Math.min(1, Math.abs(rotation.dot(body.rotation()))));
            assertTrue(turn > 0.02 && turn < 0.05, "turn at " + body.age() + ": " + turn);
            position = body.position();
            velocity = body.velocity();
            rotation = body.rotation();
        }
    }

    @Test
    void fallsLikeAParabola() {
        CasingPhysics physics = new CasingPhysics(0.02, 10, 0, 0, 0, 0, 0, 0, 0, 5000, 0);
        CasingBody body = launch(physics, new Vector3d(0, 50, 0), new Vector3d(2, 1, 0));
        body.advance(1, space, contacts::add);
        body.advance(1000, space, contacts::add);
        // 1 second does not fit in the substeps of 1 call
        assertTrue(body.age() <= 321);
        while (body.age() < 1001)
            body.advance(Math.min(50, 1001 - body.age()), space, contacts::add);
        assertEquals(50.001 + 1 - 5, body.position().y, 1e-9);
        assertEquals(2.002, body.position().x, 1e-9);
    }

    @Test
    void earlyWallEndsTheArc() {
        space.block(0, 10, -1).block(0, 10, 0);
        CasingBody body = create(G19, -0.1, 10.5, 0);
        body.advance(50, space, contacts::add);
        assertEquals(State.FREE, body.state());
        assertEquals(1, contacts.size());
        assertEquals(2.2, contacts.getFirst().speed(), 0.05);
        assertTrue(body.velocity().x < 0, "it bounces back");
        assertTrue(body.position().x <= -RADIUS);
        run(body, 4);
        assertTrue(body.position().x < -RADIUS, "nothing of the arc is left");
    }

    @Test
    void bouncesLowerEachTimeAndSleeps() {
        space.floor(0);
        CasingBody body = create(G19, 0.5, 1.5, 0.5);
        double lowest = Double.MAX_VALUE;
        int asleep = -1;
        for (int i = 0; i < 80; i++) {
            run(body, 1);
            lowest = Math.min(lowest, body.position().y);
            if (body.state() == State.RESTING && asleep < 0)
                asleep = i;
        }
        assertTrue(contacts.size() >= 2 && contacts.size() <= PHYSICS.maxBounces(), "contacts: " + contacts.size());
        for (int i = 1; i < contacts.size(); i++)
            assertTrue(contacts.get(i).speed() < contacts.get(i - 1).speed());
        assertTrue(lowest >= RADIUS);
        assertTrue(asleep > 0 && asleep < 50, "asleep: " + asleep);
        assertEquals(1, body.sleeps());
    }

    @Test
    void restsOnItsSideWithoutMoving() {
        space.floor(0);
        CasingBody body = create(G19, 0.5, 1.5, 0.5);
        runToRest(body);
        int heard = contacts.size();
        Vector3d position = body.position();
        Quaterniond rotation = body.rotation();
        assertEquals(0.0, rotation.transform(new Vector3d(0, 0, 1)).y, 0.03);
        assertEquals(RADIUS, position.y, 0.003);

        run(body, 30);
        assertEquals(State.RESTING, body.state());
        assertEquals(position, body.position());
        assertEquals(rotation, body.rotation());
        assertEquals(heard, contacts.size());

        run(body, 11);
        assertEquals(Expiry.RESTED, body.expiry());
    }

    @Test
    void neverSleepsWhileItFalls() {
        CasingPhysics physics = new CasingPhysics(0.02, 0, 0, 0, 20, 0.3, 0.4, 0.6, 6, 3000, 1000);
        CasingBody body = launch(physics, new Vector3d(0, 5, 0), new Vector3d());
        run(body, 59);
        assertEquals(State.FREE, body.state());
        run(body, 1);
        assertEquals(Expiry.LIFETIME, body.expiry());
    }

    @Test
    void stairsStopItAndLetItRollOff() {
        // Stairs that go up to +x: a slab at the bottom, and a step
        space.floor(0);
        space.part(1, 0, 0, 0, 0, 0, 1, 0.5, 1).part(1, 0, 0, 0.5, 0.5, 0, 1, 1, 1);
        CasingBody up = launch(PHYSICS, new Vector3d(1.1, 0.7, 0.5), new Vector3d(3, 0, 0));
        runToRest(up);
        assertTrue(contacts.stream().anyMatch(contact -> contact.box().minX() == 1.5));
        assertTrue(up.position().x < 1.5, "stopped by the step");
        assertEquals(State.RESTING, up.state());

        CasingBody onSlab = launch(PHYSICS, new Vector3d(1.25, 0.9, 0.5), new Vector3d());
        run(onSlab, 40);
        assertEquals(0.5 + RADIUS, onSlab.position().y, 0.003);

        CasingBody down = launch(PHYSICS, new Vector3d(1.8, 1.05, 0.5), new Vector3d(-2.5, 0, 0));
        run(down, 60);
        assertTrue(down.position().y < 0.6, "fell down a step: " + down.position());
    }

    @Test
    void tallFencesAreSolid() {
        space.part(1, 0, 0, 0.375, 0, 0, 0.625, 1.5, 1);
        CasingBody body = launch(PHYSICS, new Vector3d(0.5, 1.4, 0.5), new Vector3d(4, 0, 0));
        run(body, 6);
        assertEquals(1, contacts.getFirst().box().blockX());
        assertEquals(0, contacts.getFirst().box().blockY());
        assertTrue(body.position().x < 1.375);
    }

    @Test
    void cornersDontTrapOrRelease() {
        space.floor(0);
        for (int y = 0; y < 3; y++) {
            for (int i = -2; i < 3; i++)
                space.block(1, y, i).block(i, y, 1);
        }
        CasingBody body = launch(PHYSICS, new Vector3d(0.5, 1.5, 0.5), new Vector3d(8, -2, 8));
        for (int i = 0; i < 80 && body.state() != State.RESTING; i++) {
            int before = contacts.size();
            run(body, 1);
            assertTrue(contacts.size() - before <= CasingBody.MAX_IMPACTS);
            Vector3d position = body.position();
            assertTrue(position.x <= 1 - RADIUS && position.z <= 1 - RADIUS && position.y >= RADIUS, "at " + position);
        }
        assertEquals(State.RESTING, body.state());
    }

    @Test
    void impactsOfATickAreLimited() {
        // Between 2 walls with a gap that is barely larger than the casing
        CasingPhysics physics = new CasingPhysics(0.02, 0, 0, 0, 0, 0.95, 0, 1, 32, 5000, 0);
        space.block(0, 0, 0).part(1, 0, 0, 0.05, 0, 0, 1, 1, 1);
        CasingBody body = launch(physics, new Vector3d(1.025, 0.5, 0.5), new Vector3d(50, 0, 0));
        run(body, 1);
        assertEquals(CasingBody.MAX_IMPACTS, contacts.size());
        assertTrue(body.position().x > 1.02 && body.position().x < 1.03);
        assertEquals(50, body.age(), 1e-6);
    }

    @Test
    void waterSlowsItDown() {
        space.floor(0);
        CasingBody dry = launch(PHYSICS, new Vector3d(0.5, 2, 0.5), new Vector3d(3, 0, 0));
        space.fluidHeight = 3;
        CasingBody wet = launch(PHYSICS, new Vector3d(0.5, 2, 0.5), new Vector3d(3, 0, 0));
        run(wet, 8);
        assertTrue(wet.velocity().length() < 1.3, "speed: " + wet.velocity().length());
        assertTrue(wet.position().y > 1.4);
        run(wet, 60);
        assertEquals(RADIUS, wet.position().y, 0.003);
        assertTrue(contacts.stream().allMatch(contact -> contact.speed() < 1.5));

        space.fluidHeight = -10;
        run(dry, 8);
        assertTrue(dry.position().y < 1.0);
    }

    @ParameterizedTest
    @ValueSource(doubles = {5, 40, 100, 5000})
    void neverTunnels(double speed) {
        // Thinner than a trapdoor, and much thinner than the distance of 1 step
        space.part(3, 0, 0, 0, 0, 0, 0.01, 1, 1);
        CasingPhysics physics = new CasingPhysics(0.02, 0, 0, 0, 0, 0.35, 0.4, 0.6, 6, 5000, 0);
        CasingMotion motion = new CasingMotion(new double[]{0, 2}, new double[][]{{0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0}}, 1, 1);
        CasingBody body = new CasingBody(motion, physics, new Vector3d(0, 0.5, 0.5), new Quaterniond(), new Vector3d(speed, 0, 0), null);
        for (int i = 0; i < 20; i++) {
            run(body, 1);
            assertTrue(body.position().x < 3, "at " + body.position().x);
        }
        assertFalse(contacts.isEmpty());
    }

    @Test
    void startsInFrontOfAWall() {
        // The ejection port is inside of the wall next to the shooter
        space.block(1, 10, 0).block(1, 10, -1).block(1, 11, 0).block(1, 11, -1);
        CasingBody body = new CasingBody(G19, PHYSICS, new Vector3d(1.2, 10.6, 0.3), new Quaterniond(), new Vector3d(), new Vector3d(0.7, 10.7, 0.5));
        body.advance(10, space, contacts::add);
        assertTrue(body.position().x <= 1 - RADIUS, "at " + body.position());
        assertEquals(1, contacts.size());
        assertEquals(State.FREE, body.state());
        run(body, 5);
        assertTrue(body.position().x <= 1 - RADIUS);
    }

    @Test
    void startsRightAtAWallWithoutAnAnchor() {
        space.block(1, 10, 0);
        CasingBody body = launch(PHYSICS, new Vector3d(1 - RADIUS / 2, 10.5, 0.5), new Vector3d(2, 0, 0));
        run(body, 1);
        assertTrue(body.position().x <= 1 - RADIUS);
        assertNotEquals(State.EXPIRED, body.state());
    }

    @Test
    void disappearsWhenThereIsNoSpace() {
        for (int x = -2; x <= 2; x++)
            for (int y = 8; y <= 12; y++)
                for (int z = -2; z <= 2; z++)
                    space.block(x, y, z);
        CasingBody body = launch(PHYSICS, new Vector3d(0.5, 10.5, 0.5), new Vector3d(2, 0, 0));
        run(body, 1);
        assertEquals(Expiry.STUCK, body.expiry());
    }

    @Test
    void disappearsAtChunksThatAreNotLoaded() {
        space.isLoaded = chunkX -> chunkX < 1;
        CasingBody body = launch(PHYSICS, new Vector3d(15, 10, 0.5), new Vector3d(4, 0, 0));
        for (int i = 0; i < 10 && body.state() != State.EXPIRED; i++) {
            run(body, 1);
            assertTrue(body.position().x < 16);
        }
        assertEquals(Expiry.UNAVAILABLE, body.expiry());
    }

    @Test
    void fallsAgainWhenTheBlockIsGone() {
        space.floor(0).block(0, 2, 0);
        CasingBody body = launch(PHYSICS, new Vector3d(0.5, 3.5, 0.5), new Vector3d());
        runToRest(body);
        assertEquals(3 + RADIUS, body.position().y, 0.003);
        space.remove(0, 2, 0);
        run(body, 6);
        assertEquals(State.FREE, body.state());
        runToRest(body);
        assertEquals(RADIUS, body.position().y, 0.003);
        assertEquals(2, body.sleeps());
    }

    @Test
    void stopsBouncingAfterTheLimit() {
        CasingPhysics physics = new CasingPhysics(0.02, 16, 0, 0, 0, 0.9, 0, 1, 2, 5000, 1000);
        space.floor(0);
        CasingBody body = launch(physics, new Vector3d(0.5, 2, 0.5), new Vector3d());
        run(body, 80);
        assertEquals(3, contacts.size());
        assertEquals(1, body.sleeps());
    }

    @Test
    void sameInputHasTheSameResult() {
        space.floor(0).block(2, 0, 0).block(2, 1, 0);
        CasingBody first = create(G19, 0.5, 1.5, 0.5);
        CasingBody second = create(G19, 0.5, 1.5, 0.5);
        for (int i = 0; i < 100; i++) {
            run(first, 1);
            run(second, 1);
            assertEquals(first.position(), second.position());
            assertEquals(first.rotation(), second.rotation());
            assertEquals(first.velocity(), second.velocity());
            assertEquals(first.state(), second.state());
        }
    }
}

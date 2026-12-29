/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.DeviceType;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.EffectSink;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.Shot;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ReloadKind;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ShotSnapshot;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HandSessionTest {

    private static class Sink implements EffectSink {
        final List<Long> shots = new ArrayList<>();
        final List<Long> casings = new ArrayList<>();
        final List<Double> ages = new ArrayList<>();
        final List<String> sounds = new ArrayList<>();

        @Override
        public void shot(@NotNull Shot shot) {
            shots.add(shot.snapshot().dischargeId());
        }

        @Override
        public void casing(@NotNull Shot shot, double ageMillis) {
            casings.add(shot.snapshot().dischargeId());
            ages.add(ageMillis);
        }

        @Override
        public void device(@NotNull DeviceType type, @NotNull LivingEntity shooter, @NotNull WeaponAnimation animation, boolean leftArm, boolean armRaised) {
        }

        @Override
        public void foley(@NotNull LivingEntity shooter, @NotNull FoleySound sound) {
            sounds.add(sound.cue());
        }
    }

    private static WeaponAnimation animation;
    private final Sink sink = new Sink();

    @BeforeAll
    static void setup() throws Exception {
        animation = TestWeapons.createAnimation();
    }

    private static HandSession createSession(Object identity, boolean isActionOpen) {
        return new HandSession(identity, "Pistol", animation, 0, WeaponParts.of(animation.getMap(), List.of()), isActionOpen, true, 0);
    }

    private static Shot shot(long id, boolean isEmpty) {
        return new Shot(new ShotSnapshot(id, false, "ads_stock", "stock", isEmpty, 1), null, "Pistol", null, animation,
            WeaponParts.of(animation.getMap(), List.of()), new Location(null, 0, 0, 0), 0f, false, false, 0.0, 1.0, 0L);
    }

    private void run(HandSession session, long from, long to) {
        for (long tick = from; tick <= to; tick++) {
            session.playEffects(sink, null, tick, tick * 50_000_000L);
            session.updateView(tick, tick * 50_000_000L);
        }
    }

    @Test
    void oneReportAndOneCasingPerDischarge() {
        HandSession session = createSession(new Object(), false);
        assertTrue(session.fire(shot(7, false), 0));
        session.playEffects(sink, null, 0, 0L);
        assertEquals(List.of(7L), sink.shots, "must not wait for the next tick");
        assertTrue(session.updateView(0, 0 * 50_000_000L), "the flash is only visible in the tick of the shot");
        assertEquals(1, session.getView().frame().flash());

        // Pellets don't have their own discharge. Being told again about the same one changes nothing
        HandSession same = createSession(new Object(), false);
        same.fire(shot(7, false), 0);
        same.updateView(0, 0 * 50_000_000L);
        assertFalse(session.fire(shot(7, false), 0));
        session.updateView(0, 0 * 50_000_000L);
        for (long tick = 1; tick <= 40; tick++) {
            session.updateView(tick, tick * 50_000_000L);
            same.updateView(tick, tick * 50_000_000L);
            assertEquals(same.getView().frame(), session.getView().frame());
        }

        run(session, 1, 40);
        assertEquals(List.of(7L), sink.shots);
        assertEquals(List.of(7L), sink.casings);
        assertTrue(session.isIdle(40));
        assertEquals(ChannelFrame.IDLE, session.getView().frame());
        assertEquals(List.of(0.0), sink.ages, "released exactly at the cue");
    }

    @Test
    void casingsOfAClosedWeaponAreHandedOver() {
        HandSession session = createSession(new Object(), false);
        session.fire(shot(1, false), 0);
        run(session, 0, 1);
        session.fire(shot(2, false), 1);
        session.playEffects(sink, null, 1, 0L);
        assertEquals(List.of(1L), sink.casings);
        assertEquals(List.of(2L), session.close().stream().map(shot -> shot.snapshot().dischargeId()).toList());
        assertEquals(List.of(), session.close());
    }

    @Test
    void severalShotsInOneTick() {
        HandSession session = createSession(new Object(), false);
        for (long id = 1; id <= 3; id++)
            assertTrue(session.fire(shot(id, false), 0));
        run(session, 0, 40);
        assertEquals(List.of(1L, 2L, 3L), sink.shots);
        assertEquals(List.of(1L, 2L, 3L), sink.casings);
    }

    @Test
    void weaponsWithTheSameTitleAreDifferent() {
        Object first = new Object();
        Object second = new Object();
        HandSession session = createSession(first, false);
        assertTrue(session.owns(first));
        assertFalse(session.owns(second));
        assertFalse(session.owns(null));

        session.fire(shot(1, true), 0);
        run(session, 0, 5);
        HandSession other = createSession(second, false);
        other.updateView(6, 6 * 50_000_000L);
        assertEquals(ChannelFrame.IDLE, other.getView().frame());
    }

    @Test
    void closedSessionIgnoresStaleCallbacks() {
        Object identity = new Object();
        HandSession session = createSession(identity, false);
        session.fire(shot(1, false), 0);
        session.close();
        assertFalse(session.owns(identity));
        assertFalse(session.fire(shot(2, false), 1));
        run(session, 1, 40);
        assertEquals(List.of(), sink.shots);
        assertEquals(List.of(), sink.casings);
    }

    @Test
    void idleKeepsTheLastFrame() {
        HandSession session = createSession(new Object(), true);
        assertTrue(session.updateView(0, 0 * 50_000_000L));
        ChannelFrame open = session.getView().frame();
        assertTrue(open.slide() > 0);
        assertTrue(session.isIdle(0));
        assertFalse(session.updateView(1, 1 * 50_000_000L), "nothing to send again");
        assertEquals(open, session.getView().frame());
    }

    @Test
    void attachmentsCanChangeDuringReload() {
        HandSession session = createSession(new Object(), false);
        session.actionPhase(ActionPhase.BODY, ReloadKind.PARTIAL, 20, 1, false, true, 0);
        run(session, 0, 5);
        ChannelFrame before = session.getView().frame();
        session.setParts(WeaponParts.of(animation.getMap(), List.of("Test_Red_Dot")), 5);
        session.setActionOpen(true, 5); // has to wait
        session.updateView(5, 5 * 50_000_000L);
        assertEquals(before, session.getView().frame());
        assertEquals("red_dot", session.getParts().optic());

        // An Ammo_Per_Reload loop continues after completing
        run(session, 6, 20);
        session.onReloadComplete(false, 20);
        session.actionPhase(ActionPhase.BODY, ReloadKind.PARTIAL, 20, 1, false, true, 20);
        run(session, 20, 25);
        assertFalse(session.isIdle(25));
        assertFalse(session.needsCompletion(), "another loop has started");

        // The last loop ends when nothing follows
        run(session, 26, 40);
        session.onReloadComplete(false, 40);
        assertTrue(session.needsCompletion());
        assertFalse(session.isIdle(80));
    }

    @Test
    void deviceNeedsAnAttachment() {
        HandSession session = createSession(new Object(), false);
        session.toggleDevice();
        assertFalse(session.isDeviceOn());
        assertFalse(session.updateView(0, 0 * 50_000_000L));
        session.setParts(WeaponParts.of(animation.getMap(), List.of("Test_Laser")), 1);
        assertTrue(session.updateView(1, 1 * 50_000_000L));
        assertTrue(session.getView().deviceOn());
    }
}

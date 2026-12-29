/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ClipRoutes;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.Clip;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase.*;
import static com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ReloadKind.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Uses the same 16 clips and layout as a finished weapon.
 */
class RoutedTimelineTest {

    private static final double EPSILON = 1.0E-5;

    private static MotionSet motions;
    private static ClipRoutes routes;

    @BeforeAll
    static void load() throws Exception {
        motions = MotionSet.load(Path.of(RoutedTimelineTest.class.getResource("/animation/routed-motion.json").toURI()));
        routes = new ClipRoutes(Map.of("Red_Dot", optic("__red_dot"), "Ring_Sight", optic("__ring_sight")),
            new ClipRoutes.Hip(null, null), new ClipRoutes.Reload(null, null));
        routes.validate(motions);
    }

    private static ClipRoutes.Optic optic(String suffix) {
        return new ClipRoutes.Optic("ads_in" + suffix, "ads_out" + suffix, "fire_ads" + suffix, "fire_ads_empty_hold" + suffix);
    }

    private static HandTimeline create() {
        FireProfile profile = new FireProfile(true, 5, 4, 0, 1.0, 1.0, true,
            EnumSet.of(Role.SLIDE, Role.TRIGGER, Role.CASING, Role.MAGAZINE),
            Map.of("G19_Suppressor", new MuzzleOptions(false, 0.0, 1, 0)), null);
        return new HandTimeline(profile, motions, routes);
    }

    private static HandTimeline withRedDot() {
        HandTimeline hand = create();
        hand.setSight("Red_Dot", "ads_red_dot", 0);
        return hand;
    }

    private static ShotSnapshot shot(long id, boolean ads, boolean empty) {
        return new ShotSnapshot(id, ads, "ads_red_dot", "stock", empty, 1);
    }

    private static List<String> clips(HandTimeline hand, long tick) {
        return hand.playbacks(tick).stream().map(ClipPlayback::clip).toList();
    }

    private static List<String> names(List<Cue> cues) {
        return cues.stream().map(Cue::name).toList();
    }

    @Test
    void playsClipsOfTheOptic() {
        HandTimeline hand = withRedDot();
        assertEquals(List.of(), clips(hand, 0));
        hand.setAiming(true, 0);
        assertEquals(List.of("ads_in__red_dot"), clips(hand, 1));
        hand.fire(shot(1, true, false), 10);
        assertEquals(List.of("ads_in__red_dot", "fire_ads__red_dot"), clips(hand, 11));
        assertEquals(0.6, hand.sample(11).kick(), EPSILON); // the peak of only this clip

        hand.setAiming(false, 20);
        assertEquals(List.of("ads_out__red_dot"), clips(hand, 21));
        hand.fire(shot(2, false, false), 30);
        assertEquals(List.of("fire_hip"), clips(hand, 31));
        assertEquals(1.0, hand.sample(31).kick(), EPSILON);
        hand.fire(new ShotSnapshot(3, true, null, null, false, 0, "Ring_Sight"), 40);
        assertEquals(List.of("fire_ads__ring_sight"), clips(hand, 41));
    }

    @Test
    void unknownOpticUsesDefaultClips() {
        HandTimeline hand = create();
        hand.setSight("Other_Optic", "ads_stock", 0);
        hand.setAiming(true, 0);
        hand.fire(shot(1, true, true), 5);
        assertEquals(List.of("ads_in", "fire_ads_empty_hold"), clips(hand, 5));
    }

    @Test
    void exitUsesSightFromEntry() {
        HandTimeline hand = withRedDot();
        hand.setAiming(true, 0);
        hand.setAiming(false, 10);
        hand.setSight("stock", "ads_stock", 11);
        for (int tick = 11; tick < 14; tick++) {
            assertEquals("ads_red_dot", hand.sample(tick).anchor());
            assertEquals(List.of("ads_out__red_dot"), clips(hand, tick));
        }
        assertEquals("ads_stock", hand.sample(14).anchor());
        hand.setAiming(true, 14);
        assertEquals("ads_stock", hand.sample(15).anchor());
        assertEquals(List.of("ads_in"), clips(hand, 15));
    }

    @Test
    void changesToNewSightWhileAimed() {
        HandTimeline hand = withRedDot();
        hand.setAiming(true, 0);
        hand.setSight("Ring_Sight", "ads_ring_sight", 10);
        assertEquals(1.0, hand.sample(10).aim());
        assertEquals("ads_red_dot", hand.sample(11).anchor());
        assertTrue(hand.sample(11).aim() < 1.0);
        assertFalse(hand.isIdle(12));

        assertEquals(0.5, hand.sample(12).aim(), EPSILON);
        double previous = 0.5;
        for (int tick = 12; tick <= 15; tick++) {
            assertEquals("ads_ring_sight", hand.sample(tick).anchor());
            assertTrue(hand.sample(tick).aim() >= previous);
            previous = hand.sample(tick).aim();
        }
        assertEquals(1.0, previous);
        assertEquals(List.of("ads_in__ring_sight"), clips(hand, 15));
        assertTrue(hand.isIdle(15));
    }

    @Test
    void sightChangeDoesNotDependOnSampledTicks() {
        HandTimeline smooth = withRedDot();
        HandTimeline lagging = withRedDot();
        for (HandTimeline hand : List.of(smooth, lagging)) {
            hand.setAiming(true, 0);
            hand.setSight("Ring_Sight", "ads_ring_sight", 10);
        }
        for (int tick = 10; tick < 14; tick++)
            smooth.sample(tick);
        assertEquals(smooth.sample(14), lagging.sample(14));
    }

    @Test
    void sightChangeCanBeInterrupted() {
        HandTimeline hand = withRedDot();
        hand.setAiming(true, 0);
        hand.setSight("Ring_Sight", "ads_ring_sight", 10);
        double aim = hand.sample(11).aim();
        hand.setAiming(false, 11);
        assertEquals(aim, hand.sample(11).aim(), EPSILON);
        assertEquals("ads_red_dot", hand.sample(12).anchor()); // still the old sight on the way out
        hand.setAiming(true, 12); // but never aims with it again
        assertEquals("ads_ring_sight", hand.sample(15).anchor());
        assertEquals(1.0, hand.sample(20).aim());
    }

    @Test
    void aimPlaybackMatchesAim() {
        HandTimeline hand = withRedDot();
        hand.setAiming(true, 0);
        for (int tick = 0; tick < 12; tick++) {
            if (tick == 3)
                hand.setAiming(false, tick);
            if (tick == 5)
                hand.setAiming(true, tick);
            for (ClipPlayback playback : hand.playbacks(tick)) {
                Clip clip = motions.clip(playback.clip());
                assertEquals(hand.sample(tick).aim(), clip.channel("aim").at(playback.time()), EPSILON);
            }
        }
        assertEquals(1.0, hand.playbacks(12).getFirst().time());
    }

    @Test
    void kickRecoversBelowZero() {
        HandTimeline hand = withRedDot();
        hand.fire(shot(1, false, false), 0);
        assertEquals(0.5, hand.sample(0).kick(), EPSILON);
        assertEquals(1.0, hand.sample(1).kick(), EPSILON);
        assertEquals(-0.15, hand.sample(3).kick(), EPSILON);
        assertEquals(0.0, hand.sample(4).kick());
    }

    @Test
    void casingChannelFollowsShot() {
        HandTimeline hand = withRedDot();
        hand.fire(shot(1, false, true), 0);
        assertEquals(0.0, hand.sample(0).casing());
        assertTrue(hand.sample(1).casing() > 0.0);
        assertTrue(hand.sample(3).casing() > hand.sample(2).casing());
        assertEquals(0.0, hand.sample(4).casing()); // also when the slide is held
    }

    @Test
    void lastShotPlaysOnceAndOnlyHoldsTheSlide() {
        HandTimeline hand = withRedDot();
        hand.setAiming(true, 0);
        hand.fire(shot(1, true, true), 10);
        assertEquals(List.of("ads_in__red_dot", "fire_ads_empty_hold__red_dot"), clips(hand, 10));
        assertEquals(List.of("shot", "case_eject"), names(hand.drainCues(14)));

        for (int tick = 14; tick < 60; tick++) {
            if (tick == 20 || tick == 40)
                hand.setAiming(false, tick);
            if (tick == 22 || tick == 50)
                hand.setAiming(true, tick);
            PoseSample pose = hand.sample(tick);
            assertEquals(1.0, pose.slide());
            assertEquals(0.0, pose.kick());
            assertEquals(0.0, pose.trigger());
            assertEquals(0.0, pose.casing());
            assertEquals(0, pose.flash());
            assertEquals(List.of(), hand.drainCues(tick));
            assertEquals(new ClipPlayback("fire_ads_empty_hold__red_dot", 1.0, 1), hand.playbacks(tick).getLast());
        }
    }

    // Cues

    @Test
    void casingIsReleasedAfterItsTime() {
        HandTimeline hand = withRedDot();
        hand.fire(shot(1, false, false), 10);
        Cue shot = hand.drainCues(10).getFirst();
        assertEquals(new Cue("shot", 10, 1), shot);
        assertEquals(0.0, shot.age(10));

        Cue casing = hand.drainCues(11).getFirst(); // 40 ms is before this tick, but after the last one
        assertEquals("case_eject", casing.name());
        assertEquals(10.8, casing.time(), EPSILON);
        assertEquals(0.2, casing.age(11), EPSILON);
    }

    @Test
    void lateCuesHaveAge() {
        HandTimeline hand = withRedDot();
        hand.fire(shot(1, false, false), 10);
        List<Cue> cues = hand.drainCues(20);
        assertEquals(List.of("shot", "case_eject"), names(cues));
        assertEquals(10.0, cues.get(0).age(20));
        assertEquals(9.2, cues.get(1).age(20), EPSILON);
        assertEquals(List.of(), hand.drainCues(30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"shot", "unscope", "optic", "reload", "cancel"})
    void casingBelongsToItsShot(String interruption) {
        HandTimeline hand = withRedDot();
        hand.setAiming(true, 0);
        hand.fire(shot(7, true, false), 10);
        hand.drainCues(10);
        switch (interruption) {
            case "shot" -> hand.fire(shot(8, true, false), 10);
            case "unscope" -> hand.setAiming(false, 10);
            case "optic" -> hand.setSight("stock", "ads_stock", 10);
            case "reload" -> hand.actionPhase(BODY, PARTIAL, 32, 3, false, 10);
            default -> {
                hand.actionPhase(BODY, PARTIAL, 32, 3, false, 10);
                hand.cancelReload(false, true, 10);
            }
        }
        List<Long> casings = hand.drainCues(11).stream().filter(cue -> cue.name().equals(Cue.CASE_EJECT)).map(Cue::sourceId).toList();
        assertEquals(interruption.equals("shot") ? List.of(7L, 8L) : List.of(7L), casings);
    }

    // Reloads

    @Test
    void playsEmptyReloadAtAuthoredSpeed() {
        HandTimeline hand = withRedDot();
        hand.fire(shot(1, false, true), 0);
        hand.drainCues(10);

        List<Cue> cues = new ArrayList<>();
        for (int tick = 10; tick <= 48; tick++) {
            if (tick == 10)
                hand.actionPhase(OPEN, EMPTY, 3, 5, false, tick);
            if (tick == 13)
                hand.actionPhase(BODY, EMPTY, 32, 5, false, tick);
            if (tick == 45)
                hand.actionPhase(CLOSE, EMPTY, 3, 5, false, tick);
            if (tick < 48)
                assertEquals((tick - 10) / 38.0, hand.playbacks(tick).getLast().time(), EPSILON); // 1900 ms
            if (tick <= 45)
                assertEquals(1.0, hand.sample(tick).slide(), EPSILON, "closed at " + tick);
            cues.addAll(hand.drainCues(tick));
        }
        assertEquals(List.of("mag_out", "mag_seat", "slide_close"), names(cues));
        assertEquals(13 + 0.17 * 32, cues.get(0).time(), 0.001);
        assertEquals(13 + 0.79 * 32, cues.get(1).time(), 0.001);
        assertEquals(45 + 0.8 * 3, cues.get(2).time(), 0.001);

        PoseSample end = hand.sample(48);
        assertEquals(0.0, end.slide());
        assertEquals(List.of(), clips(hand, 51)); // the held shot is over as well
        assertTrue(hand.isIdle(51));
    }

    @Test
    void slideStaysOpenWhenOpenPhaseIsMissing() {
        HandTimeline hand = withRedDot();
        hand.fire(shot(1, false, true), 0);
        hand.actionPhase(BODY, EMPTY, 40, 5, false, 2); // during recovery
        for (int tick = 2; tick <= 42; tick++)
            assertEquals(1.0, hand.sample(tick).slide(), EPSILON);
        hand.actionPhase(CLOSE, EMPTY, 10, 5, false, 42);
        assertEquals(1.0, hand.sample(44).slide(), EPSILON);
        assertEquals(0.0, hand.sample(50).slide(), EPSILON);
    }

    @Test
    void opensOnceWhenActionWasClosed() {
        HandTimeline hand = withRedDot();
        hand.actionPhase(OPEN, EMPTY, 6, 5, false, 0);
        double previous = 0.0;
        for (int tick = 0; tick <= 38; tick++) {
            if (tick == 6)
                hand.actionPhase(BODY, EMPTY, 32, 5, false, tick);
            double slide = hand.sample(tick).slide();
            assertTrue(slide >= previous - EPSILON, "reversed at " + tick);
            previous = slide;
        }
        assertEquals(1.0, previous, EPSILON);
        assertEquals("slide_open", hand.drainCues(3).getFirst().name());
    }

    @Test
    void closesAfterCompletionWithoutClosePhase() {
        HandTimeline hand = withRedDot();
        hand.setActionOpen(true);
        hand.actionPhase(BODY, EMPTY, 32, 5, false, 0);
        assertEquals(List.of("mag_out", "mag_seat"), names(hand.drainCues(32)));
        hand.completeReload(false, 32);
        hand.completeReload(false, 32); // again
        assertEquals(1.0, hand.sample(32).slide(), EPSILON);
        assertEquals(List.of("slide_close"), names(hand.drainCues(35)));
        assertEquals(0.0, hand.sample(35).slide());
        assertTrue(hand.isIdle(40));

        // A real phase replaces it, without playing its cues twice
        hand.setActionOpen(true);
        hand.actionPhase(BODY, EMPTY, 32, 6, false, 100);
        hand.drainCues(132);
        hand.completeReload(false, 132);
        hand.actionPhase(CLOSE, EMPTY, 6, 6, false, 132);
        assertEquals(List.of("slide_close"), names(hand.drainCues(150)));
        assertTrue(hand.isIdle(150));
    }

    @Test
    void shotCanInterruptClosing() {
        HandTimeline hand = withRedDot();
        hand.setActionOpen(true);
        hand.actionPhase(BODY, EMPTY, 32, 5, false, 0);
        hand.drainCues(32);
        hand.completeReload(false, 32);
        hand.fire(shot(9, false, false), 33);
        assertEquals(List.of("shot", "case_eject"), names(hand.drainCues(60)));
        assertEquals(0.0, hand.sample(60).slide());
        assertTrue(hand.isIdle(60));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void acceptsVeryShortPhases(int ticks) {
        HandTimeline hand = withRedDot();
        hand.setActionOpen(true);
        List<Cue> cues = new ArrayList<>();
        long tick = 0;
        for (ActionPhase phase : ActionPhase.values()) {
            hand.actionPhase(phase, EMPTY, ticks, 5, false, tick);
            if (phase != CLOSE)
                assertEquals(1.0, hand.sample(tick).slide(), EPSILON);
            cues.addAll(hand.drainCues(tick));
            tick += ticks;
        }
        cues.addAll(hand.drainCues(tick + 10));
        assertEquals(List.of("mag_out", "mag_seat", "slide_close"), names(cues));
        assertTrue(hand.isIdle(tick + 10));
        assertEquals(0.0, hand.sample(tick + 10).slide());
    }

    @Test
    void partialReloadHasOnlyABody() {
        HandTimeline hand = withRedDot();
        hand.actionPhase(BODY, PARTIAL, 32, 5, false, 0);
        for (int tick = 0; tick < 32; tick++) {
            assertEquals(tick / 32.0, hand.sample(tick).reload(), EPSILON);
            assertEquals(new ClipPlayback("reload_partial", tick / 32.0, 5), hand.playbacks(tick).getLast());
            assertEquals(0.0, hand.sample(tick).slide());
        }
        hand.completeReload(false, 32);
        assertEquals(List.of("mag_out", "mag_seat"), names(hand.drainCues(32)));
        assertTrue(hand.isIdle(32));
        assertEquals(List.of(), clips(hand, 32));
    }

    @Test
    void cancelReturnsPlaybackToAnEnd() {
        HandTimeline hand = withRedDot();
        hand.actionPhase(BODY, PARTIAL, 32, 5, false, 0);
        hand.cancelReload(false, true, 8);
        assertEquals(new ClipPlayback("reload_partial", 0.25, 5), hand.playbacks(8).getLast());
        assertTrue(hand.playbacks(10).getLast().time() < 0.25);
        assertEquals(List.of(), clips(hand, 11));
    }

    /**
     * Red dot, suppressor and 1 round: aim, fire, stop aiming, reload, aim again.
     */
    @Test
    void playsWholeSequence() {
        HandTimeline hand = withRedDot();
        List<Cue> cues = new ArrayList<>();
        for (int tick = 0; tick < 100; tick++) {
            switch (tick) {
                case 0, 80 -> hand.setAiming(true, tick);
                case 10 -> hand.fire(new ShotSnapshot(1, true, "ads_red_dot", "G19_Suppressor", true, 1, "Red_Dot"), tick);
                case 20 -> hand.setAiming(false, tick);
                case 30 -> hand.actionPhase(BODY, EMPTY, 32, 5, false, tick);
                case 62 -> hand.actionPhase(CLOSE, EMPTY, 3, 5, false, tick);
                case 65 -> hand.completeReload(false, tick);
                default -> {
                }
            }
            PoseSample pose = hand.sample(tick);
            assertEquals("ads_red_dot", pose.anchor());
            assertEquals(0, pose.flash());
            if (tick >= 11 && tick <= 62)
                assertEquals(1.0, pose.slide(), EPSILON, "closed at " + tick);
            cues.addAll(hand.drainCues(tick));
        }
        assertEquals(List.of("shot", "case_eject", "mag_out", "mag_seat", "slide_close"), names(cues));
        PoseSample end = hand.sample(100);
        assertEquals(new PoseSample("ads_red_dot", 1, 0, 0, 0, 0, null, 0, 0), end);
        assertEquals(List.of("ads_in__red_dot"), clips(hand, 100));
    }
}

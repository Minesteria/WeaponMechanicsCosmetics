/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.LongStream;

import static com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase.*;
import static com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ReloadKind.*;
import static org.junit.jupiter.api.Assertions.*;

class HandTimelineTest {

    private static final double EPSILON = 1.0E-9;
    private static final Set<Role> PISTOL_ROLES = EnumSet.of(Role.SLIDE, Role.TRIGGER, Role.CASING, Role.MAGAZINE);
    private static final Set<Role> RIFLE_ROLES = EnumSet.of(Role.BOLT, Role.CASING, Role.MAGAZINE);
    private static final Map<String, MuzzleOptions> MUZZLES = Map.of(
        "stock", new MuzzleOptions(true, 1.0, 2, 2), "suppressor", new MuzzleOptions(false, 0.0, 1, 0));

    private static MotionSet pistolMotions;
    private static MotionSet rifleMotions;

    private long nextId = 1;

    @BeforeAll
    static void load() throws Exception {
        pistolMotions = MotionSet.load(Path.of(HandTimelineTest.class.getResource("/animation/pistol-motion.json").toURI()));
        rifleMotions = MotionSet.load(Path.of(HandTimelineTest.class.getResource("/animation/rifle-motion.json").toURI()));
    }

    private static FireProfile profile(Set<Role> roles, boolean openOnEmpty) {
        return new FireProfile(true, 5, 4, 0, 0.8, 0.5, openOnEmpty, roles, MUZZLES, null);
    }

    private static HandTimeline pistol() {
        return new HandTimeline(profile(PISTOL_ROLES, true), pistolMotions);
    }

    private static HandTimeline rifle() {
        return new HandTimeline(profile(RIFLE_ROLES, false), rifleMotions);
    }

    private ShotSnapshot shot() {
        return shot(false);
    }

    private ShotSnapshot shot(boolean empty) {
        return new ShotSnapshot(nextId++, false, "ads_stock", "stock", empty, 1);
    }

    private static List<Long> sources(List<Cue> cues, String name) {
        return cues.stream().filter(cue -> cue.name().equals(name)).map(Cue::sourceId).toList();
    }

    private static List<String> names(List<Cue> cues) {
        return cues.stream().map(Cue::name).toList();
    }

    private static void assertRest(HandTimeline hand, long tick, double slide, double mag) {
        hand.drainCues(tick);
        PoseSample pose = hand.sample(tick);
        assertEquals(slide, pose.slide(), "slide");
        assertEquals(mag, pose.mag(), "mag");
        assertEquals(0.0, pose.kick(), "kick");
        assertEquals(0.0, pose.trigger(), "trigger");
        assertNull(pose.reloadClip());
        assertTrue(hand.isIdle(tick));
    }

    // Aim

    @Test
    void startsIdle() {
        HandTimeline hand = pistol();
        assertEquals(List.of(), hand.drainCues(0));
        assertRest(hand, 0, 0, 0);
    }

    @Test
    void aimsInAndOut() {
        HandTimeline hand = pistol();
        hand.setAnchor("ads_red_dot");
        hand.setAiming(true, 10);
        double previous = 0.0;
        assertEquals(0.0, hand.sample(10).aim());
        for (int tick = 11; tick <= 15; tick++) {
            assertFalse(hand.isIdle(tick - 1));
            double aim = hand.sample(tick).aim();
            assertTrue(aim > previous);
            previous = aim;
        }
        assertEquals(1.0, previous);
        assertEquals("ads_red_dot", hand.sample(15).anchor());
        assertTrue(hand.isIdle(15));

        hand.setAiming(false, 20);
        assertEquals(1.0, hand.sample(20).aim());
        assertTrue(hand.sample(23).aim() > 0.0);
        assertEquals(0.0, hand.sample(24).aim());
    }

    @Test
    void aimReversesFromRenderedValue() {
        HandTimeline hand = pistol();
        hand.setAiming(true, 0);
        double before = hand.sample(2).aim();
        assertTrue(before > 0.0 && before < 0.5);

        hand.setAiming(false, 2);
        assertEquals(before, hand.sample(2).aim(), EPSILON);
        assertTrue(hand.sample(3).aim() < before);
        assertEquals(0.0, hand.sample(4).aim()); // only a part of the 4 ticks

        hand.setAiming(false, 4); // no change
        assertTrue(hand.isIdle(4));
    }

    // Fire

    @Test
    void firesOnce() {
        HandTimeline hand = pistol();
        hand.fire(shot(), 0);
        assertEquals(List.of(new Cue("shot", 0, 1)), hand.drainCues(0));
        assertEquals(List.of(), hand.drainCues(0));
        assertEquals(1, hand.sample(0).flash());
        assertEquals(1.0, hand.sample(0).trigger());

        PoseSample pose = hand.sample(1);
        assertEquals(0.5, pose.kick(), EPSILON);
        assertEquals(1.0, pose.slide(), EPSILON);
        assertEquals(0, pose.flash());
        assertFalse(hand.isIdle(1));
        assertEquals(List.of(new Cue("case_eject", 1, 1)), hand.drainCues(1));
        assertRest(hand, 4, 0, 0);
    }

    @Test
    void usesAdsClipWhileAiming() {
        HandTimeline hand = pistol();
        hand.fire(new ShotSnapshot(1, true, "ads_stock", null, false, 2), 0);
        assertEquals(2, hand.sample(0).flash());
        assertEquals(0.25, hand.sample(1).kick(), EPSILON);
        assertEquals("ads_stock", hand.sample(1).anchor());
    }

    @Test
    void firesMidAim() {
        HandTimeline aiming = pistol();
        HandTimeline firing = pistol();
        aiming.setAiming(true, 0);
        firing.setAiming(true, 0);
        PoseSample before = firing.sample(2);
        firing.fire(shot(), 2);
        assertEquals(before.aim(), firing.sample(2).aim());
        assertEquals(before.kick(), firing.sample(2).kick());
        assertEquals(before.slide(), firing.sample(2).slide());
        for (int tick = 3; tick < 8; tick++)
            assertEquals(aiming.sample(tick).aim(), firing.sample(tick).aim());
        assertEquals(1.0, firing.sample(8).aim());
        assertEquals(0.0, firing.sample(8).kick());
    }

    @Test
    void retriggersFromCurrentOffset() {
        HandTimeline hand = pistol();
        hand.fire(shot(), 0);
        PoseSample before = hand.sample(2);
        assertTrue(before.kick() > 0.0 && before.slide() > 0.0);
        hand.fire(shot(), 2);
        assertEquals(before.kick(), hand.sample(2).kick(), EPSILON);
        assertEquals(before.slide(), hand.sample(2).slide(), EPSILON);
        assertTrue(hand.sample(3).kick() > 0.5); // more than 1 shot
        assertRest(hand, 6, 0, 0); // no backlog
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void burstNeverSnapsToIdleOrExceedsLimit(int interval) {
        HandTimeline hand = pistol();
        List<Cue> cues = new ArrayList<>();
        int last = 9 * interval;
        for (int tick = 0; tick <= last; tick++) {
            if (tick % interval == 0)
                hand.fire(shot(), tick);
            double kick = hand.sample(tick).kick();
            assertTrue(kick <= 0.8, "kick " + kick);
            assertTrue(tick == 0 || kick > 0.0, "snapped to idle at " + tick);
            cues.addAll(hand.drainCues(tick));
        }
        cues.addAll(hand.drainCues(last + 4));
        assertRest(hand, last + 4, 0, 0);

        List<Long> expected = LongStream.rangeClosed(1, 10).boxed().toList();
        assertEquals(expected, sources(cues, "shot"));
        assertEquals(expected, sources(cues, "case_eject"));
    }

    @Test
    void semiReturnsToIdleBetweenShots() {
        HandTimeline hand = pistol();
        for (int tick = 0; tick < 50; tick += 10) {
            hand.fire(shot(), tick);
            assertEquals(0.5, hand.sample(tick + 1).kick(), EPSILON);
            assertEquals(List.of("shot", "case_eject"), names(hand.drainCues(tick + 4)));
            assertRest(hand, tick + 4, 0, 0);
        }
    }

    @Test
    void playsEveryShotOfFullAuto() {
        HandTimeline hand = pistol();
        List<Cue> cues = new ArrayList<>();
        for (int tick = 0; tick < 20; tick++) {
            for (int i = 0; i < 6; i++) // 120 shots per second
                hand.fire(shot(), tick);
            List<Cue> drained = hand.drainCues(tick);
            assertEquals(6, sources(drained, "shot").size());
            cues.addAll(drained);
            assertTrue(hand.sample(tick).kick() <= 0.8);
            assertEquals(1, hand.sample(tick).flash());
        }
        cues.addAll(hand.drainCues(30));
        List<Long> expected = LongStream.rangeClosed(1, 120).boxed().toList();
        assertEquals(expected, sources(cues, "shot"));
        assertEquals(expected, sources(cues, "case_eject"));
        assertRest(hand, 30, 0, 0);
    }

    @Test
    void lagNeitherLosesNorRepeatsCues() {
        Random random = new Random(26);
        for (int run = 0; run < 200; run++) {
            HandTimeline hand = pistol();
            nextId = 1;
            List<Cue> cues = new ArrayList<>();
            long tick = 0;
            for (int i = 0; i < 40; i++) {
                tick += random.nextInt(8);
                hand.fire(shot(), tick);
                if (random.nextBoolean())
                    cues.addAll(hand.drainCues(tick));
            }
            cues.addAll(hand.drainCues(tick + 100));
            List<Long> expected = LongStream.rangeClosed(1, 40).boxed().toList();
            assertEquals(expected, sources(cues, "shot"));
            assertEquals(expected, sources(cues, "case_eject"));
        }
    }

    @Test
    void skippedTicksDoNotChangeThePose() {
        HandTimeline smooth = pistol();
        HandTimeline lagging = pistol();
        List<Cue> smoothCues = new ArrayList<>();
        for (HandTimeline hand : List.of(smooth, lagging)) {
            hand.setActionOpen(true);
            hand.actionPhase(BODY, EMPTY, 20, 7, false, 0);
        }
        for (int tick = 0; tick < 20; tick++) {
            smooth.sample(tick);
            smoothCues.addAll(smooth.drainCues(tick));
        }
        for (HandTimeline hand : List.of(smooth, lagging))
            hand.actionPhase(CLOSE, EMPTY, 5, 7, false, 20);
        for (int tick = 20; tick < 27; tick++) {
            smooth.sample(tick);
            smoothCues.addAll(smooth.drainCues(tick));
        }
        assertEquals(smooth.sample(27), lagging.sample(27));
        assertEquals(smoothCues, lagging.drainCues(27));
        assertEquals(smooth.sample(40), lagging.sample(40));
    }

    @Test
    void suppressorOnlyChangesFlash() {
        HandTimeline stock = pistol();
        HandTimeline suppressed = pistol();
        for (int tick = 0; tick < 12; tick++) {
            if (tick % 3 == 0) {
                stock.fire(new ShotSnapshot(tick, false, null, "stock", tick == 9, 3), tick);
                suppressed.fire(new ShotSnapshot(tick, false, null, "suppressor", tick == 9, 3), tick);
                assertEquals(3, stock.sample(tick).flash());
            }
            PoseSample pose = stock.sample(tick);
            assertEquals(new PoseSample(pose.anchor(), pose.aim(), pose.kick(), pose.slide(), pose.trigger(), pose.mag(),
                pose.reloadClip(), pose.reload(), 0), suppressed.sample(tick));
            assertEquals(stock.drainCues(tick), suppressed.drainCues(tick));
        }
    }

    @Test
    void lastRoundHoldsActionOpen() {
        HandTimeline hand = pistol();
        hand.fire(shot(true), 0);
        for (int tick = 1; tick < 4; tick++)
            assertEquals(1.0, hand.sample(tick).slide());
        assertRest(hand, 4, 1, 0);
        assertRest(hand, 1000, 1, 0);

        hand.fire(shot(), 1001);
        assertEquals(1.0, hand.sample(1001).slide());
        assertRest(hand, 1005, 0, 0);
    }

    @Test
    void lastRoundOnlyHoldsWhenConfigured() {
        HandTimeline hand = new HandTimeline(profile(PISTOL_ROLES, false), pistolMotions);
        hand.fire(shot(true), 0);
        assertRest(hand, 4, 0, 0);

        hand = pistol();
        hand.fire(shot(false), 0);
        assertRest(hand, 4, 0, 0);
    }

    @Test
    void twoHandsAreIndependent() {
        HandTimeline main = pistol();
        HandTimeline off = pistol();
        main.fire(shot(true), 0);
        off.actionPhase(BODY, PARTIAL, 20, 1, false, 0);
        off.setAiming(true, 0);

        assertEquals(1, main.drainCues(0).size());
        assertEquals(0, off.drainCues(0).size());
        assertEquals(0.0, off.sample(1).kick());
        assertNull(main.sample(1).reloadClip());
        assertEquals("reload_partial", off.sample(1).reloadClip());
        assertEquals(0.0, main.sample(5).aim());
        assertRest(main, 5, 1, 0);
        assertFalse(off.isIdle(5));
    }

    // Firearm action after a shot

    @Test
    void playsShotAction() {
        HandTimeline hand = rifle();
        hand.fire(shot(), 0);
        hand.actionPhase(OPEN, PARTIAL, 4, 1, true, 0);
        assertEquals(0.5, hand.sample(2).slide(), EPSILON);
        assertEquals(1.0, hand.sample(4).slide());
        hand.actionPhase(CLOSE, PARTIAL, 2, 1, true, 4);
        assertEquals(1.0, hand.sample(4).slide());
        assertEquals(0.5, hand.sample(5).slide(), EPSILON);
        assertRest(hand, 6, 0, 0);
    }

    @Test
    void staleRecoveryCannotMoveNewerShot() {
        HandTimeline hand = rifle();
        HandTimeline clean = rifle();
        hand.fire(shot(), 0);
        hand.actionPhase(OPEN, PARTIAL, 2, 5, true, 0);
        assertEquals(1.0, hand.sample(5).slide());
        hand.fire(shot(), 5);
        clean.setActionOpen(true);
        clean.fire(shot(), 5);
        hand.actionPhase(CLOSE, PARTIAL, 10, 5, true, 5); // from the first shot
        for (int tick = 5; tick < 10; tick++)
            assertEquals(clean.sample(tick), hand.sample(tick));
    }

    @Test
    void shotsInTheSameTickKeepTheirAction() {
        HandTimeline hand = rifle();
        hand.fire(shot(), 0);
        hand.actionPhase(OPEN, PARTIAL, 4, 1, true, 0);
        hand.fire(shot(), 0);
        assertEquals(1.0, hand.sample(4).slide());
        hand.actionPhase(CLOSE, PARTIAL, 1, 1, true, 4);
        assertRest(hand, 5, 0, 0);
    }

    @Test
    void shotActionDoesNotCloseHeldAction() {
        HandTimeline hand = pistol();
        hand.fire(shot(true), 0);
        hand.actionPhase(OPEN, EMPTY, 2, 1, true, 0);
        hand.actionPhase(CLOSE, EMPTY, 2, 1, true, 2);
        assertRest(hand, 10, 1, 0);
    }

    // Reload

    @Test
    void mapsPhasesToScheduledTicks() {
        HandTimeline hand = pistol();
        hand.actionPhase(OPEN, EMPTY, 10, 3, false, 0);
        assertEquals(0.0, hand.sample(0).reload());
        assertEquals(0.05, hand.sample(5).reload(), EPSILON);
        hand.actionPhase(BODY, EMPTY, 7, 3, false, 10);
        assertEquals(0.1, hand.sample(10).reload(), EPSILON);
        assertEquals(0.4, hand.sample(13).reload(), EPSILON);
        assertEquals(1.0, hand.sample(13).mag(), EPSILON);
        assertEquals("reload_empty", hand.sample(13).reloadClip());
        hand.actionPhase(CLOSE, EMPTY, 4, 3, false, 17);
        assertEquals(0.8, hand.sample(17).reload(), EPSILON);
        assertEquals(0.9, hand.sample(19).reload(), EPSILON);
        assertEquals(1.0, hand.sample(19).slide(), EPSILON);
        assertEquals(0.0, hand.sample(20).slide(), EPSILON);

        assertEquals(List.of(new Cue("slide_open", 5, 3), new Cue("mag_out", 12, 3), new Cue("mag_in", 16, 3),
            new Cue("grip", 17, 3), new Cue("slide_release", 19, 3), new Cue("ready", 21, 3)), hand.drainCues(21));
        assertRest(hand, 21, 0, 0); // the clip has ended, even without completeReload
        hand.completeReload(false, 21);
        assertRest(hand, 21, 0, 0);
    }

    @Test
    void acceptsPhasesOfOneTick() {
        HandTimeline hand = pistol();
        hand.actionPhase(OPEN, EMPTY, 1, 3, false, 0);
        hand.actionPhase(BODY, EMPTY, 1, 3, false, 1);
        assertEquals(0.1, hand.sample(1).reload(), EPSILON);
        hand.actionPhase(CLOSE, EMPTY, 1, 3, false, 2);
        assertEquals(0.8, hand.sample(2).reload(), EPSILON);
        assertEquals(List.of("slide_open", "mag_out", "mag_in", "grip", "slide_release", "ready"), names(hand.drainCues(3)));
        hand.completeReload(false, 3);
        assertRest(hand, 6, 0, 0);
    }

    @ParameterizedTest
    @EnumSource(ActionPhase.class)
    void startsAtAnyPhaseWithoutJump(ActionPhase phase) {
        HandTimeline hand = pistol();
        hand.actionPhase(phase, EMPTY, 10, 3, false, 0);
        PoseSample pose = hand.sample(0);
        assertEquals(0.0, pose.reload(), EPSILON);
        assertEquals(0.0, pose.slide(), EPSILON);
        assertEquals(0.0, pose.mag(), EPSILON);

        MotionSet.Range range = pistolMotions.clip("reload_empty").phases().get(phase);
        assertEquals((range.from() + range.to()) / 2.0, hand.sample(5).reload(), EPSILON);
        hand.completeReload(false, 10);
        assertRest(hand, 30, 0, 0);
    }

    @ParameterizedTest
    @EnumSource(ActionPhase.class)
    void reloadDoesNotReopenOpenAction(ActionPhase first) {
        HandTimeline hand = pistol();
        hand.fire(shot(true), 0);
        hand.drainCues(10);

        long tick = 10;
        for (ActionPhase phase : ActionPhase.values()) {
            if (phase.compareTo(first) < 0)
                continue;
            hand.actionPhase(phase, EMPTY, 10, 3, false, tick);
            for (int i = 0; i < (phase == CLOSE ? 5 : 10); i++)
                assertEquals(1.0, hand.sample(tick + i).slide(), EPSILON, phase + " " + i);
            tick += 10;
        }
        assertFalse(names(hand.drainCues(tick)).contains("slide_open"));
        assertRest(hand, tick + 3, 0, 0);
    }

    @Test
    void heldActionClosesOnceDuringClip() {
        HandTimeline hand = pistol();
        hand.setActionOpen(true);
        hand.actionPhase(CLOSE, EMPTY, 20, 3, false, 0);
        double previous = 1.0;
        for (int tick = 0; tick <= 20; tick++) {
            double slide = hand.sample(tick).slide();
            assertTrue(slide <= previous);
            previous = slide;
        }
        assertEquals(0.0, previous);
    }

    @Test
    void openActionStaysOpenWhenClipDoesNotCloseIt() {
        HandTimeline hand = pistol();
        hand.setActionOpen(true);
        hand.actionPhase(BODY, PARTIAL, 10, 3, false, 0); // reload_partial has no slide channel
        assertEquals(1.0, hand.sample(9).slide());
        hand.actionPhase(CLOSE, PARTIAL, 4, 3, false, 10);
        assertEquals(1.0, hand.sample(10).slide());
        assertEquals(0.5, hand.sample(12).slide(), EPSILON);
        assertRest(hand, 17, 0, 0);
    }

    @Test
    void repeatsBodyAfterEachCompletion() {
        HandTimeline hand = pistol();
        hand.setActionOpen(true);
        List<Cue> cues = new ArrayList<>();
        long tick = 0;
        for (int round = 0; round < 3; round++) {
            PoseSample before = hand.sample(tick);
            hand.actionPhase(BODY, EMPTY, 7, 3, false, tick);
            assertEquals(before.reload(), hand.sample(tick).reload(), EPSILON);
            for (int i = 0; i < 7; i++) {
                assertEquals(1.0, hand.sample(tick + i).slide(), EPSILON);
                if (i == 3)
                    assertEquals(1.0, hand.sample(tick + i).mag(), EPSILON);
                cues.addAll(hand.drainCues(tick + i));
            }
            tick += 7;
            hand.completeReload(true, tick);
        }
        assertEquals(List.of("mag_out", "mag_in", "mag_out", "mag_in", "mag_out", "mag_in"), names(cues));
        hand.actionPhase(CLOSE, EMPTY, 4, 3, false, tick);
        assertEquals(1.0, hand.sample(tick).slide(), EPSILON);
        assertRest(hand, tick + 7, 0, 0);
    }

    @Test
    void repeatsBodyWithoutCompletion() {
        HandTimeline hand = pistol();
        hand.actionPhase(BODY, PARTIAL, 7, 3, false, 0);
        hand.actionPhase(BODY, PARTIAL, 7, 3, false, 7);
        assertEquals(0.4, hand.sample(10).reload(), EPSILON);
        assertEquals(List.of("mag_out", "mag_in", "mag_out", "mag_in"), names(hand.drainCues(14)));
    }

    @Test
    void acceptsPumpOrder() {
        HandTimeline hand = pistol();
        List<Cue> cues = new ArrayList<>();
        PoseSample before = hand.sample(0);
        for (int tick = 0; tick <= 30; tick++) {
            if (tick % 10 == 0 && tick < 30) {
                hand.actionPhase(List.of(BODY, OPEN, CLOSE).get(tick / 10), EMPTY, 10, 3, false, tick);
                PoseSample after = hand.sample(tick);
                assertEquals(before.reload(), after.reload(), 0.1);
                assertEquals(before.slide(), after.slide(), EPSILON);
            }
            before = hand.sample(tick);
            cues.addAll(hand.drainCues(tick));
        }
        assertEquals(List.of("mag_out", "mag_in", "slide_open", "grip", "slide_release", "ready"), names(cues));
        assertRest(hand, 33, 0, 0);
    }

    @Test
    void cancelBeforeAmmoCommit() {
        HandTimeline hand = pistol();
        hand.setActionOpen(true);
        hand.actionPhase(BODY, EMPTY, 14, 3, false, 0);
        PoseSample before = hand.sample(6);
        assertEquals(1.0, before.mag(), EPSILON);
        hand.cancelReload(true, true, 6);
        assertEquals(before, hand.sample(6));
        assertEquals(List.of("mag_out"), names(hand.drainCues(100))); // nothing after the cancel
        assertRest(hand, 100, 1, 0);

        hand.actionPhase(CLOSE, EMPTY, 5, 3, false, 101); // was already scheduled
        assertRest(hand, 101, 1, 0);
    }

    @Test
    void cancelAfterAmmoCommit() {
        HandTimeline hand = pistol();
        hand.setActionOpen(true);
        hand.actionPhase(BODY, EMPTY, 10, 3, false, 0);
        hand.actionPhase(CLOSE, EMPTY, 10, 3, false, 10);
        hand.drainCues(12);
        hand.cancelReload(false, true, 12);
        assertEquals(1.0, hand.sample(12).slide(), EPSILON);
        assertEquals(List.of(), hand.drainCues(100));
        assertRest(hand, 100, 0, 0);
    }

    @Test
    void removedMagazineStaysOutUntilNextReload() {
        HandTimeline hand = pistol();
        hand.actionPhase(BODY, PARTIAL, 14, 3, false, 0);
        hand.cancelReload(false, false, 1);
        assertRest(hand, 4, 0, 1);

        hand.actionPhase(BODY, PARTIAL, 14, 4, false, 10);
        for (int tick = 10; tick <= 20; tick++)
            assertEquals(1.0, hand.sample(tick).mag(), EPSILON);
        hand.completeReload(false, 24);
        assertRest(hand, 27, 0, 0);
    }

    @Test
    void shotInterruptsReload() {
        HandTimeline hand = pistol();
        hand.actionPhase(BODY, PARTIAL, 14, 3, false, 0);
        PoseSample before = hand.sample(6);
        hand.fire(shot(), 6);
        assertEquals(before.reload(), hand.sample(6).reload(), EPSILON);
        assertEquals(before.mag(), hand.sample(6).mag(), EPSILON);

        // The rest of the interrupted reload can't affect the shot
        PoseSample next = hand.sample(7);
        hand.cancelReload(true, true, 7);
        hand.actionPhase(CLOSE, PARTIAL, 20, 3, false, 7);
        assertEquals(next, hand.sample(7));
        assertEquals(List.of("mag_out", "shot", "case_eject"), names(hand.drainCues(100)));
        assertRest(hand, 100, 0, 0);
    }

    @Test
    void newReloadReplacesOldOne() {
        HandTimeline hand = pistol();
        hand.actionPhase(BODY, PARTIAL, 14, 3, false, 0);
        hand.actionPhase(BODY, PARTIAL, 14, 4, false, 2);
        hand.actionPhase(CLOSE, PARTIAL, 5, 3, false, 3); // stale
        assertEquals(List.of(4L), sources(hand.drainCues(16), "mag_out"));
        assertEquals("reload_partial", hand.sample(16).reloadClip());
    }

    @Test
    void cuesSurviveEarlyPhaseEnd() {
        HandTimeline hand = pistol();
        hand.actionPhase(BODY, EMPTY, 14, 3, false, 0);
        hand.actionPhase(CLOSE, EMPTY, 4, 3, false, 11); // mag_in was planned for tick 12
        assertEquals(List.of("mag_out", "mag_in", "grip"), names(hand.drainCues(11)));
    }

    @Test
    void setActionOpenIsInstant() {
        HandTimeline hand = pistol();
        hand.setActionOpen(true);
        assertRest(hand, 0, 1, 0);
        hand.setActionOpen(false);
        assertRest(hand, 0, 0, 0);
    }

    @Test
    void resetForgetsEverything() {
        HandTimeline hand = pistol();
        hand.setAnchor("ads_stock");
        hand.setAiming(true, 0);
        hand.fire(shot(true), 1);
        hand.actionPhase(BODY, EMPTY, 14, 3, false, 2);
        hand.reset();
        assertEquals(new PoseSample("ads_stock", 0, 0, 0, 0, 0, null, 0, 0), hand.sample(3));
        assertEquals(List.of(), hand.drainCues(100));
        hand.actionPhase(CLOSE, EMPTY, 14, 3, false, 101); // from before the reset
        assertTrue(hand.isIdle(101));
        hand.actionPhase(BODY, EMPTY, 14, 4, false, 102);
        assertFalse(hand.isIdle(102));
    }

    // Profiles

    @Test
    void rifleHasBoltButNoTrigger() {
        HandTimeline hand = rifle();
        hand.setAiming(true, 0); // has no ads clips
        assertEquals(1.0, hand.sample(5).aim());
        hand.fire(shot(), 10);
        assertEquals(0.0, hand.sample(10).trigger());
        assertEquals(1.0, hand.sample(11).slide(), EPSILON);
        assertEquals(List.of("shot", "case_eject"), names(hand.drainCues(11))); // no trigger_click

        hand.actionPhase(BODY, PARTIAL, 10, 1, false, 20); // only has the empty clip
        assertEquals("reload_empty", hand.sample(25).reloadClip());
        assertEquals(1.0, hand.sample(25).mag(), EPSILON);
    }

    @Test
    void missingRolesHaveNoChannelsOrCues() {
        HandTimeline hand = new HandTimeline(profile(Set.of(), true), pistolMotions);
        hand.fire(shot(true), 0);
        for (int tick = 0; tick <= 60; tick++) {
            if (tick == 10)
                hand.actionPhase(OPEN, EMPTY, 10, 3, false, tick);
            if (tick == 20)
                hand.actionPhase(BODY, EMPTY, 20, 3, false, tick);
            if (tick == 40)
                hand.actionPhase(CLOSE, EMPTY, 10, 3, false, tick);
            PoseSample pose = hand.sample(tick);
            assertEquals(0.0, pose.slide());
            assertEquals(0.0, pose.trigger());
            assertEquals(0.0, pose.mag());
        }
        assertEquals(List.of("shot", "grip", "ready"), names(hand.drainCues(60)));
    }

    @Test
    void idleMeansThePoseIsFinal() {
        Random random = new Random(3);
        for (int run = 0; run < 500; run++) {
            HandTimeline hand = pistol();
            long tick = 0;
            for (int i = 0; i < 20; i++) {
                tick += random.nextInt(6);
                switch (random.nextInt(6)) {
                    case 0 -> hand.setAiming(random.nextBoolean(), tick);
                    case 1, 2 -> hand.fire(shot(random.nextInt(4) == 0), tick);
                    case 3 -> hand.actionPhase(ActionPhase.values()[random.nextInt(3)], EMPTY, 1 + random.nextInt(8), 1 + i / 3, random.nextBoolean(), tick);
                    case 4 -> hand.cancelReload(random.nextBoolean(), random.nextBoolean(), tick);
                    default -> hand.completeReload(random.nextBoolean(), tick);
                }
                PoseSample pose = hand.sample(tick);
                for (double value : new double[]{pose.aim(), pose.kick(), pose.slide(), pose.trigger(), pose.mag(), pose.reload()})
                    assertTrue(value >= 0.0 && value <= 1.0, pose.toString());
            }
            hand.completeReload(false, tick);
            hand.drainCues(tick + 20);
            assertTrue(hand.isIdle(tick + 20));
            PoseSample pose = hand.sample(tick + 20);
            assertEquals(pose, hand.sample(tick + 1000));
            assertTrue((pose.slide() == 0.0 || pose.slide() == 1.0) && pose.mag() == 0.0 && pose.kick() == 0.0, pose.toString());
        }
    }
}

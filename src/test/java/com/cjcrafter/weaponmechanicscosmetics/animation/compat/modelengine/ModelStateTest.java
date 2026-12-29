/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.ObserverBackend;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ClipPlayback;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.PoseSample;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable.Animation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModelStateTest {

    static ObserverBackend.Frame frame(double slide, ClipPlayback... clips) {
        PoseSample pose = new PoseSample(null, 0, 0, slide, 0, 0, null, 0, 0);
        return new ObserverBackend.Frame(pose, ChannelFrame.IDLE, List.of(), false, false, List.of(clips), Animation.BOW);
    }

    @Test
    void usesTheAuthoredClips() {
        ModelState state = ModelState.of(frame(1.0, new ClipPlayback("ads_in__red_dot", 1.0, 1), new ClipPlayback("fire_ads_empty_hold__red_dot", 0.25, 7)));
        assertEquals(Map.of("ads_in__red_dot", 1.0, "fire_ads_empty_hold__red_dot", 0.25), state.clips());
        assertEquals(1.0, state.action());
    }

    @Test
    void idleWeaponHasNoClips() {
        assertEquals(Map.of(), ModelState.of(frame(0.0)).clips());
    }

    @Test
    void speedReachesTheProgressInOneTick() {
        double time = 0.0;
        for (double progress : new double[]{0.1, 0.9, 0.3, 1.0, 0.0}) {
            // This is how ModelEngine moves a clip with LoopMode.HOLD
            time = Math.min(time + ModelState.speedTo(progress, 1.6, time) * 0.05, 1.6);
            assertEquals(progress * 1.6, time, 1.0e-9);
        }
    }

    @Test
    void bonesOnlyChangeWithPartsAndDevice() {
        ModelState state = new ModelState(Map.of(), 0, List.of("stock"), false);
        assertTrue(state.hasSameBones(new ModelState(Map.of("fire_hip", 0.5), 1, List.of("stock"), false)));
        assertFalse(state.hasSameBones(new ModelState(Map.of(), 0, List.of("red_dot"), false)));
        assertFalse(state.hasSameBones(new ModelState(Map.of(), 0, List.of("stock"), true)));
        assertFalse(state.hasSameBones(null));
    }
}

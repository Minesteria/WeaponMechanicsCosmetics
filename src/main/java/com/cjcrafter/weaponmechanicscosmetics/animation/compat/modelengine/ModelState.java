/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.render.ObserverBackend;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ClipPlayback;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a model has to look like right now. This never depends on earlier states, so viewers who come
 * later see the same as everybody else.
 *
 * @param clips    The time (0..1) of each authored clip which is playing.
 * @param action   How far the slide or bolt is open, 0..1. The clips are not used for this, since a shot
 *                 that holds it open and a reload can both move it.
 * @param parts    The choice for each slot.
 * @param deviceOn Whether the light or laser is on.
 */
record ModelState(@NotNull Map<String, Double> clips, double action, @NotNull List<String> parts, boolean deviceOn) {

    private static final double SECONDS_PER_TICK = 0.05;

    ModelState {
        clips = Map.copyOf(clips);
        parts = List.copyOf(parts);
    }

    static @NotNull ModelState of(@NotNull ObserverBackend.Frame frame) {
        Map<String, Double> clips = new HashMap<>();
        for (ClipPlayback playback : frame.clips())
            clips.put(playback.clip(), Math.clamp(playback.time(), 0.0, 1.0));
        return new ModelState(clips, Math.clamp(frame.pose().slide(), 0.0, 1.0), frame.parts(), frame.deviceOn());
    }

    boolean hasSameBones(@Nullable ModelState other) {
        return other != null && deviceOn == other.deviceOn && parts.equals(other.parts);
    }

    /**
     * ModelEngine clips have no way to jump to a time, but every tick adds speed * 0.05 seconds. This
     * is the speed that reaches the progress in 1 tick. It is negative when moving backwards.
     */
    static double speedTo(double progress, double length, double currentTime) {
        return (progress * length - currentTime) / SECONDS_PER_TICK;
    }
}

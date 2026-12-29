/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.Curve;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.Clip;
import org.jetbrains.annotations.Nullable;

/**
 * The motion of the newest shot. It starts from the pose that was rendered when the shot was fired, so
 * older shots don't have to be remembered.
 */
record ShotTrack(@Nullable Clip clip, long start, int ticks, boolean holdOpen, int flash, double fromKick,
                 double fromSlide, double fromTrigger) {

    boolean isActive(long tick) {
        return tick - start < ticks;
    }

    double progress(long tick) {
        return Math.clamp((double) (tick - start) / ticks, 0.0, 1.0);
    }

    private double fade(long tick) {
        double remaining = 1.0 - progress(tick);
        return remaining * remaining;
    }

    private double curve(String channel, long tick) {
        Curve curve = clip == null ? null : clip.channel(channel);
        return curve == null ? 0.0 : curve.at(progress(tick));
    }

    double kick(long tick, double kickPerShot, double maxKick) {
        if (!isActive(tick))
            return 0.0;
        // Recovery may go below zero
        return Math.clamp(fromKick * fade(tick) + kickPerShot * curve("kick", tick), -maxKick, maxKick);
    }

    double casing(long tick) {
        return isActive(tick) ? curve("casing", tick) : 0.0;
    }

    double trigger(long tick) {
        return isActive(tick) ? Math.max(fromTrigger * fade(tick), curve("trigger", tick)) : 0.0;
    }

    double slide(long tick) {
        if (!holdOpen)
            return Math.max(fromSlide * fade(tick), curve("slide", tick));

        // Once open, it stays open
        Curve curve = clip == null ? null : clip.channel("slide");
        double progress = progress(tick);
        double open = curve == null ? 0.0 : curve.maxUntil(progress);
        if (curve == null || curve.max() < 1.0)
            open = Math.max(open, progress);
        return Math.max(fromSlide, open);
    }

    int flash(long tick) {
        return tick == start ? flash : 0;
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.Curve;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.Clip;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.Range;
import org.jetbrains.annotations.Nullable;

/**
 * Plays 1 phase of a reload clip during the ticks for which the phase was scheduled. The pose from
 * before the phase fades out during its first ticks, since phases can be skipped, repeated or in any
 * order. After its last tick, the phase holds its final pose until it is replaced.
 */
final class ReloadTrack {

    private static final int BLEND_TICKS = 2;

    final @Nullable Clip clip;
    final ActionPhase phase;
    final long start;
    final int ticks;
    /**
     * The action was already open, so it stays open until the clip closes it.
     */
    final boolean actionHeld;
    /**
     * The magazine was already removed, so it stays out until the clip inserts it.
     */
    final boolean magHeld;
    /**
     * Whether the action stays open after a CLOSE phase. Normally it doesn't.
     */
    boolean openAfterClose;

    private final Range range;
    private final double reloadOffset;
    private final double slideOffset;
    private final double magOffset;

    ReloadTrack(@Nullable Clip clip, ActionPhase phase, long start, int ticks, boolean actionHeld, boolean magHeld,
                double fromReload, double fromSlide, double fromMag) {
        this.clip = clip;
        this.phase = phase;
        this.start = start;
        this.ticks = ticks;
        this.actionHeld = actionHeld;
        this.magHeld = magHeld;
        this.range = clip == null ? new Range(0.0, 0.0) : clip.phases().get(phase);
        this.reloadOffset = fromReload - baseReload(start);
        this.slideOffset = fromSlide - baseSlide(start);
        this.magOffset = fromMag - baseMag(start);
    }

    long end() {
        return start + ticks;
    }

    double reload(long tick) {
        return blend(baseReload(tick), reloadOffset, tick);
    }

    double slide(long tick) {
        return blend(baseSlide(tick), slideOffset, tick);
    }

    double mag(long tick) {
        return blend(baseMag(tick), magOffset, tick);
    }

    private double blend(double base, double offset, long tick) {
        double fade = 1.0 - Math.clamp((double) (tick - start) / Math.min(BLEND_TICKS, ticks), 0.0, 1.0);
        return Math.clamp(base + offset * fade, 0.0, 1.0);
    }

    private double progress(long tick) {
        return Math.clamp((double) (tick - start) / ticks, 0.0, 1.0);
    }

    /**
     * Returns the position in the whole clip.
     */
    double clipTime(long tick) {
        double progress = progress(tick);
        return range.from() * (1.0 - progress) + range.to() * progress;
    }

    private double baseReload(long tick) {
        if (clip == null)
            return 0.0;
        Curve curve = clip.channel("reload");
        double time = clipTime(tick);
        return curve == null ? time : curve.at(time);
    }

    private double baseSlide(long tick) {
        Curve curve = clip == null ? null : clip.channel("slide");
        boolean moves = curve != null && curve.max() > 0.0;
        if (actionHeld && !moves)
            return phase == ActionPhase.CLOSE ? 1.0 - progress(tick) : 1.0;
        return base(curve, actionHeld, tick);
    }

    private double baseMag(long tick) {
        return base(clip == null ? null : clip.channel("mag"), magHeld, tick);
    }

    private double base(@Nullable Curve curve, boolean held, long tick) {
        if (curve == null || curve.max() == 0.0)
            return held ? 1.0 : 0.0;
        double time = clipTime(tick);
        return held && time < curve.lastPeak() ? 1.0 : curve.at(time);
    }
}

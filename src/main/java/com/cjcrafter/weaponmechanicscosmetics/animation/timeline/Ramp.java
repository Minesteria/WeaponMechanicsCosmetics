/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

/**
 * Moves from one value to another. The result only depends on the tick, so skipped ticks don't matter.
 */
record Ramp(double from, double to, long start, int ticks) {

    static Ramp constant(double value) {
        return new Ramp(value, value, 0L, 0);
    }

    double progress(long tick) {
        return ticks <= 0 ? 1.0 : Math.clamp((double) (tick - start) / ticks, 0.0, 1.0);
    }

    double at(long tick) {
        return interpolate(progress(tick));
    }

    double interpolate(double progress) {
        // Exact at both ends
        return from * (1.0 - progress) + to * progress;
    }

    boolean isDone(long tick) {
        return from == to || progress(tick) >= 1.0;
    }
}

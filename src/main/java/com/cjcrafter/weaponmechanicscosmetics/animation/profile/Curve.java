/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * A piecewise linear curve. Times are 0..1 and never decrease, and values are 0..1, or -1..1 for kick.
 * Two points at the same time are a step.
 */
public final class Curve {

    private final double[] times;
    private final double[] values;

    Curve(@NotNull List<double[]> points) {
        times = points.stream().mapToDouble(point -> point[0]).toArray();
        values = points.stream().mapToDouble(point -> point[1]).toArray();
    }

    /**
     * Returns the value at the given time. Times outside the curve use its first or last point.
     */
    public double at(double time) {
        int i = times.length - 1;
        while (i >= 0 && time < times[i])
            i--;

        if (i < 0)
            return values[0];
        if (i == times.length - 1)
            return values[i];
        double progress = (time - times[i]) / (times[i + 1] - times[i]);
        return values[i] + (values[i + 1] - values[i]) * progress;
    }

    /**
     * Returns the largest value from the start of the curve until the given time.
     */
    public double maxUntil(double time) {
        double max = at(time);
        for (int i = 0; i < times.length && times[i] <= time; i++)
            max = Math.max(max, values[i]);
        return max;
    }

    /**
     * Returns the largest value of the whole curve.
     */
    public double max() {
        return maxUntil(1.0);
    }

    /**
     * Returns the last time where the curve is at its largest value.
     */
    public double lastPeak() {
        double max = max();
        int i = times.length - 1;
        while (values[i] < max)
            i--;
        return i == times.length - 1 ? 1.0 : times[i];
    }
}

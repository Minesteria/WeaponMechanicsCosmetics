/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import org.jetbrains.annotations.NotNull;

/**
 * A moment which triggers effects, like "shot" or "case_eject".
 *
 * @param name     The name of the cue.
 * @param tick     The first tick at or after its time.
 * @param sourceId The discharge id of the shot, or the sequence id of the reload.
 * @param time     The exact time in ticks. 40 ms after tick 10 is 10.8.
 */
public record Cue(@NotNull String name, long tick, long sourceId, double time) {

    public static final String SHOT = "shot";
    public static final String CASE_EJECT = "case_eject";
    public static final String MAG_OUT = "mag_out";
    public static final String MAG_SEAT = "mag_seat";
    public static final String SLIDE_CLOSE = "slide_close";

    public Cue(@NotNull String name, long tick, long sourceId) {
        this(name, tick, sourceId, tick);
    }

    /**
     * Returns how many ticks ago this cue was due. This is below 1 unless the server is lagging, so drop
     * flashes and sounds of 1 or more, but never drop a casing.
     */
    public double age(long now) {
        return Math.max(0.0, now - time);
    }
}

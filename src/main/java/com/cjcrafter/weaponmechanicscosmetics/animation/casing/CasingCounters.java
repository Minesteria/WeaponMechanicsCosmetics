/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.LongAdder;

/**
 * Counts what happened to casings since the server started.
 */
public final class CasingCounters {

    /**
     * @param culls    Casings that were not shown or removed early, because of the limits or the distance.
     * @param expiries Casings that reached their end, including those that left the loaded chunks.
     * @param active   How many casings exist now.
     * @param viewers  How many players see at least 1 casing now.
     */
    public record Snapshot(long spawns, long contacts, long sleeps, long culls, long expiries, long failures, int active, int viewers) {
    }

    final LongAdder spawns = new LongAdder();
    final LongAdder contacts = new LongAdder();
    final LongAdder sleeps = new LongAdder();
    final LongAdder culls = new LongAdder();
    final LongAdder expiries = new LongAdder();
    final LongAdder failures = new LongAdder();

    CasingCounters() {
    }

    @NotNull Snapshot snapshot(int active, int viewers) {
        return new Snapshot(spawns.sum(), contacts.sum(), sleeps.sum(), culls.sum(), expiries.sum(), failures.sum(), active, viewers);
    }
}

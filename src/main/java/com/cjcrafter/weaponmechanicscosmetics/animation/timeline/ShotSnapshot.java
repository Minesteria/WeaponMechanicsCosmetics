/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import org.jetbrains.annotations.Nullable;

/**
 * What was true when a shot was accepted.
 *
 * @param dischargeId  The unique id of the shot, used as {@link Cue#sourceId()}.
 * @param ads          Whether the shooter was aiming.
 * @param anchor       The ADS anchor of the weapon.
 * @param muzzle       The muzzle key, like "stock" or "suppressor". Null is the same as "stock".
 * @param empty        Whether this was the last round.
 * @param flashVariant The flash channel value, 1..3, or 0 for no flash.
 * @param optic        The optic key, which chooses the clip of an aimed shot. Null uses the sight that the
 *                     timeline is aiming with.
 */
public record ShotSnapshot(long dischargeId, boolean ads, @Nullable String anchor, @Nullable String muzzle,
                           boolean empty, int flashVariant, @Nullable String optic) {

    public ShotSnapshot {
        if (flashVariant < 0 || flashVariant > 3)
            throw new IllegalArgumentException("flashVariant must be 0..3, got " + flashVariant);
    }

    public ShotSnapshot(long dischargeId, boolean ads, @Nullable String anchor, @Nullable String muzzle,
                        boolean empty, int flashVariant) {
        this(dischargeId, ads, anchor, muzzle, empty, flashVariant, null);
    }
}

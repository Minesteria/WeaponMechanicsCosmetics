/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import org.jetbrains.annotations.Nullable;

/**
 * The continuous pose of 1 weapon at 1 tick. All doubles are 0..1, where 0 is the idle pose. Only kick
 * can also be negative.
 *
 * @param anchor     The ADS anchor of the sight being used. Only meaningful when aim is above 0.
 * @param aim        0 is hip, 1 is fully aimed.
 * @param kick       How much of the largest kick pose is used, -1..1. Negative while recovering too far.
 * @param slide      0 is closed, 1 is fully open. Also used by bolts.
 * @param trigger    1 is fully pulled.
 * @param mag        0 is seated, 1 is fully removed.
 * @param reloadClip The reload clip being shown, or null.
 * @param reload     The progress through the poses of the reload clip.
 * @param flash      0 is no flash, 1..3 are the flash variants.
 * @param casing     The progress of the casing in the item model, or 0 for no casing.
 */
public record PoseSample(@Nullable String anchor, double aim, double kick, double slide, double trigger, double mag,
                         @Nullable String reloadClip, double reload, int flash, double casing) {

    public PoseSample(@Nullable String anchor, double aim, double kick, double slide, double trigger, double mag,
                      @Nullable String reloadClip, double reload, int flash) {
        this(anchor, aim, kick, slide, trigger, mag, reloadClip, reload, flash, 0.0);
    }
}

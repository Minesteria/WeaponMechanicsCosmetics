/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import org.jetbrains.annotations.NotNull;

/**
 * The quantized values which are written to the visual item. Two equal frames look the same.
 *
 * <p>
 * The value of a channel which the {@link RuntimeMap} doesn't have is always 0.
 *
 * @param kick   The kick pose for third person. In first person, kick is a part of the body pose.
 * @param casing The step of the ejected casing which is a part of the item model.
 */
public record ChannelFrame(int body, int slide, int mag, int trigger, int flash, int kick, int casing) {

    /**
     * The static hip pose.
     */
    public static final ChannelFrame IDLE = new ChannelFrame(0, 0, 0, 0, 0);

    public ChannelFrame(int body, int slide, int mag, int trigger, int flash) {
        this(body, slide, mag, trigger, flash, 0, 0);
    }

    /**
     * Use this when casings are separate entities.
     */
    public @NotNull ChannelFrame withoutCasing() {
        return casing == 0 ? this : new ChannelFrame(body, slide, mag, trigger, flash, kick, 0);
    }
}

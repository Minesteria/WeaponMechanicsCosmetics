/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.UUID;

/**
 * An immutable snapshot of 1 animated weapon, which can be read on netty threads.
 *
 * @param slot     The index in the player's inventory (0-8, or 40 for the off hand), or -1 for other entities.
 * @param hideSupportHand Whether the model must not have a second hand, since that hand holds something else.
 * @param hiddenTo The viewers which see something else instead of the item. This set is concurrent.
 */
public record HandView(@NotNull String title, @NotNull WeaponAnimation animation, int slot, @NotNull ChannelFrame frame,
                       boolean deviceOn, boolean hideSupportHand, @NotNull Set<UUID> hiddenTo) {

    public static final int OFF_HAND_SLOT = 40;
}

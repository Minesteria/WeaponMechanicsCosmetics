/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.fx.DeviceType;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * Which parts are visible on a weapon, based on its attachments.
 */
public record WeaponParts(@NotNull String optic, @NotNull String muzzle, @NotNull String rail, @NotNull String magazine,
                          @NotNull String grip) {

    public static final String STOCK = "stock";
    public static final List<String> SLOTS = List.of("optic", "muzzle", "rail", "magazine", "grip");

    public static @NotNull WeaponParts of(@NotNull RuntimeMap map, @NotNull Collection<String> attachments) {
        return new WeaponParts(map.choice("optic", attachments), map.choice("muzzle", attachments), map.choice("rail", attachments),
            map.choice("magazine", attachments), map.choice("grip", attachments));
    }

    /**
     * The parts in the order of {@link #SLOTS}.
     */
    public @NotNull List<String> list() {
        return List.of(optic, muzzle, rail, magazine, grip);
    }

    /**
     * Whether the weapon has a light or laser that can be turned on.
     */
    public boolean hasDevice() {
        return !rail.equals(STOCK);
    }

    public @Nullable DeviceType device() {
        return DeviceType.guess(rail);
    }

    public @Nullable String anchor(@NotNull RuntimeMap map) {
        return map.opticAnchor(optic);
    }
}

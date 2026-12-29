/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * What the contact with a block sounds like.
 */
enum Surface {
    METAL, STONE, WOOD, SOFT;

    // Checked in this order. These are parts of the sounds that blocks make, like "block.cherry_wood.step"
    private static final List<String> HARD = List.of("mud_bricks", "packed_mud", "resin_bricks", "nether_bricks", "soul_stone", "coral_block", "sandstone");
    private static final List<String> SOFT_NAMES = List.of("wool", "grass", "gravel", "sand", "snow", "soul", "mud", "moss", "leaves", "leaf",
        "azalea", "crop", "honey", "slime", "sculk", "nylium", "wart", "root", "fungus", "vine", "candle", "sponge", "powder", "web",
        "froglight", "shroomlight", "resin", "spore", "flower", "lily", "berry", "cactus", "eyeblossom", "litter", "hay", "dried_ghast");
    private static final List<String> METAL_NAMES = List.of("metal", "iron", "copper", "netherite", "anvil", "chain", "lantern", "heavy_core", "vault", "spawner");
    private static final List<String> WOOD_NAMES = List.of("wood", "ladder", "bamboo", "scaffolding", "stem", "shelf", "sign");

    /**
     * @param sound The key of the step sound of the block, like "block.stone.step".
     */
    static @NotNull Surface of(@NotNull String sound) {
        if (contains(HARD, sound))
            return STONE;
        if (contains(METAL_NAMES, sound))
            return METAL;
        if (contains(SOFT_NAMES, sound))
            return SOFT;
        return contains(WOOD_NAMES, sound) ? WOOD : STONE;
    }

    private static boolean contains(List<String> names, String sound) {
        for (String name : names) {
            if (sound.contains(name))
                return true;
        }
        return false;
    }
}

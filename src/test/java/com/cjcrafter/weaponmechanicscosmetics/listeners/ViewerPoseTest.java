/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.listeners;

import com.cjcrafter.weaponmechanicscosmetics.listeners.ViewerPose.HandPose;
import org.junit.jupiter.api.Test;

import static com.cjcrafter.weaponmechanicscosmetics.listeners.ViewerPose.HandPose.*;
import static org.junit.jupiter.api.Assertions.*;

class ViewerPoseTest {

    private static int merge(int flags, HandPose mainHand, HandPose offHand) {
        return ViewerPose.merge((byte) flags, mainHand, offHand);
    }

    @Test
    void mergesHandFlags() {
        assertEquals(0b01, merge(0b00, ACTIVE, UNMANAGED));
        assertEquals(0b11, merge(0b00, UNMANAGED, ACTIVE));
        assertEquals(0b01, merge(0b11, ACTIVE, ACTIVE));
        assertEquals(0b00, merge(0b01, IDLE, UNMANAGED));
        assertEquals(0b01, merge(0b01, UNMANAGED, IDLE));
    }

    @Test
    void realItemUseInOtherHandWins() {
        assertEquals(0b11, merge(0b11, ACTIVE, UNMANAGED)); // shield in off-hand
        assertEquals(0b01, merge(0b00, ACTIVE, UNMANAGED)); // shield was lowered
    }

    @Test
    void neverChangesUnrelatedBits() {
        for (int flags = Byte.MIN_VALUE; flags <= Byte.MAX_VALUE; flags++) {
            for (HandPose main : HandPose.values()) {
                for (HandPose off : HandPose.values())
                    assertEquals(flags & ~0b11, merge(flags, main, off) & ~0b11);
            }
            assertEquals(flags, merge(flags, UNMANAGED, UNMANAGED));
        }
    }

    @Test
    void restartsWhenItemTypeChanges() {
        ViewerPose pose = new ViewerPose();
        pose.setHand(true, ACTIVE, "feather");
        assertArrayEquals(new byte[]{1}, pose.nextFlags());
        pose.setHand(true, ACTIVE, "feather");
        assertArrayEquals(new byte[0], pose.nextFlags());
        pose.setHand(true, ACTIVE, "crossbow");
        assertArrayEquals(new byte[]{0, 1}, pose.nextFlags());
    }
}

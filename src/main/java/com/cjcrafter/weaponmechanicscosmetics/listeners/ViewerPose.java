/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.listeners;

import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What one viewer currently sees one shooter do with their hands. An instance
 * is only used by the netty thread of its viewer, so it is never shared
 * between viewers.
 */
final class ViewerPose {

    /**
     * The index of <code>LivingEntity.DATA_LIVING_ENTITY_FLAGS</code>. Entity
     * defines indexes 0-7, and this is the first index of LivingEntity.
     */
    static final int FLAGS_INDEX = 8;
    static final int USING_ITEM = 0b001;
    static final int OFF_HAND = 0b010;

    enum HandPose {
        /** The hand has no weapon, or the weapon does not use poses. */
        UNMANAGED,
        /** The weapon uses poses, but currently has none. */
        IDLE,
        /** The weapon is shown in a pose. */
        ACTIVE
    }

    private HandPose mainHand = HandPose.UNMANAGED;
    private HandPose offHand = HandPose.UNMANAGED;
    private Object mainItemType;
    private Object offItemType;

    private byte serverFlags; // what the server thinks
    private byte shownFlags; // what the viewer was told
    private boolean restart;

    /**
     * Merges the server's flags with the poses. Bits that have nothing to do
     * with the hands (like the riptide spin attack) are always preserved.
     */
    static byte merge(byte serverFlags, @NotNull HandPose mainHand, @NotNull HandPose offHand) {
        int unrelated = serverFlags & ~(USING_ITEM | OFF_HAND);
        boolean using = (serverFlags & USING_ITEM) != 0;
        HandPose usedHand = (serverFlags & OFF_HAND) == 0 ? mainHand : offHand;

        // Really using some other item, like a shield in the off-hand
        if (using && usedHand == HandPose.UNMANAGED)
            return serverFlags;

        if (mainHand == HandPose.ACTIVE)
            return (byte) (unrelated | USING_ITEM);
        if (offHand == HandPose.ACTIVE)
            return (byte) (unrelated | USING_ITEM | OFF_HAND);

        // The weapon is configured to not have a pose, even when the server
        // says that it is being used
        return using ? (byte) (serverFlags & ~USING_ITEM) : serverFlags;
    }

    /**
     * Call when the viewer is told about a new item in the hand.
     *
     * @param itemType The type of the item that is shown to the viewer.
     */
    void setHand(boolean isMainHand, @NotNull HandPose pose, @Nullable Object itemType) {
        boolean sameItem = itemType == (isMainHand ? mainItemType : offItemType);
        if (isMainHand) {
            mainHand = pose;
            mainItemType = itemType;
        } else {
            offHand = pose;
            offItemType = itemType;
        }

        // The client stops using the item when the item type changes, and it
        // only starts again after the "using item" flag was turned off.
        if (!sameItem && pose == HandPose.ACTIVE)
            restart = true;
    }

    /**
     * Replaces the hand flags in the given metadata. The given list, and the
     * objects in it, are never modified.
     *
     * @return The new metadata, or null if there is nothing to change.
     */
    @Nullable List<EntityData<?>> onMetadata(@NotNull List<EntityData<?>> metadata) {
        for (int i = 0; i < metadata.size(); i++) {
            EntityData<?> data = metadata.get(i);
            if (data.getIndex() != FLAGS_INDEX || !(data.getValue() instanceof Byte flags))
                continue;

            serverFlags = flags;
            shownFlags = merge(serverFlags, mainHand, offHand);
            if (shownFlags == serverFlags)
                return null;

            List<EntityData<?>> copy = new ArrayList<>(metadata);
            copy.set(i, createFlags(shownFlags));
            return copy;
        }
        return null;
    }

    /**
     * Returns the flags which have to be sent (in order) to show the current
     * pose to the viewer.
     */
    byte[] nextFlags() {
        byte flags = merge(serverFlags, mainHand, offHand);
        boolean isRestart = restart && (flags & USING_ITEM) != 0 && (shownFlags & USING_ITEM) != 0;
        boolean isChanged = flags != shownFlags;
        restart = false;
        shownFlags = flags;

        if (isRestart)
            return new byte[]{(byte) (flags & ~USING_ITEM), flags};
        return isChanged ? new byte[]{flags} : new byte[0];
    }

    static @NotNull EntityData<?> createFlags(byte flags) {
        return new EntityData<>(FLAGS_INDEX, EntityDataTypes.BYTE, flags);
    }
}

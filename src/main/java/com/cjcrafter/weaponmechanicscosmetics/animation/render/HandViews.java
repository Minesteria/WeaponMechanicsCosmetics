/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The current {@link HandView} of every entity which holds an animated weapon.
 * Written by the scheduler of the entity, and read by netty threads.
 */
public final class HandViews {

    private record Key(int entityId, boolean mainHand) {
    }

    private final Map<Key, HandView> views = new ConcurrentHashMap<>();

    public @Nullable HandView get(int entityId, boolean mainHand) {
        return views.get(new Key(entityId, mainHand));
    }

    /**
     * Returns the view of the weapon in the given inventory slot.
     */
    public @Nullable HandView getBySlot(int entityId, int slot) {
        HandView view = get(entityId, slot != HandView.OFF_HAND_SLOT);
        return view != null && view.slot() == slot ? view : null;
    }

    /**
     * Removes the view, unless the hand already has another one.
     */
    void remove(int entityId, boolean mainHand, @NotNull HandView view) {
        views.computeIfPresent(new Key(entityId, mainHand), (ignore, current) -> current == view ? null : current);
    }

    void set(int entityId, boolean mainHand, @Nullable HandView view) {
        if (view == null)
            views.remove(new Key(entityId, mainHand));
        else
            views.put(new Key(entityId, mainHand), view);
    }
}

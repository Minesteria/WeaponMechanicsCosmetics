/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics;

import me.deecaad.core.compatibility.entity.FakeEntity;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fake entities which are removed by a delayed task. That task is cancelled
 * when the plugin reloads, in which case {@link #removeAll()} removes them.
 */
public final class TemporaryEntities {

    private static final Set<FakeEntity> ENTITIES = ConcurrentHashMap.newKeySet();

    private TemporaryEntities() {
    }

    public static void add(@NotNull FakeEntity entity) {
        ENTITIES.add(entity);
    }

    public static void remove(@NotNull FakeEntity entity) {
        if (ENTITIES.remove(entity))
            entity.remove();
    }

    public static void removeAll() {
        ENTITIES.forEach(TemporaryEntities::remove);
    }
}

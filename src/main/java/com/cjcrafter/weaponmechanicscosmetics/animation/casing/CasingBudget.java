/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/**
 * Keeps the number of casings below the limits. When there are too many, those which are the farthest away from
 * their viewers go first, and then the oldest. Safe to use from any thread.
 */
final class CasingBudget<T> {

    private final CasingLimits limits;
    private final ToDoubleFunction<T> distance;
    private final Map<UUID, Set<T>> byShooter = new HashMap<>();
    private final Map<UUID, Set<T>> byViewer = new HashMap<>();
    private final Map<T, UUID> shooters = new HashMap<>();
    private final Set<T> all = new LinkedHashSet<>();

    /**
     * @param distance The distance of a casing to its closest viewer.
     */
    CasingBudget(@NotNull CasingLimits limits, @NotNull ToDoubleFunction<T> distance) {
        this.limits = limits;
        this.distance = distance;
    }

    /**
     * Makes space for a new casing.
     *
     * @return The casings that have to be removed, or null if the new one is not allowed.
     */
    synchronized @Nullable List<T> add(@NotNull UUID shooter, @NotNull T casing) {
        if (limits.isDisabled())
            return null;

        double newDistance = distance.applyAsDouble(casing);
        List<T> removed = new ArrayList<>(2);
        Set<T> own = byShooter.getOrDefault(shooter, Set.of());
        if (own.size() >= limits.perShooter()) {
            T farthest = farthest(own, distance);
            if (distance.applyAsDouble(farthest) < newDistance)
                return null;
            removed.add(farthest);
        }
        if (all.size() - removed.size() >= limits.total()) {
            T farthest = farthest(all, distance);
            if (distance.applyAsDouble(farthest) < newDistance)
                return null;
            removed.add(farthest);
        }

        removed.forEach(this::remove);
        all.add(casing);
        shooters.put(casing, shooter);
        byShooter.computeIfAbsent(shooter, ignore -> new LinkedHashSet<>()).add(casing);
        return removed;
    }

    /**
     * Makes space for another casing on the screen of a player.
     *
     * @param distance The distance of casings to this player.
     * @return The casing to hide from the player, which is the new one if it is not allowed. Otherwise, null.
     */
    synchronized @Nullable T addViewer(@NotNull UUID viewer, @NotNull T casing, @NotNull ToDoubleFunction<T> distance) {
        if (!all.contains(casing))
            return casing;
        Set<T> seen = byViewer.computeIfAbsent(viewer, ignore -> new LinkedHashSet<>());
        T hidden = null;
        if (seen.size() >= limits.perViewer()) {
            hidden = farthest(seen, distance);
            if (distance.applyAsDouble(hidden) < distance.applyAsDouble(casing))
                return casing;
            seen.remove(hidden);
        }
        seen.add(casing);
        return hidden;
    }

    // The first one wins, which is the oldest
    private static <T> T farthest(Set<T> casings, ToDoubleFunction<T> distance) {
        T farthest = null;
        double max = Double.NEGATIVE_INFINITY;
        for (T casing : casings) {
            double current = distance.applyAsDouble(casing);
            if (farthest == null || current > max) {
                farthest = casing;
                max = current;
            }
        }
        return farthest;
    }

    synchronized void removeViewer(@NotNull UUID viewer, @NotNull T casing) {
        byViewer.computeIfPresent(viewer, (ignore, seen) -> {
            seen.remove(casing);
            return seen.isEmpty() ? null : seen;
        });
    }

    synchronized void remove(@NotNull T casing) {
        if (!all.remove(casing))
            return;
        byShooter.computeIfPresent(shooters.remove(casing), (ignore, own) -> {
            own.remove(casing);
            return own.isEmpty() ? null : own;
        });
        byViewer.values().removeIf(seen -> seen.remove(casing) && seen.isEmpty());
    }

    synchronized @NotNull List<T> getAll() {
        return List.copyOf(all);
    }

    synchronized @NotNull List<T> getSeenBy(@NotNull UUID viewer) {
        return List.copyOf(byViewer.getOrDefault(viewer, Set.of()));
    }

    synchronized int size() {
        return all.size();
    }

    synchronized int viewers() {
        return byViewer.size();
    }
}

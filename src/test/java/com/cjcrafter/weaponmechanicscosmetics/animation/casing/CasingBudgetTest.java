/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CasingBudgetTest {

    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    private final Map<String, Double> distances = new HashMap<>();

    private CasingBudget<String> create(int perShooter, int perViewer, int total) {
        return new CasingBudget<>(new CasingLimits(perShooter, perViewer, total), distances::get);
    }

    private List<String> add(CasingBudget<String> budget, UUID shooter, String name, double distance) {
        distances.put(name, distance);
        return budget.add(shooter, name);
    }

    @Test
    void farthestOfTheShooterGoesFirst() {
        CasingBudget<String> budget = create(2, 10, 10);
        add(budget, A, "near", 1);
        add(budget, A, "far", 9);
        add(budget, B, "other", 20);
        assertEquals(List.of("far"), add(budget, A, "new", 2));
        assertEquals(3, budget.size());
        assertNull(add(budget, A, "farther", 30), "the new one is the farthest");
        assertEquals(3, budget.size());
    }

    @Test
    void totalIsSharedByAll() {
        CasingBudget<String> budget = create(10, 10, 2);
        add(budget, A, "first", 5);
        add(budget, A, "second", 5);
        assertEquals(List.of("first"), add(budget, B, "third", 5), "the oldest of the same distance");
        assertEquals(2, budget.size());
        budget.remove("second");
        assertEquals(List.of(), add(budget, B, "fourth", 50));
    }

    @Test
    void viewersHaveTheirOwnLimit() {
        CasingBudget<String> budget = create(10, 1, 10);
        add(budget, A, "a", 5);
        add(budget, A, "b", 5);
        add(budget, A, "c", 5);
        assertNull(budget.addViewer(A, "a", ignore -> 5));
        assertNull(budget.addViewer(B, "a", ignore -> 5));
        assertEquals("a", budget.addViewer(A, "b", name -> name.equals("a") ? 7 : 3));
        assertEquals("c", budget.addViewer(A, "c", name -> name.equals("c") ? 7 : 3));
        assertEquals(List.of("b"), budget.getSeenBy(A));
        assertEquals(2, budget.viewers());

        budget.remove("b");
        budget.removeViewer(B, "a");
        assertEquals(0, budget.viewers());
        assertEquals("b", budget.addViewer(A, "b", ignore -> 0), "it is gone");
    }

    @Test
    void zeroAllowsNothing() {
        assertNull(add(create(0, 1, 1), A, "a", 1));
        assertNull(add(create(1, 0, 1), A, "a", 1));
        assertNull(add(create(1, 1, 0), A, "a", 1));
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.itemsadder;

import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.*;

class TemplateCacheTest {

    private final Map<String, String> items = new HashMap<>();
    private final List<String> warnings = new ArrayList<>();
    private final Queue<Runnable> mainThread = new ArrayDeque<>();
    private int lookups;

    private final TemplateCache cache = new TemplateCache(id -> {
        lookups++;
        if (!items.containsKey(id))
            throw new IllegalArgumentException("missing");
        return items.get(id);
    }, mainThread::add, warnings::add);

    private void runMainThread() {
        while (!mainThread.isEmpty())
            mainThread.poll().run();
    }

    @Test
    void waitsUntilItemsAdderHasLoaded() {
        assertNull(cache.get("a:gun"));
        runMainThread();
        assertEquals(0, lookups);
        assertEquals(List.of(), warnings);

        items.put("a:gun", "a:item/gun");
        cache.refresh();
        runMainThread();
        assertEquals("a:item/gun", cache.get("a:gun"));
    }

    @Test
    void onlyLooksUpOnTheMainThreadAndOnlyOnce() {
        items.put("a:gun", "a:item/gun");
        cache.refresh();
        runMainThread();

        assertNull(cache.get("a:gun"));
        assertNull(cache.get("a:gun"));
        assertEquals(0, lookups);
        runMainThread();
        assertEquals("a:item/gun", cache.get("a:gun"));
        assertEquals(1, lookups);
    }

    @Test
    void laterLoadsReplaceTheModel() {
        items.put("a:gun", "a:old");
        cache.get("a:gun");
        cache.refresh();
        runMainThread();

        items.put("a:gun", "a:new");
        cache.refresh();
        assertEquals("a:old", cache.get("a:gun"));
        runMainThread();
        assertEquals("a:new", cache.get("a:gun"));

        items.clear();
        cache.refresh();
        runMainThread();
        assertNull(cache.get("a:gun"));
    }

    @Test
    void refreshNowDoesNotWait() {
        items.put("a:gun", "a:item/gun");
        cache.get("a:gun");
        cache.refreshNow();
        assertEquals("a:item/gun", cache.get("a:gun"));
        assertTrue(mainThread.isEmpty());
    }

    @Test
    void missingIdsWarnOnce() {
        cache.get("a:gun");
        for (int i = 0; i < 3; i++) {
            cache.refresh();
            runMainThread();
            assertNull(cache.get("a:gun"));
        }
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("'a:gun'"), warnings.getFirst());
    }

    @Test
    void closedCacheDoesNothing() {
        cache.get("a:gun");
        cache.refresh();
        cache.close();
        runMainThread();
        cache.refresh();
        cache.get("a:other");
        assertEquals(0, lookups);
        assertTrue(mainThread.isEmpty());
    }

    @Test
    void vanillaItemModelsAreNotUsed() {
        assertEquals("guns:g19", ItemsAdderBridge.requireOwnModel(Key.key("guns:g19")));
        assertThrows(IllegalArgumentException.class, () -> ItemsAdderBridge.requireOwnModel(Key.key("minecraft:paper")));
        assertThrows(IllegalArgumentException.class, () -> ItemsAdderBridge.requireOwnModel(null));
    }
}

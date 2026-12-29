/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.itemsadder;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Remembers the item models of templates. Reading is thread safe and never waits: a new id is looked
 * up on the main thread, and has no item model until then.
 */
public final class TemplateCache {

    @FunctionalInterface
    public interface Resolver {

        /**
         * @throws IllegalArgumentException When the template cannot be used. The message is shown to the user.
         */
        @NotNull String itemModel(@NotNull String id);
    }

    private final Resolver resolver;
    private final Executor mainThread;
    private final Consumer<String> warnings;

    private final Set<String> requested = ConcurrentHashMap.newKeySet();
    private final Map<String, String> itemModels = new ConcurrentHashMap<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private volatile boolean isLoaded;
    private volatile boolean isClosed;

    public TemplateCache(@NotNull Resolver resolver, @NotNull Executor mainThread, @NotNull Consumer<String> warnings) {
        this.resolver = resolver;
        this.mainThread = mainThread;
        this.warnings = warnings;
    }

    /**
     * Returns the item model, or null to keep the normal model.
     */
    public @Nullable String get(@NotNull String id) {
        if (requested.add(id) && isLoaded && !isClosed)
            mainThread.execute(() -> resolve(id));
        return itemModels.get(id);
    }

    /**
     * Call each time ItemsAdder has (re)loaded its items. The old item models are used until the new ones are known.
     */
    public void refresh() {
        if (!isClosed)
            mainThread.execute(this::refreshNow);
    }

    /**
     * The same as {@link #refresh()}, for when this is already the main thread.
     */
    public void refreshNow() {
        isLoaded = true;
        requested.forEach(this::resolve);
    }

    public void close() {
        isClosed = true;
    }

    private void resolve(String id) {
        if (isClosed)
            return;

        try {
            itemModels.put(id, resolver.itemModel(id));
            warned.remove(id);
        } catch (RuntimeException | LinkageError ex) {
            itemModels.remove(id);
            if (warned.add(id)) {
                String reason = ex instanceof IllegalArgumentException ? ex.getMessage() : ex.toString();
                warnings.accept("Cannot use the Items_Adder_Template '" + id + "', so the normal model is used: " + reason);
            }
        }
    }
}

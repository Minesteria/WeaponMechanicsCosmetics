/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.render.ObserverBackend;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Shows 1 weapon to the observers of its shooter. A viewer keeps the held item until ModelEngine
 * shows them the model, and gets it back when the model is gone for any reason.
 *
 * <p>
 * Runs on the scheduler of the shooter. The lock is only needed since ModelEngine can stop on
 * another thread.
 */
final class ModelView implements ObserverBackend.View {

    /**
     * How long ModelEngine can take to show the model to a viewer before we give up.
     */
    static final int SHOW_TIMEOUT_TICKS = 60;

    interface Shooter {

        /**
         * Returns where the held item is, or null when that is not known in the current pose.
         */
        @Nullable ModelProvider.Placement placement(@NotNull ItemConsumable.Animation armPose);

        /**
         * Returns the players that currently see the shooter from the outside, and can see models.
         */
        @NotNull Collection<Player> observers();
    }

    private static final class Viewer {

        private final Player player;
        private int waitedTicks;
        private boolean isItemHidden;

        private Viewer(Player player) {
            this.player = player;
        }
    }

    private final ModelProvider provider;
    private final RigOptions options;
    private final Player owner;
    private final Shooter shooter;
    private final ObserverBackend.HeldItem heldItem;
    private final BiConsumer<String, Throwable> onFailure;
    private final Runnable onClose;

    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private ModelState state;
    private ItemConsumable.Animation armPose;
    private ModelProvider.Model model;
    private World world; // of the model
    private boolean isStopped; // closed or failed

    ModelView(@NotNull ModelProvider provider, @NotNull RigOptions options, @NotNull Player owner, @NotNull Shooter shooter, @NotNull ObserverBackend.HeldItem heldItem,
              @NotNull BiConsumer<String, Throwable> onFailure, @NotNull Runnable onClose) {
        this.provider = provider;
        this.options = options;
        this.owner = owner;
        this.shooter = shooter;
        this.heldItem = heldItem;
        this.onFailure = onFailure;
        this.onClose = onClose;
    }

    @Override
    public synchronized void show(@NotNull ObserverBackend.Frame frame) {
        state = ModelState.of(frame);
        armPose = frame.armPose();
    }

    synchronized void tick() {
        if (isStopped || state == null)
            return;

        try {
            update();
        } catch (RuntimeException | LinkageError ex) {
            fail("ModelEngine failed to show the model '" + options.model() + "'", ex);
        }
    }

    private void update() {
        ModelProvider.Placement placement = provider.isReady() ? shooter.placement(armPose) : null;
        if (placement == null) {
            suspend();
            return;
        }

        if (model != null && placement.location().getWorld() != world)
            suspend();

        Collection<Player> observers = shooter.observers();
        if (model == null) {
            if (observers.isEmpty())
                return;
            if (!provider.hasModel(options.model())) {
                fail("ModelEngine has no model '" + options.model() + "'", null);
                return;
            }
            model = provider.spawn(options, owner, placement, state);
            world = placement.location().getWorld();
        }

        if (!model.isAlive()) {
            fail("ModelEngine stopped the model '" + options.model() + "'", null);
            return;
        }

        model.update(placement, state);
        updateViewers(observers);
    }

    private void updateViewers(Collection<Player> observers) {
        Map<UUID, Player> current = new HashMap<>();
        observers.forEach(player -> current.put(player.getUniqueId(), player));

        for (Viewer viewer : new ArrayList<>(viewers.values())) {
            // A player who joined again is another object, with a client that has seen nothing yet
            UUID uuid = viewer.player.getUniqueId();
            if (current.get(uuid) != viewer.player) {
                viewers.remove(uuid);
                restore(viewer);
                model.setViewer(viewer.player, false);
            }
        }

        for (Player player : current.values()) {
            Viewer viewer = viewers.get(player.getUniqueId());
            if (viewer == null) {
                viewer = new Viewer(player);
                viewers.put(player.getUniqueId(), viewer);
                model.setViewer(player, true);
            }

            if (model.isShownTo(player)) {
                viewer.waitedTicks = 0;
                if (!viewer.isItemHidden) {
                    viewer.isItemHidden = true;
                    heldItem.hide(player);
                }
            } else {
                restore(viewer);
                if (++viewer.waitedTicks > SHOW_TIMEOUT_TICKS) {
                    fail("ModelEngine did not show the model '" + options.model() + "' in time", null);
                    return;
                }
            }
        }
    }

    private void restore(Viewer viewer) {
        if (viewer.isItemHidden) {
            viewer.isItemHidden = false;
            heldItem.restore(viewer.player);
        }
    }

    /**
     * Goes back to the held item. The next ticks try to show the model again.
     */
    synchronized void suspend() {
        removeModel();
        viewers.values().forEach(this::restore);
        viewers.clear();
    }

    private void removeModel() {
        ModelProvider.Model old = model;
        model = null;
        world = null;
        try {
            if (old != null)
                old.remove();
        } catch (RuntimeException | LinkageError ex) {
            isStopped = true;
            onFailure.accept("ModelEngine failed to remove the model '" + options.model() + "'", ex);
        }
    }

    private void fail(String message, @Nullable Throwable ex) {
        isStopped = true;
        suspend();
        onFailure.accept(message + ", so the held item is used instead", ex);
    }

    /**
     * The caller gives every held item back after this. Doing it here as well would make the caller
     * think that nothing was hidden.
     */
    @Override
    public synchronized void close() {
        isStopped = true;
        removeModel();
        viewers.clear();
        onClose.run();
    }
}

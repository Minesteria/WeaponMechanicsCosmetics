/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.render.ObserverBackend;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Each viewer must see exactly 1 of the held item and the model, on every way in and out.
 */
class ModelViewTest {

    private static final RigOptions OPTIONS = new RigOptions("g19", 1.0, new RigOptions.Vec(0, 0, 0), new RigOptions.Vec(0, 0, 0), List.of(), Map.of(), Set.of());

    private final FakeProvider provider = new FakeProvider();
    private final Set<Player> observers = new HashSet<>();
    private final Set<Player> hidden = new HashSet<>();
    private final List<String> failures = new ArrayList<>();
    // Locations only have a weak reference to their world
    private World world = world();
    private ModelProvider.Placement hand = new ModelProvider.Placement(new Location(world, 0, 0, 0), new Quaternionf());
    private final Player owner = player(UUID.randomUUID());
    private int closed;

    private final ModelView view = new ModelView(provider, OPTIONS, owner, new ModelView.Shooter() {
        @Override
        public ModelProvider.Placement placement(@NotNull ItemConsumable.Animation armPose) {
            return hand;
        }

        @Override
        public @NotNull Collection<Player> observers() {
            return List.copyOf(observers);
        }
    }, new ObserverBackend.HeldItem() {
        @Override
        public void hide(@NotNull Player viewer) {
            assertTrue(hidden.add(viewer), "hidden twice");
            assertTrue(provider.model.shown.contains(viewer), "hidden before the model was shown");
        }

        @Override
        public void restore(@NotNull Player viewer) {
            assertTrue(hidden.remove(viewer), "restored without being hidden");
        }
    }, (message, ex) -> failures.add(message), () -> closed++);

    private final Player viewer = player(UUID.randomUUID());

    private void start() {
        observers.add(viewer);
        view.show(ModelStateTest.frame(0.0));
        view.tick();
        provider.model.shown.addAll(provider.model.viewers);
        System.gc();
        view.tick();
        assertEquals(Set.of(viewer), hidden);
    }

    @Test
    void waitsForTheFirstFrameAndForObservers() {
        observers.add(viewer);
        view.tick();
        assertEquals(0, provider.spawned);
        observers.clear();
        view.show(ModelStateTest.frame(0.0));
        view.tick();
        assertEquals(0, provider.spawned);
    }

    @Test
    void itemStaysUntilTheModelIsShown() {
        observers.add(viewer);
        view.show(ModelStateTest.frame(0.0));
        view.tick();
        view.tick();
        assertEquals(Set.of(viewer), provider.model.viewers);
        assertEquals(Set.of(), hidden);

        provider.model.shown.add(viewer);
        view.tick();
        assertEquals(Set.of(viewer), hidden);
    }

    @Test
    void observersComeAndGo() {
        start();
        Player other = player(UUID.randomUUID());
        observers.add(other);
        view.tick();
        assertEquals(Set.of(viewer), hidden);
        provider.model.shown.add(other);
        view.tick();
        assertEquals(Set.of(viewer, other), hidden);

        observers.remove(viewer);
        view.tick();
        assertEquals(Set.of(other), hidden);
        assertEquals(Set.of(other), provider.model.viewers);
    }

    @Test
    void joiningAgainStartsOver() {
        start();
        Player again = player(viewer.getUniqueId());
        observers.clear();
        observers.add(again);
        view.tick();
        assertEquals(Set.of(), hidden);
        assertEquals(1, provider.model.viewers.size());
        assertSame(again, provider.model.viewers.iterator().next());
    }

    @Test
    void modelThatStopsBeingShownGivesTheItemBack() {
        start();
        provider.model.shown.clear();
        view.tick();
        assertEquals(Set.of(), hidden);
        provider.model.shown.add(viewer);
        view.tick();
        assertEquals(Set.of(viewer), hidden);
    }

    @Test
    void closingLeavesTheItemsToTheCaller() {
        start();
        view.close();
        assertTrue(provider.model.isRemoved);
        assertEquals(Set.of(viewer), hidden, "the caller has to know who to restore");
        assertEquals(1, closed);
        view.tick();
        assertEquals(1, provider.spawned);
    }

    @Test
    void closingTwiceIsSafe() {
        start();
        view.close();
        view.close();
        view.tick();
        assertEquals(1, provider.spawned);
        assertEquals(List.of(), failures);
    }

    @Test
    void unsupportedPoseIsTemporary() {
        start();
        ModelProvider.Placement old = hand;
        hand = null;
        view.tick();
        assertTrue(provider.model.isRemoved);
        assertEquals(Set.of(), hidden);
        hand = old;
        view.tick();
        assertEquals(2, provider.spawned);
    }

    @Test
    void worldChangeSpawnsANewModel() {
        start();
        FakeModel old = provider.model;
        World oldWorld = world;
        world = world();
        hand = new ModelProvider.Placement(new Location(world, 0, 0, 0), new Quaternionf());
        view.tick();
        assertTrue(old.isRemoved);
        assertEquals(Set.of(), hidden);
        assertEquals(2, provider.spawned);
        assertNotSame(oldWorld, world);
    }

    @Test
    void modelEngineReload() {
        start();
        provider.isReady = false;
        view.suspend(); // what the event does
        assertEquals(Set.of(), hidden);
        view.tick();
        assertEquals(1, provider.spawned);
        provider.isReady = true;
        view.tick();
        assertEquals(2, provider.spawned);
        assertEquals(List.of(), failures);
    }

    @Test
    void failuresRestoreAndNeverRetry() {
        List<Runnable> breakers = List.of(
            () -> provider.model.isAlive = false,
            () -> provider.model.throwOnUpdate = true,
            () -> {
                provider.model.throwOnUpdate = true;
                provider.model.throwOnRemove = true;
            });
        for (Runnable breaker : breakers) {
            ModelViewTest test = new ModelViewTest();
            test.start();
            // The breakers use the provider of this instance
            provider.model = test.provider.model;
            breaker.run();
            test.view.tick();
            assertEquals(Set.of(), test.hidden);
            assertFalse(test.failures.isEmpty());
            test.view.tick();
            assertEquals(1, test.provider.spawned);
        }
    }

    @Test
    void givesUpWhenTheModelNeverShows() {
        observers.add(viewer);
        view.show(ModelStateTest.frame(0.0));
        for (int i = 0; i <= ModelView.SHOW_TIMEOUT_TICKS; i++)
            view.tick();
        assertEquals(1, failures.size());
        assertTrue(provider.model.isRemoved);
    }

    @Test
    void missingModelFails() {
        provider.hasModel = false;
        observers.add(viewer);
        view.show(ModelStateTest.frame(0.0));
        view.tick();
        view.tick();
        assertEquals(1, failures.size());
        assertEquals(0, provider.spawned);
    }

    static World world() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (self, method, args) -> identity(self, method.getName(), args));
    }

    private static Player player(UUID uuid) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
            (self, method, args) -> method.getName().equals("getUniqueId") ? uuid : identity(self, method.getName(), args));
    }

    private static Object identity(Object self, String method, Object[] args) {
        return switch (method) {
            case "equals" -> self == args[0];
            case "hashCode" -> System.identityHashCode(self);
            case "toString" -> "proxy";
            default -> throw new UnsupportedOperationException(method);
        };
    }

    private static final class FakeProvider implements ModelProvider {
        private boolean isReady = true;
        private boolean hasModel = true;
        private FakeModel model;
        private int spawned;

        @Override
        public void start(@NotNull Runnable onUnavailable) {
        }

        @Override
        public boolean isReady() {
            return isReady;
        }

        @Override
        public boolean hasModel(@NotNull String id) {
            return hasModel;
        }

        @Override
        public @NotNull Model spawn(@NotNull RigOptions options, @NotNull Player owner, @NotNull Placement placement, @NotNull ModelState state) {
            spawned++;
            return model = new FakeModel();
        }
    }

    private static final class FakeModel implements ModelProvider.Model {
        private final Set<Player> viewers = new HashSet<>();
        private final Set<Player> shown = new HashSet<>();
        private boolean isAlive = true;
        private boolean isRemoved;
        private boolean throwOnUpdate;
        private boolean throwOnRemove;

        @Override
        public void setViewer(@NotNull Player viewer, boolean isViewer) {
            if (isViewer) {
                viewers.add(viewer);
            } else {
                viewers.remove(viewer);
                shown.remove(viewer);
            }
        }

        @Override
        public boolean isShownTo(@NotNull Player viewer) {
            return shown.contains(viewer);
        }

        @Override
        public void update(@NotNull ModelProvider.Placement placement, @NotNull ModelState state) {
            if (throwOnUpdate)
                throw new IllegalStateException("update");
        }

        @Override
        public boolean isAlive() {
            return isAlive;
        }

        @Override
        public void remove() {
            isRemoved = true;
            if (throwOnRemove)
                throw new IllegalStateException("remove");
        }
    }
}

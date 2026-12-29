/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.foliascheduler.bukkit.BukkitRegionScheduler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Runs real ticks with the real clock and the scheduler that is used on Paper. A busy computer makes the ticks
 * late, so everything is compared with the time that really passed.
 */
class TickRateTest {

    private static final class Task {
        final Runnable runnable;
        long nextTick;
        boolean isCancelled;

        Task(Runnable runnable, long nextTick) {
            this.runnable = runnable;
            this.nextTick = nextTick;
        }
    }

    private final List<Task> tasks = new ArrayList<>();
    private final List<Long> times = new ArrayList<>(); // everything that the casings read from the clock
    private final List<Vector3d> positions = new ArrayList<>();
    private long tick;

    private BukkitScheduler createScheduler() {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTaskTimer(any(Plugin.class), any(Runnable.class), anyLong(), anyLong())).thenAnswer(call -> {
            assertEquals(1L, call.<Long>getArgument(3));
            Task task = new Task(call.getArgument(1), tick + call.<Long>getArgument(2));
            tasks.add(task);
            BukkitTask handle = mock(BukkitTask.class);
            doAnswer(ignore -> task.isCancelled = true).when(handle).cancel();
            return handle;
        });
        return scheduler;
    }

    private CasingHost createHost(BukkitRegionScheduler scheduler, TestSpace space) {
        return new CasingHost() {
            @Override
            public boolean isSupported() {
                return true;
            }

            @Override
            public CasingDisplay createDisplay(Location location, ItemStack item, Quaterniond rotation, double scale) {
                positions.add(new Vector3d(location.getX(), location.getY(), location.getZ()));
                CasingDisplay display = mock(CasingDisplay.class);
                doAnswer(call -> positions.add(call.getArgument(0))).when(display).move(any(), anyInt());
                return display;
            }

            @Override
            public CasingSpace getSpace(World world) {
                return space;
            }

            @Override
            public Surface getSurface(World world, Box box) {
                return Surface.SOFT;
            }

            @Override
            public Runnable repeat(World world, int chunkX, int chunkZ, Runnable task) {
                return scheduler.runAtFixedRate(task, 1L, 1L)::cancel;
            }

            @Override
            public void register(Listener listener) {
            }

            @Override
            public void warn(String message, Throwable error) {
                fail(message, error);
            }
        };
    }

    @ParameterizedTest
    @ValueSource(ints = {20, 40, 80})
    void casingsMoveInRealTime(int rate) throws Exception {
        BukkitScheduler scheduler = createScheduler();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            fall(rate);
        }
    }

    private void fall(int rate) throws Exception {
        World world = mock(World.class);
        when(world.getUID()).thenReturn(new UUID(0, 0));
        Location start = new Location(world, 0.5, 2.6, 0.5, 180f, 0f);
        Player shooter = mock(Player.class);
        when(shooter.getUniqueId()).thenReturn(new UUID(0, 1));
        when(shooter.getWorld()).thenReturn(world);
        when(shooter.getLocation()).thenReturn(start);
        when(shooter.getEyeLocation()).thenReturn(start);
        when(shooter.getTrackedBy()).thenReturn(Set.of());
        when(shooter.isOnline()).thenReturn(true);

        CasingPhysics physics = new CasingPhysics(0.019, 19.5, 0.4, 6.0, 0.6, 0.35, 0.4, 0.6, 6, 5000.0, 2000.0);
        CasingConfig config = new CasingConfig(null, CasingMotionTest.createG19(), physics, CasingSounds.SILENT, 24);
        CasingHost host = createHost(new BukkitRegionScheduler(mock(Plugin.class)), new TestSpace().floor(1));
        Casings casings = new Casings(host, () -> {
            times.add(System.nanoTime());
            return times.getLast();
        });
        casings.enable(CasingLimits.DEFAULT);

        long period = 1_000_000_000L / rate;
        long next = System.nanoTime();
        assertTrue(casings.release(new CasingRelease(1, "Gun", shooter, start, start, new Vector(), 0), config));
        long landed = 0;
        while (landed == 0) {
            next += period;
            while (System.nanoTime() < next)
                Thread.sleep(1);
            tick++;
            for (Task task : List.copyOf(tasks)) {
                if (!task.isCancelled && task.nextTick <= tick) {
                    task.nextTick = tick + 1;
                    task.runnable.run();
                }
            }
            if (positions.getLast().y < 1.06)
                landed = times.getLast();
            assertTrue(tick < 200);
        }

        // The same steps as in the clock, without any scheduler
        CasingBody body = new CasingBody(CasingMotionTest.createG19(), physics, new Vector3d(0.5, 2.6, 0.5), Casings.getRotation(start), new Vector3d(), new Vector3d(0.5, 2.6, 0.5));
        double simulated = 0;
        for (int i = 1; i < times.size(); i++) {
            double step = Math.min(200.0, (times.get(i) - times.get(i - 1)) / 1.0e6);
            body.advance(step, new TestSpace().floor(1), contact -> {
            });
            simulated += step;
        }
        assertEquals(0.0, body.position().distance(positions.getLast()), 1.0e-3);
        double millis = (landed - times.getFirst()) / 1.0e6;
        System.out.printf("RATE %d: %d ticks, landed after %.0f ms, simulated %.0f ms, fixed steps would have used %d ms%n", rate, tick, millis, simulated, tick * 50);
        assertTrue(simulated > 440, "the fall takes 461 ms, but was " + simulated);
    }
}

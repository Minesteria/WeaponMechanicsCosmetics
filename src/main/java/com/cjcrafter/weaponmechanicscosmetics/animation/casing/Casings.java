/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingBody.Contact;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingBody.State;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingSounds.Sound;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * Shows the casings of shots. They are only visual, so nothing here can change the shot.
 *
 * <p>
 * Casings are moved by 1 task for each chunk that has some, on the thread that owns the chunk.
 */
public final class Casings implements Listener {

    private static final long TICK_NANOS = 50_000_000L;
    private static final long MIN_TICK_NANOS = 10_000_000L;
    private static final double MAX_STEP_MILLIS = 200.0;
    private static final long MAX_DISPLAY_TICKS = 4L;
    private static final int CULL_INTERVAL = 10;
    private static final double CULL_MARGIN = 4.0; // so nothing disappears at the border
    private static final double MAX_INHERITED_SPEED = 80.0;
    private static final int REMEMBERED_SHOTS = 1024;

    private record ChunkKey(UUID world, int x, int z) {
    }

    private static final class Batch {
        final World world;
        final Queue<Casing> added = new ConcurrentLinkedQueue<>();
        final List<Casing> casings = new ArrayList<>(); // only used by the task
        Runnable cancel;

        Batch(World world) {
            this.world = world;
        }
    }

    private final CasingHost host;
    private final LongSupplier clock;
    private final CasingCounters counters = new CasingCounters();
    private final Map<ChunkKey, Batch> batches = new ConcurrentHashMap<>();
    private final Set<Long> shots = new LinkedHashSet<>(); // guarded by itself
    private final AtomicBoolean hasWarned = new AtomicBoolean();
    private final AtomicBoolean hasWarnedViewer = new AtomicBoolean();
    private volatile CasingBudget<Casing> budget = createBudget(CasingLimits.DEFAULT);
    private volatile boolean isActive;

    public Casings() {
        this(new ServerHost(), System::nanoTime);
    }

    Casings(@NotNull CasingHost host, @NotNull LongSupplier clock) {
        this.host = host;
        this.clock = clock;
    }

    private static CasingBudget<Casing> createBudget(CasingLimits limits) {
        return new CasingBudget<>(limits, Casing::getDistance);
    }

    /**
     * Call on the main thread, after the configs were loaded and the old listeners were unregistered.
     */
    public void enable(@NotNull CasingLimits limits) {
        shutdown();
        if (limits.isDisabled() || !host.isSupported())
            return;
        budget = createBudget(limits);
        host.register(this);
        isActive = true;
    }

    /**
     * Removes every casing. Call this before the plugin reloads, and when it is disabled.
     */
    public void shutdown() {
        isActive = false;
        HandlerList.unregisterAll(this);
        for (Casing casing : budget.getAll())
            remove(casing);
        for (ChunkKey key : batches.keySet()) {
            batches.computeIfPresent(key, (ignore, batch) -> {
                batch.cancel.run();
                return null;
            });
        }
        synchronized (shots) {
            shots.clear();
        }
        hasWarned.set(false);
        hasWarnedViewer.set(false);
    }

    /**
     * Whether the weapon has casings here, so the item must not show its own.
     */
    public boolean isSimulated(@Nullable CasingConfig config) {
        return config != null && isActive;
    }

    public @NotNull CasingCounters.Snapshot counters() {
        CasingBudget<Casing> budget = this.budget;
        return counters.snapshot(budget.size(), budget.viewers());
    }

    /**
     * Shows the casing of a shot. Call this on the scheduler of the shooter. Never throws an exception.
     *
     * @return Whether anybody sees the casing.
     */
    public boolean release(@NotNull CasingRelease release, @NotNull CasingConfig config) {
        if (!isSimulated(config) || !remember(release.shotId()))
            return false;

        Casing casing = null;
        try {
            casing = create(release, config);
            return casing != null && add(casing, release);
        } catch (Exception | LinkageError ex) {
            fail(casing, ex);
            return false;
        }
    }

    private boolean remember(long shotId) {
        synchronized (shots) {
            if (!shots.add(shotId))
                return false;
            if (shots.size() > REMEMBERED_SHOTS)
                shots.remove(shots.iterator().next());
            return true;
        }
    }

    private void fail(@Nullable Casing casing, Throwable error) {
        counters.failures.increment();
        if (casing != null) {
            try {
                remove(casing);
            } catch (Exception | LinkageError ex) {
                error.addSuppressed(ex);
            }
        }
        // It would probably happen again for each shot
        if (hasWarned.compareAndSet(false, true))
            host.warn("Could not show a casing. The shots are not affected. This is only logged once", error);
    }

    /**
     * A problem with 1 viewer or 1 display, which must not affect the others.
     */
    private void failViewer(Throwable error) {
        counters.failures.increment();
        if (hasWarnedViewer.compareAndSet(false, true))
            host.warn("Could not update a casing for a player. Others are not affected. This is only logged once", error);
    }

    private @Nullable Casing create(CasingRelease release, CasingConfig config) {
        LivingEntity shooter = release.shooter();
        World world = release.observer().getWorld();
        if (world == null || shooter.getWorld() != world)
            return null;

        // The shooter is the closest to the casing, so the others get another starting point instead
        Location start = release.owner() == null ? release.observer() : release.owner();
        Vector3d port = toVector(start);
        Vector3d offset = toVector(release.observer()).sub(port);
        Vector motion = release.inheritedVelocity();
        Vector3d inherited = new Vector3d(motion.getX(), motion.getY(), motion.getZ());
        if (!port.isFinite() || !offset.isFinite() || !inherited.isFinite())
            return null;
        if (inherited.length() > MAX_INHERITED_SPEED)
            inherited.normalize(MAX_INHERITED_SPEED);

        CasingBody body = new CasingBody(config.motion(), config.physics(), port, getRotation(start), inherited, toVector(shooter.getEyeLocation()));
        Casing casing = new Casing(world, config, body, offset);
        casing.lastTick = clock.getAsLong();
        return casing;
    }

    private boolean add(Casing casing, CasingRelease release) {
        LivingEntity shooter = release.shooter();
        Player owner = release.owner() != null && shooter instanceof Player player ? player : null;
        List<Player> viewers = new ArrayList<>();
        if (owner != null)
            viewers.add(owner);
        for (Player viewer : shooter.getTrackedBy()) {
            if (viewer != shooter)
                viewers.add(viewer);
        }

        double closest = Double.POSITIVE_INFINITY;
        for (Iterator<Player> iterator = viewers.iterator(); iterator.hasNext(); ) {
            double distance = casing.getDistance(iterator.next().getLocation());
            if (distance > casing.config.viewDistance())
                iterator.remove();
            else
                closest = Math.min(closest, distance);
        }
        casing.setDistance(closest);

        CasingBudget<Casing> budget = this.budget;
        List<Casing> removed = viewers.isEmpty() ? null : budget.add(shooter.getUniqueId(), casing);
        if (removed == null) {
            counters.culls.increment();
            return false;
        }
        for (Casing old : removed)
            cull(old);

        // Show it after the first movement, since there may be a wall next to the ejection port
        CasingSpace space = host.getSpace(casing.world);
        synchronized (casing) {
            advance(casing, Math.clamp(release.ageMillis(), 0.0, CasingRelease.MAX_AGE_MILLIS), space, viewers);
            if (casing.body().state() == State.EXPIRED) {
                counters.expiries.increment();
                remove(casing);
                return false;
            }
        }

        for (Player viewer : viewers) {
            Location location = viewer.getLocation(); // only once, since the budget compares all casings of the viewer
            Casing hidden = budget.addViewer(viewer.getUniqueId(), casing, other -> other.getDistance(location));
            if (hidden == casing)
                continue;
            if (hidden != null)
                hide(hidden, viewer);
            synchronized (casing) {
                if (casing.isRemoved)
                    return false;
                try {
                    casing.show(host, space, viewer, viewer == owner);
                } catch (Exception | LinkageError ex) {
                    budget.removeViewer(viewer.getUniqueId(), casing);
                    failViewer(ex);
                }
            }
        }
        synchronized (casing) {
            if (casing.getViewers().isEmpty()) {
                cull(casing);
                return false;
            }
        }

        counters.spawns.increment();
        schedule(casing);
        if (!isActive) { // disabled by another thread
            remove(casing);
            return false;
        }
        return true;
    }

    private static int getChunk(double coordinate) {
        return BlockSpace.floor(coordinate) >> 4;
    }

    private void schedule(Casing casing) {
        Vector3d position = casing.getPosition();
        ChunkKey key = new ChunkKey(casing.world.getUID(), getChunk(position.x), getChunk(position.z));
        batches.compute(key, (ignore, batch) -> {
            if (batch == null) {
                Batch created = new Batch(casing.world);
                created.cancel = host.repeat(casing.world, key.x(), key.z(), () -> tick(key, created));
                batch = created;
            }
            batch.added.add(casing);
            return batch;
        });
    }

    private void tick(ChunkKey key, Batch batch) {
        for (Casing added = batch.added.poll(); added != null; added = batch.added.poll())
            batch.casings.add(added);

        long now = clock.getAsLong();
        CasingSpace space = host.getSpace(batch.world);
        List<Casing> moved = new ArrayList<>();
        batch.casings.removeIf(casing -> {
            try {
                if (!tick(casing, space, now))
                    return true;
                Vector3d position = casing.getPosition();
                if (getChunk(position.x) == key.x() && getChunk(position.z) == key.z())
                    return false;
                moved.add(casing);
            } catch (Exception | LinkageError ex) {
                fail(casing, ex);
            }
            return true;
        });
        for (Casing casing : moved) {
            try {
                schedule(casing);
            } catch (Exception | LinkageError ex) {
                fail(casing, ex);
            }
        }

        if (batch.casings.isEmpty()) {
            batches.computeIfPresent(key, (ignore, current) -> {
                if (current != batch || !batch.added.isEmpty())
                    return current;
                batch.cancel.run();
                return null;
            });
        }
    }

    /**
     * @return false if the casing is gone.
     */
    private boolean tick(Casing casing, CasingSpace space, long now) {
        synchronized (casing) {
            if (casing.isRemoved)
                return false;

            // The task of another chunk may have moved it in this tick already
            long elapsed = now - casing.lastTick;
            if (elapsed < MIN_TICK_NANOS)
                return true;
            casing.lastTick = now;

            if (++casing.ticks % CULL_INTERVAL == 0 && !updateViewers(casing) || casing.getViewers().isEmpty()) {
                cull(casing);
                return false;
            }
            advance(casing, Math.min(elapsed / 1.0e6, MAX_STEP_MILLIS), space, casing.getViewers());
            if (casing.body().state() == State.EXPIRED) {
                counters.expiries.increment();
                remove(casing);
                return false;
            }
            // Clients follow slower tick rates, but never tick faster than usual
            double clientTick = Math.max(TICK_NANOS, 1.0e9 / host.getTickRate());
            int ticks = (int) Math.clamp(Math.round(elapsed / clientTick), 1L, MAX_DISPLAY_TICKS);
            casing.update(ticks, space, this::failViewer);
            return true;
        }
    }

    private void advance(Casing casing, double millis, CasingSpace space, List<Player> viewers) {
        int sleeps = casing.body().sleeps();
        casing.advance(millis, space, contact -> {
            counters.contacts.increment();
            playSound(casing, contact, viewers);
        });
        counters.sleeps.add(casing.body().sleeps() - sleeps);
    }

    private void playSound(Casing casing, Contact contact, List<Player> viewers) {
        CasingSounds sounds = casing.config.sounds();
        double age = casing.body().age();
        if (!sounds.isAudible(contact.speed(), age - casing.lastSound))
            return;
        Sound sound = sounds.get(host.getSurface(casing.world, contact.box()));
        if (sound == null)
            return;

        casing.lastSound = age;
        Vector3d position = casing.body().position();
        Location location = new Location(casing.world, position.x, position.y, position.z);
        double noise = sounds.pitchNoise() == 0.0 ? 0.0 : ThreadLocalRandom.current().nextDouble(-sounds.pitchNoise(), sounds.pitchNoise());
        float pitch = (float) Math.clamp(sound.pitch() + noise, 0.5, 2.0);
        for (Player viewer : viewers) {
            try {
                if (casing.getDistance(viewer.getLocation()) <= sounds.distance())
                    viewer.playSound(location, sound.key(), SoundCategory.PLAYERS, sound.volume(), pitch);
            } catch (Exception | LinkageError ex) {
                failViewer(ex);
            }
        }
    }

    /**
     * Hides the casing from players who are too far away.
     *
     * @return false if nobody is left.
     */
    private boolean updateViewers(Casing casing) {
        double closest = Double.POSITIVE_INFINITY;
        for (Player viewer : casing.getViewers()) {
            if (!viewer.isOnline()) {
                forget(casing, viewer);
                continue;
            }
            double distance = casing.getDistance(viewer.getLocation());
            if (distance > casing.config.viewDistance() + CULL_MARGIN)
                hide(casing, viewer);
            else
                closest = Math.min(closest, distance);
        }
        casing.setDistance(closest);
        return closest != Double.POSITIVE_INFINITY;
    }

    // The budget never waits for a casing, so it is safe to use it while holding the lock of one

    private void hide(Casing casing, Player viewer) {
        budget.removeViewer(viewer.getUniqueId(), casing);
        synchronized (casing) {
            try {
                casing.hide(viewer);
            } catch (Exception | LinkageError ex) {
                failViewer(ex); // like a viewer who is in the region of another thread. The display is removed later
            }
        }
    }

    private void forget(Casing casing, Player viewer) {
        budget.removeViewer(viewer.getUniqueId(), casing);
        synchronized (casing) {
            casing.forget(viewer);
        }
    }

    private void cull(Casing casing) {
        counters.culls.increment();
        remove(casing);
    }

    private void remove(Casing casing) {
        budget.remove(casing);
        synchronized (casing) {
            if (!casing.isRemoved)
                casing.remove(this::failViewer);
        }
    }

    // ----- Events -----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        // The connection may be closed already, although the player is still online
        for (Casing casing : budget.getSeenBy(event.getPlayer().getUniqueId()))
            forget(casing, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangeWorld(@NotNull PlayerChangedWorldEvent event) {
        for (Casing casing : budget.getSeenBy(event.getPlayer().getUniqueId()))
            hide(casing, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUnload(@NotNull WorldUnloadEvent event) {
        removeAll(event.getWorld());
    }

    void removeAll(@NotNull World world) {
        for (Casing casing : budget.getAll()) {
            if (casing.world == world)
                remove(casing);
        }
    }

    // ----- Locations -----

    private static Vector3d toVector(Location location) {
        return new Vector3d(location.getX(), location.getY(), location.getZ());
    }

    /**
     * Returns the rotation from the axes of a weapon (x right, y up, z backward) to the world.
     */
    static @NotNull Quaterniond getRotation(@NotNull Location location) {
        double yaw = Math.toRadians(location.getYaw());
        double pitch = Math.toRadians(location.getPitch());
        Vector3d right = new Vector3d(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        Vector3d forward = new Vector3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vector3d up = new Vector3d(right).cross(forward);
        return new Quaterniond().setFromNormalized(new Matrix3d(right, up, forward.negate(new Vector3d())));
    }
}

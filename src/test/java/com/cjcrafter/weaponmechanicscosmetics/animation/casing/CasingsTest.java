/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.bukkit.util.VoxelShape;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Plays shots with a fake server, and looks at what each player sees.
 */
class CasingsTest {

    private interface Method {
        Object call(Object[] args);
    }

    /**
     * Methods that are not expected fail the test, like everything that loads a chunk or changes the world.
     */
    @SuppressWarnings("unchecked")
    private static <T> T mock(Class<T> type, Map<String, Method> methods) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> type.getSimpleName();
            default -> {
                Method implementation = methods.get(method.getName());
                if (implementation == null)
                    throw new AssertionError("Unexpected call of " + method);
                yield implementation.call(args);
            }
        });
    }

    private static final class TestPlayer {
        final UUID uuid = UUID.randomUUID();
        Location location;
        boolean isOnline = true;
        boolean isUnreachable; // disconnected, or in the region of another thread
        int locationReads;
        Set<Player> trackedBy = new LinkedHashSet<>();
        List<String> sounds = new ArrayList<>();
        Player player;

        TestPlayer(World world, double x) {
            location = new Location(world, x, 1, 0);
            Map<String, Method> methods = new HashMap<>();
            methods.put("getUniqueId", args -> uuid);
            methods.put("getLocation", args -> {
                locationReads++;
                return location.clone();
            });
            methods.put("getEyeLocation", args -> location.clone().add(0, 1.62, 0));
            methods.put("getWorld", args -> location.getWorld());
            methods.put("isOnline", args -> isOnline);
            methods.put("getTrackedBy", args -> trackedBy);
            methods.put("playSound", args -> {
                if (isUnreachable)
                    throw new IllegalStateException("unreachable");
                sounds.add((String) args[1]);
                return null;
            });
            player = mock(Player.class, methods);
        }
    }

    private final class TestDisplay implements CasingDisplay {
        final Set<Player> viewers = new LinkedHashSet<>();
        final Vector3d start;
        final double startScale;
        Vector3d position;
        double scale;
        int moves;
        int lastTicks;
        boolean isMoveBroken;

        TestDisplay(Location location, double scale) {
            this.start = new Vector3d(location.getX(), location.getY(), location.getZ());
            this.position = start;
            this.startScale = scale;
            this.scale = scale;
            displays.add(this);
        }

        @Override
        public void show(Player viewer) {
            checkReachable(viewer);
            assertTrue(viewers.add(viewer), "already sees it");
        }

        @Override
        public void hide(Player viewer) {
            checkReachable(viewer);
            assertTrue(viewers.remove(viewer), "never saw it");
        }

        private void checkReachable(Player viewer) {
            for (TestPlayer player : List.of(shooter, friend, other)) {
                if (player.player == viewer && player.isUnreachable)
                    throw new IllegalStateException("unreachable");
            }
        }

        @Override
        public void move(Vector3d position, int ticks) {
            if (isMoveBroken)
                throw new IllegalStateException();
            lastTicks = ticks;
            this.position = position;
            moves++;
        }

        @Override
        public void transform(Quaterniond rotation, double scale, int ticks) {
            this.scale = scale;
            moves++;
        }

        @Override
        public void remove() {
            viewers.clear();
        }
    }

    private final List<TestDisplay> displays = new ArrayList<>();
    private final Map<String, Runnable> tasks = new HashMap<>();
    private final TestSpace space = new TestSpace().floor(1);
    private final UUID worldId = UUID.randomUUID();
    private final World world = mock(World.class, Map.of("getUID", args -> worldId));
    private final World nether = mock(World.class, Map.of("getUID", args -> worldId));
    private final TestPlayer shooter = new TestPlayer(world, 0);
    private final TestPlayer friend = new TestPlayer(world, 5);
    private final TestPlayer other = new TestPlayer(world, -5);
    private Surface surface = Surface.STONE;
    private boolean isSupported = true;
    private boolean isBroken;
    private int warnings;
    private float tickRate = 20f;
    private long now;
    private long shots;

    private final CasingHost host = new CasingHost() {
        @Override
        public boolean isSupported() {
            return isSupported;
        }

        @Override
        public CasingDisplay createDisplay(Location location, ItemStack item, Quaterniond rotation, double scale) {
            if (isBroken)
                throw new UnsupportedOperationException();
            return new TestDisplay(location, scale);
        }

        @Override
        public CasingSpace getSpace(World world) {
            return space;
        }

        @Override
        public Surface getSurface(World world, Box box) {
            return surface;
        }

        @Override
        public Runnable repeat(World world, int chunkX, int chunkZ, Runnable task) {
            String key = chunkX + "," + chunkZ;
            assertNull(tasks.put(key, task), "2 tasks for the same chunk");
            return () -> tasks.remove(key);
        }

        @Override
        public float getTickRate() {
            return tickRate;
        }

        @Override
        public void register(Listener listener) {
        }

        @Override
        public void warn(String message, Throwable error) {
            warnings++;
        }
    };
    private final Casings casings = new Casings(host, () -> now);
    private CasingConfig config = createConfig(CasingPhysics.DEFAULT);

    private static CasingConfig createConfig(CasingPhysics physics) {
        return new CasingConfig(null, CasingMotionTest.createG19(), physics, new CasingSounds(CasingSounds.DEFAULTS, 0.8, 150, 10, 0.1), 24);
    }

    @BeforeEach
    void setup() {
        shooter.trackedBy.add(friend.player);
        casings.enable(CasingLimits.DEFAULT);
    }

    private CasingRelease createRelease(long id) {
        Location eye = shooter.player.getEyeLocation();
        return new CasingRelease(id, "Gun", shooter.player, eye.clone().add(0.1, -0.1, 0.4), eye.clone().add(0.4, -0.3, 0.3), new Vector(), 10);
    }

    private boolean shoot() {
        return casings.release(createRelease(++shots), config);
    }

    private void tick(int ticks) {
        for (int i = 0; i < ticks; i++) {
            now += 50_000_000;
            List.copyOf(tasks.values()).forEach(Runnable::run);
        }
    }

    private void assertNothingLeft() {
        assertTrue(tasks.isEmpty(), "tasks: " + tasks.keySet());
        assertTrue(displays.stream().allMatch(display -> display.viewers.isEmpty()));
        assertEquals(0, casings.counters().active());
        assertEquals(0, casings.counters().viewers());
    }

    @Test
    void everybodySeesOneCasing() {
        assertTrue(shoot());
        assertEquals(2, displays.size());
        TestDisplay own = displays.get(0);
        TestDisplay other = displays.get(1);
        assertEquals(Set.of(shooter.player), own.viewers);
        assertEquals(Set.of(friend.player), other.viewers);
        assertEquals(1, casings.counters().active(), "both are the same casing");

        // Both start at their own weapon, and end at the same place
        assertEquals(new Vector3d(0.3, -0.2, -0.1).length(), own.start.distance(other.start), 0.01);
        assertTrue(own.startScale > 0.6 && other.startScale == 0.46875);
        tick(4);
        assertEquals(0.0, own.position.distance(other.position), 1e-9);
        assertEquals(0.46875, own.scale, 1e-9);
        assertFalse(casings.release(createRelease(shots), config), "1 casing for each shot");
        assertEquals(1, casings.counters().spawns());
    }

    @Test
    void restsAndDisappears() {
        shoot();
        tick(60);
        assertEquals(1, casings.counters().sleeps());
        int moves = displays.getFirst().moves;
        tick(5);
        assertEquals(moves, displays.getFirst().moves, "only changes are sent");
        tick(60);
        assertEquals(1, casings.counters().expiries());
        assertTrue(casings.counters().contacts() >= 2);
        assertNothingLeft();
    }

    @Test
    void soundsHaveACooldownAndSoftGroundIsSilent() {
        config = new CasingConfig(null, CasingMotion.BUILT_IN, CasingPhysics.DEFAULT, new CasingSounds(CasingSounds.DEFAULTS, 0.8, 100_000, 10, 0), 24);
        shoot();
        tick(100);
        assertEquals(List.of("minecraft:block.chain.hit"), shooter.sounds);
        assertEquals(1, friend.sounds.size());

        surface = Surface.SOFT;
        config = createConfig(CasingPhysics.DEFAULT);
        shoot();
        tick(100);
        assertEquals(1, shooter.sounds.size());
    }

    @Test
    void capsAreNeverExceeded() {
        casings.enable(new CasingLimits(10, 4, 6));
        for (int i = 0; i < 50; i++) {
            shoot();
            tick(1);
            assertTrue(casings.counters().active() <= 6);
            for (TestPlayer viewer : List.of(shooter, friend))
                assertTrue(displays.stream().filter(display -> display.viewers.contains(viewer.player)).count() <= 4);
        }
        assertTrue(casings.counters().culls() > 0);
        tick(130);
        assertNothingLeft();
    }

    @Test
    void playersWhoLeaveDontSeeIt() {
        shoot();
        friend.location.setWorld(nether);
        casings.onChangeWorld(new PlayerChangedWorldEvent(friend.player, world));
        assertEquals(Set.of(), displays.get(1).viewers);
        assertEquals(Set.of(shooter.player), displays.get(0).viewers);

        // Without an event, like on a crash
        shooter.isOnline = false;
        tick(11);
        assertEquals(1, casings.counters().culls());
        assertNothingLeft();
    }

    @Test
    void farPlayersDontSeeIt() {
        friend.location.setX(30);
        shoot();
        assertEquals(1, displays.size());
        shooter.location.setX(-100);
        tick(11);
        assertNothingLeft();
        shooter.location.setX(0);

        friend.location.setX(20);
        CasingRelease npc = new CasingRelease(++shots, "Gun", (LivingEntity) shooter.player, null, shooter.player.getEyeLocation(), new Vector(), 10);
        assertTrue(casings.release(npc, config));
        assertEquals(Set.of(friend.player), displays.getLast().viewers);
    }

    @Test
    void shutdownRemovesEverything() {
        shoot();
        shoot();
        tick(3);
        casings.shutdown();
        assertNothingLeft();
        assertFalse(casings.isSimulated(config));
        assertFalse(shoot());

        casings.enable(CasingLimits.DEFAULT);
        assertTrue(casings.isSimulated(config));
        assertFalse(casings.isSimulated(null));
        assertTrue(shoot());
        casings.removeAll(world);
        tick(1);
        assertNothingLeft();
    }

    @Test
    void casingsMoveToTheTaskOfTheirChunk() {
        shooter.location.setX(15);
        space.isLoaded = chunkX -> true;
        CasingRelease fast = new CasingRelease(++shots, "Gun", shooter.player, new Location(world, 15.5, 3, 0.5), new Location(world, 15.5, 3, 0.5), new Vector(10, 0, 0), 0);
        assertTrue(casings.release(fast, config));
        assertEquals(Set.of("0,0"), tasks.keySet());
        tick(3);
        assertEquals(Set.of("1,0"), tasks.keySet());
    }

    @Test
    void unloadedChunksEndIt() {
        space.isLoaded = chunkX -> false;
        assertFalse(shoot());
        assertEquals(1, casings.counters().expiries());
        assertNothingLeft();
    }

    @Test
    void failuresStayHere() {
        isBroken = true;
        assertFalse(shoot());
        assertFalse(shoot());
        assertEquals(4, casings.counters().failures(), "each viewer");
        assertEquals(1, warnings);
        assertNothingLeft();

        isSupported = false;
        casings.enable(CasingLimits.DEFAULT);
        assertFalse(casings.isSimulated(config));
    }

    @Test
    void slowServersCatchUp() {
        shoot();
        now += 100_000_000;
        List.copyOf(tasks.values()).forEach(Runnable::run);
        Vector3d late = displays.getFirst().position;
        shoot();
        tick(2);
        assertEquals(0.0, late.distance(displays.get(2).position), 1e-9);
    }

    @Test
    void quittingNeverAffectsOthers() {
        shooter.trackedBy.add(other.player);
        shoot();
        tick(1);
        friend.isUnreachable = true; // the connection is closed, but the player is still online during the event
        casings.onQuit(new PlayerQuitEvent(friend.player, (net.kyori.adventure.text.Component) null, PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(0, casings.counters().failures());
        assertEquals(0, warnings);
        assertEquals(1, casings.counters().active());
        assertEquals(2, casings.counters().viewers());

        int moves = displays.get(1).moves;
        tick(1);
        assertTrue(displays.get(1).moves > moves, "the other observer still sees it");
        assertTrue(displays.get(1).viewers.contains(other.player));
    }

    @Test
    void unreachableViewersNeverAffectOthers() {
        shooter.trackedBy.add(other.player);
        shoot();
        tick(1);

        // Folia may deny access to a player who is in the region of another thread now
        friend.isUnreachable = true;
        friend.location.setX(500);
        casings.onChangeWorld(new PlayerChangedWorldEvent(friend.player, world));
        assertEquals(1, casings.counters().failures());
        assertEquals(1, casings.counters().active());
        other.isUnreachable = true;
        other.location.setX(-500);
        tick(10);
        assertEquals(2, casings.counters().failures());
        assertEquals(Set.of(shooter.player), displays.getFirst().viewers);
        assertEquals(1, warnings);
        tick(130);
        assertNothingLeft();

        // Neither showing nor playing sounds
        friend.location.setX(5);
        other.location.setX(-5);
        other.isUnreachable = false;
        shooter.sounds.clear();
        assertTrue(shoot());
        assertEquals(Set.of(other.player), displays.getLast().viewers);
        other.isUnreachable = true;
        tick(40);
        assertFalse(shooter.sounds.isEmpty());
        assertEquals(1, casings.counters().active());
    }

    @Test
    void brokenDisplaysNeverAffectOthers() {
        shoot();
        displays.get(1).isMoveBroken = true;
        tick(3);
        assertEquals(1, casings.counters().active());
        assertTrue(displays.get(0).moves > 0);
        assertEquals(1, warnings);
    }

    private Vector3d getPositionAfter(int steps, long nanos) {
        shoot();
        for (int i = 0; i < steps; i++) {
            now += nanos;
            List.copyOf(tasks.values()).forEach(Runnable::run);
        }
        return displays.get(displays.size() - 2).position;
    }

    @Test
    void speedDoesNotDependOnTheTickRate() {
        Vector3d expected = getPositionAfter(7, 50_000_000);
        assertEquals(0.0, expected.distance(getPositionAfter(5, 70_000_000)), 0.01, "a slow server");
        assertEquals(1, displays.get(displays.size() - 2).lastTicks);
        assertEquals(0.0, expected.distance(getPositionAfter(14, 25_000_000)), 0.01, "/tick rate 40");
        assertEquals(1, displays.get(displays.size() - 2).lastTicks);
        assertEquals(0.0, expected.distance(getPositionAfter(2, 175_000_000)), 0.01);
        assertEquals(4, displays.get(displays.size() - 2).lastTicks);

        // Nothing jumps after the server was frozen
        assertEquals(0.0, getPositionAfter(1, 200_000_000).distance(getPositionAfter(1, 5_000_000_000L)), 1e-9);
    }

    @Test
    void interpolationFollowsTheTicksOfTheClient() {
        tickRate = 10f;
        getPositionAfter(2, 100_000_000);
        assertEquals(1, displays.get(displays.size() - 2).lastTicks, "client ticks take 100 ms too");
        tickRate = 40f;
        getPositionAfter(2, 100_000_000);
        assertEquals(2, displays.get(displays.size() - 2).lastTicks, "client ticks still take 50 ms");
    }

    @Test
    void observersNeverSeeItInsideOfWalls() {
        // The weapon of the body model reaches into the wall next to the shooter
        double wall = 0.5;
        for (int y = 1; y < 5; y++) {
            for (int z = -3; z < 4; z++)
                space.part(0, y, z, wall, 0, 0, 1, 1, 1);
        }
        Location owner = new Location(world, 0.2, 2.5, 0, 180, 0);
        Location observer = new Location(world, 0.7, 2.3, 0, 180, 0);
        assertTrue(casings.release(new CasingRelease(++shots, "Gun", shooter.player, owner, observer, new Vector(), 0), config));
        TestDisplay seen = displays.getLast();
        double limit = wall - CasingPhysics.DEFAULT.radius();
        assertTrue(seen.start.x <= limit && seen.start.x > 0.4, "starts at " + seen.start);
        for (int i = 0; i < 20; i++) {
            tick(1);
            assertTrue(seen.position.x <= limit, "tick " + i + ": " + seen.position);
        }
    }

    @Test
    void locationsAreReadOncePerShot() {
        casings.enable(new CasingLimits(64, 16, 256));
        for (int i = 0; i < 16; i++)
            shoot();
        friend.locationReads = 0;
        shoot();
        assertTrue(friend.locationReads <= 2, "reads: " + friend.locationReads);
    }

    @Test
    void rotationFollowsTheView() {
        Location location = new Location(null, 0, 0, 0, 30, 50);
        Quaterniond rotation = Casings.getRotation(location);
        Vector direction = location.getDirection();
        assertEquals(0.0, rotation.transform(new Vector3d(0, 0, -1)).distance(direction.getX(), direction.getY(), direction.getZ()), 1e-6);
        assertTrue(rotation.transform(new Vector3d(0, 1, 0)).y > 0);

        // Looking to the south, the right side is in the west
        assertEquals(0.0, Casings.getRotation(new Location(null, 0, 0, 0, 0, 0)).transform(new Vector3d(1, 0, 0)).distance(-1, 0, 0), 1e-9);
    }

    @Test
    void worldsNeverLoadChunks() {
        List<BoundingBox> shape = List.of(new BoundingBox(0, 0, 0, 1, 0.5, 1));
        Block slab = mock(Block.class, Map.of("getCollisionShape", args -> mock(VoxelShape.class, Map.of("getBoundingBoxes", ignore -> shape))));
        World loaded = mock(World.class, Map.of("getMinHeight", args -> -64, "getMaxHeight", args -> 320,
            "isChunkLoaded", args -> (int) args[0] == 0, "getBlockAt", args -> {
                assertEquals(0, (int) args[0] >> 4);
                return slab;
            }));

        WorldSpace space = new WorldSpace(loaded, (x, z) -> true);
        assertEquals(List.of(new Box(3, 5, 4, 3, 5, 4, 4, 5.5, 5)), space.read(3, 5, 4));
        assertNull(space.read(16, 5, 4));
        assertFalse(space.isFluid(17, 5, 4));
        assertEquals(List.of(), space.read(3, 320, 4));
        assertEquals(List.of(), space.read(3, -65, 4));
        assertNull(space.read(3, -66, 4));

        // The chunk belongs to another thread, so it must not even be asked whether it is loaded
        World other = mock(World.class, Map.of("getMinHeight", args -> -64, "getMaxHeight", args -> 320));
        assertNull(new WorldSpace(other, (x, z) -> false).read(3, 5, 4));
    }
}

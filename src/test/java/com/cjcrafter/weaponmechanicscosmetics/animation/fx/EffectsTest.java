/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingRelease;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.Casings;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.HandPoint;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.Point;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.Vec;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.TestWeapons;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponParts;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ShotSnapshot;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EffectsTest {

    private static final Point POINT = new Point(new Vec(0, 0, 0), new Vec(0.3, -0.2, 0.8), Map.of("ads_stock", new Vec(0, -0.1, 0.9)), new Vec(0.4, -0.4, 1.0));

    private static RuntimeMap map; // without a pivot

    @BeforeAll
    static void loadMap() throws Exception {
        map = TestWeapons.loadMap();
    }

    private static void assertLocation(double x, double y, double z, Location actual) {
        assertEquals(x, actual.getX(), 1.0e-5);
        assertEquals(y, actual.getY(), 1.0e-5);
        assertEquals(z, actual.getZ(), 1.0e-5);
    }

    @Test
    void ownerPointFollowsTheHead() {
        // Yaw 0 looks at +z, so right is -x
        Location south = new Location(null, 10, 64, 20, 0f, 0f);
        assertLocation(9.7, 63.8, 20.8, HeldPoint.owner(south, POINT, 0.0, "ads_stock", false, 1.0));
        assertLocation(10.3, 63.8, 20.8, HeldPoint.owner(south, POINT, 0.0, "ads_stock", true, 1.0));
        assertLocation(10.0, 63.9, 20.9, HeldPoint.owner(south, POINT, 1.0, "ads_stock", false, 1.0));
        assertLocation(9.7, 63.8, 20.8, HeldPoint.owner(south, POINT, 1.0, "unknown", false, 1.0));

        // Halfway aimed
        assertLocation(9.85, 63.85, 20.85, HeldPoint.owner(south, POINT, 0.5, "ads_stock", false, 1.0));

        // Yaw -90 looks at +x, so right is +z
        assertLocation(10.8, 63.8, 20.3, HeldPoint.owner(new Location(null, 10, 64, 20, -90f, 0f), POINT, 0.0, null, false, 1.0));

        // Looking straight down, so up is forwards
        assertLocation(9.7, 63.2, 19.8, HeldPoint.owner(new Location(null, 10, 64, 20, 0f, 90f), POINT, 0.0, null, false, 1.0));
        assertLocation(10, 64, 20, south);

        // With a zoom of 2, the world is drawn larger than the hand
        double scale = HeldPoint.fovScale(70, 2);
        assertEquals(1.0, HeldPoint.fovScale(70, 1), 1.0e-9);
        assertTrue(scale > 0.4 && scale < 0.5);
        assertLocation(10 - 0.3 * scale, 64 - 0.2 * scale, 20.8, HeldPoint.owner(south, POINT, 0.0, null, false, scale));
    }

    @Test
    void leftHandUsesItsOwnPoint() {
        // The ejection port stays on the right of the weapon, so this is not always mirrored
        Vec vec = new Vec(0.1, 0, 0.5);
        Point point = new Point(vec, vec, Map.of("ads_stock", vec), vec, new HandPoint(new Vec(-0.6, 0, 0.5), Map.of("ads_stock", vec), new Vec(-0.7, 0, 0.5)));
        Location eye = new Location(null, 0, 0, 0, 0f, 0f);
        assertLocation(0.6, 0, 0.5, HeldPoint.owner(eye, point, 0.0, "ads_stock", true, 1.0));
        assertLocation(-0.1, 0, 0.5, HeldPoint.owner(eye, point, 1.0, "ads_stock", true, 1.0));
        assertLocation(0.7, 0, 0.5, HeldPoint.observer(eye, 0f, map, point, true, false));
    }

    @Test
    void observerPointFollowsTheBody() {
        Location eye = new Location(null, 0, 0, 0, 120f, -60f);
        assertLocation(-0.4, -0.4, 1.0, HeldPoint.observer(eye, 0f, map, POINT, false, false));
        assertLocation(0.4, -0.4, 1.0, HeldPoint.observer(eye, 0f, map, POINT, true, false));
    }

    @Test
    void muzzlesLimitEffects() {
        MuzzleOptions loud = new MuzzleOptions(true, 1.0, 50, 50);
        assertEquals(new MuzzleOptions(false, 0.0, 1, 0), MuzzleEffect.limit(MuzzleType.SUPPRESSOR, loud));
        MuzzleOptions hider = MuzzleEffect.limit(MuzzleType.FLASH_HIDER, loud);
        assertEquals(0, hider.sparks());
        assertTrue(hider.flashScale() <= 1.0 && hider.smoke() < MuzzleEffect.MAX_PARTICLES);
        assertEquals(1.0, MuzzleEffect.limit(MuzzleType.FLASH_HIDER, new MuzzleOptions(true, 3.0, 0, 0)).flashScale(), "never larger than its model");
        assertEquals(MuzzleEffect.MAX_PARTICLES, MuzzleEffect.limit(MuzzleType.STOCK, loud).smoke());

        for (long id = 0; id < 10; id++) {
            assertEquals(0, MuzzleEffect.flashVariant(MuzzleType.SUPPRESSOR, loud, id));
            assertEquals(3, MuzzleEffect.flashVariant(MuzzleType.FLASH_HIDER, hider, id));
            int variant = MuzzleEffect.flashVariant(MuzzleType.STOCK, loud, id);
            assertTrue(variant >= 1 && variant <= 3);
        }
    }

    @Test
    void raisedArmFollowsTheHead() {
        Vec aimed = new Vec(0.293, -0.33, 1.0); // straight in front of the shoulder
        HandPoint hand = new HandPoint(new Vec(0, 0, 0), Map.of(), new Vec(0.4, -0.4, 1.0), aimed);
        Point point = new Point(new Vec(0, 0, 0), new Vec(0, 0, 0), Map.of(), new Vec(0.4, -0.4, 1.0), aimed, hand);

        // Looking down turns the arm around the shoulder, and not around the eye
        assertLocation(-0.293, -0.33, 1.0, HeldPoint.observer(new Location(null, 0, 0, 0, 0f, 0f), 0f, map, point, false, true));
        assertLocation(-0.293, -1.33, 0.0, HeldPoint.observer(new Location(null, 0, 0, 0, 0f, 90f), 0f, map, point, false, true));
        assertLocation(-0.4, -0.4, 1.0, HeldPoint.observer(new Location(null, 0, 0, 0, 0f, 90f), 0f, map, point, false, false));

        // The body still looks at +z, so only the arm turns to +x
        assertLocation(0.707, -0.33, 0.0, HeldPoint.observer(new Location(null, 0, 0, 0, -90f, 0f), 0f, map, point, false, true));
    }

    @Test
    void shoulderComesFromTheMap() throws Exception {
        String json = Files.readString(TestWeapons.resource("pistol-map.json")).replace("\"steps\":",
            "\"observerAimedPose\": {\"pose\": \"BOW\", \"headPitch\": 0, \"pivot\": {\"right\": [0.5, -0.5, 0], \"left\": [-0.25, -0.5, 0]}}, \"steps\":");
        Path file = Files.createTempFile("map", ".json");
        try {
            Files.writeString(file, json);
            RuntimeMap pivoted = RuntimeMap.load(file);
            Vec right = new Vec(0.5, -0.5, 1.0);
            Vec left = new Vec(-0.25, -0.5, 1.0);
            Vec none = new Vec(0, 0, 0);
            Point point = new Point(none, none, Map.of(), none, right, new HandPoint(none, Map.of(), none, left));
            Location down = new Location(null, 0, 0, 0, 0f, 90f);
            assertLocation(-0.5, -1.5, 0.0, HeldPoint.observer(down, 0f, pivoted, point, false, true));
            assertLocation(0.25, -1.5, 0.0, HeldPoint.observer(down, 0f, pivoted, point, true, true));
        } finally {
            Files.delete(file);
        }
    }

    @Test
    void typesAreGuessedFromNames() {
        assertEquals(MuzzleType.SUPPRESSOR, MuzzleType.guess("G19_Suppressor"));
        assertEquals(MuzzleType.FLASH_HIDER, MuzzleType.guess("G19_Flash_Hider"));
        assertEquals(MuzzleType.STOCK, MuzzleType.guess("stock"));
        assertEquals(DeviceType.LASER, DeviceType.guess("G19_Laser"));
        assertEquals(DeviceType.LIGHT, DeviceType.guess("light"));
        assertNull(DeviceType.guess("stock"));
    }

    @Test
    void onlyOneFlashPath() throws Exception {
        MuzzleOptions options = new MuzzleOptions(true, 1.0, 0, 0);
        MuzzleEffect effect = new MuzzleEffect(MuzzleType.STOCK, options, null, List.of("test:flash"));
        assertFalse(ShotEffects.needsSeparateFlash(TestWeapons.loadMap(), effect, options), "the model has a flash");

        String json = Files.readString(TestWeapons.resource("pistol-map.json")).replaceAll("\\s*\"flash\": \\{[^}]*},", "");
        Path file = Files.createTempFile("map", ".json");
        try {
            Files.writeString(file, json);
            RuntimeMap map = RuntimeMap.load(file);
            assertTrue(ShotEffects.needsSeparateFlash(map, effect, options));
            assertFalse(ShotEffects.needsSeparateFlash(map, new MuzzleEffect(MuzzleType.STOCK, options, null, List.of()), options));
            assertFalse(ShotEffects.needsSeparateFlash(map, new MuzzleEffect(MuzzleType.SUPPRESSOR, options, null, List.of("test:flash")), options));
            assertFalse(ShotEffects.needsSeparateFlash(map, effect, ShotEffects.reduce(options)));
        } finally {
            Files.delete(file);
        }
    }

    @Test
    void sizeOfTheWeaponComesFromTheMap() throws Exception {
        RuntimeMap map = RuntimeMap.load(TestWeapons.g19("runtime-map.json"));
        assertEquals(0.64, HeldPoint.scale(map, Point::ownerHip, 9.0), 0.005);
        assertEquals(0.46875, HeldPoint.scale(map, Point::observer, 9.0), 0.005);
        assertSame(map.point("laser_origin"), ShotEffects.getEmitter(map, DeviceType.LASER));
        assertSame(map.point("lamp_origin"), ShotEffects.getEmitter(map, DeviceType.LIGHT));
        assertNull(ShotEffects.getEmitter(TestWeapons.loadMap(), DeviceType.LIGHT));
        assertTrue(ShotEffects.needsSeparateFlash(map, new MuzzleEffect(MuzzleType.STOCK, MuzzleOptions.DEFAULT, null, List.of("g19:flash_0")), MuzzleOptions.DEFAULT));
    }

    @Test
    void reducedEffectsDoNotFlash() {
        assertEquals(new MuzzleOptions(false, 1.0, 1, 0), ShotEffects.reduce(new MuzzleOptions(true, 1.0, 5, 5)));
    }

    @Test
    void casingsInheritTheMovementOfTheShooter() {
        Location from = new Location(null, 0, 64, 0);
        assertEquals(4.0, ShotEffects.getVelocity(from, new Location(null, 0.2, 64, 0), 50).getX(), 1.0e-9);
        assertEquals(4.0, ShotEffects.getVelocity(from, new Location(null, 0.2, 64, 0), 5).getX(), 1.0e-9);
        assertEquals(0.0, ShotEffects.getVelocity(from, new Location(null, 100, 64, 0), 50).length(), "teleported");
    }

    private static CasingRelease releaseCasing(Location shotEye, Location eye, double shotAge, double age) throws Exception {
        RuntimeMap g19 = RuntimeMap.load(TestWeapons.g19("runtime-map.json"));
        WeaponAnimation animation = mock(WeaponAnimation.class);
        when(animation.getMap()).thenReturn(g19);
        when(animation.getCasing()).thenReturn(mock(CasingConfig.class));
        Player shooter = mock(Player.class);
        when(shooter.getEyeLocation()).thenAnswer(ignore -> eye.clone());

        Casings casings = mock(Casings.class);
        Shot shot = new Shot(new ShotSnapshot(1, false, "ads_stock", "stock", false, 1), shooter, "Gun", null, animation,
            WeaponParts.of(g19, List.of()), shotEye, 0f, false, false, 0.0, 1.0, System.nanoTime() - (long) (shotAge * 1.0e6));
        new ShotEffects(casings, 70, false).casing(shot, age);
        ArgumentCaptor<CasingRelease> release = ArgumentCaptor.forClass(CasingRelease.class);
        verify(casings).release(release.capture(), any());
        return release.getValue();
    }

    @Test
    void lateCasingsCountTheMovementOnce() throws Exception {
        World world = mock(World.class);
        Location start = new Location(world, 0, 64, 0);
        CasingRelease still = releaseCasing(start, start, 140, 100);

        // 1.4 blocks in 140 ms. The casing left the weapon after 40 ms, at 0.4
        CasingRelease moving = releaseCasing(start, new Location(world, 1.4, 64, 0), 140, 100);
        assertEquals(10.0, moving.inheritedVelocity().getX(), 0.5);
        assertEquals(100.0, moving.ageMillis());
        assertEquals(0.4, moving.owner().getX() - still.owner().getX(), 0.05);
        assertEquals(0.4, moving.observer().getX() - still.observer().getX(), 0.05);
        assertEquals(1.4, moving.owner().getX() - still.owner().getX() + moving.inheritedVelocity().getX() * moving.ageMillis() / 1000, 1.0e-6);

        // Casings only catch up for a limited time, so the way back has the same limit
        CasingRelease late = releaseCasing(start, new Location(world, 10, 64, 0), 1000, 960);
        assertEquals(CasingRelease.MAX_AGE_MILLIS, late.ageMillis());
        assertEquals(8.0, late.owner().getX() - still.owner().getX(), 0.05);
    }

    @Test
    void effectsStayInFrontOfWalls() {
        World world = mock(World.class);
        Location eye = new Location(world, 0, 64, 0);
        Location tip = new Location(world, 0, 64, 1, 30f, 10f);
        assertSame(tip, WallClip.clamp(eye, tip, location -> true));

        when(world.rayTraceBlocks(any(Location.class), any(Vector.class), anyDouble(), any(FluidCollisionMode.class), anyBoolean()))
            .thenReturn(new RayTraceResult(new Vector(0, 64, 0.5)));
        Location clamped = WallClip.clamp(eye, tip, location -> true);
        assertLocation(0, 64, 0.45, clamped);
        assertEquals(30f, clamped.getYaw());
        assertSame(tip, WallClip.clamp(eye, tip, location -> false), "never look into chunks that are not loaded");
    }

    @Test
    void beamsEndAtUnloadedChunks() {
        Location eye = new Location(null, 0, 64, 0);
        Vector south = new Vector(0, 0, 1);
        assertEquals(48.0, WallClip.getAccessibleRange(eye, south, 48.0, location -> true));
        assertEquals(16.0, WallClip.getAccessibleRange(eye, south, 48.0, location -> location.getZ() < 20));
        assertEquals(0.0, WallClip.getAccessibleRange(eye, south, 48.0, location -> false));
    }
}

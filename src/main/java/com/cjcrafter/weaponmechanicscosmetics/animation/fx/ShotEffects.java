/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.fx;

import com.cjcrafter.foliascheduler.ServerImplementation;
import com.cjcrafter.weaponmechanicscosmetics.TemporaryEntities;
import com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics;
import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingRelease;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.Casings;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap.Point;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import me.deecaad.core.compatibility.CompatibilityAPI;
import me.deecaad.core.compatibility.entity.FakeDisplayEntity;
import me.deecaad.core.compatibility.entity.FakeEntity;
import me.deecaad.core.mechanics.CastData;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Plays the effects of shots, lights and lasers. Everything here is only visual, except for the report, which uses
 * whichever mechanics are configured. Call these methods on the scheduler of the shooter.
 */
public final class ShotEffects implements EffectSink {

    private static final String EJECTION_PORT = "fx_eject";
    private static final long FLASH_TICKS = 1L;
    private static final double OWNER_SCALE = 0.64;
    private static final double OBSERVER_SCALE = 0.47;
    private static final Display.Brightness FULL_BRIGHT = new Display.Brightness(15, 15);
    private static final double MAX_INHERITED_SPEED = 40.0; // anything faster was a teleport
    private static final double LASER_RANGE = 48.0;
    private static final double LIGHT_RANGE = 6.0;
    private static final double MAX_BEAM_LENGTH = 6.0;
    private static final int BEAM_POINTS = 4;
    private static final Color SPARK_COLOR = Color.fromRGB(255, 190, 90);
    private static final Particle.DustOptions LASER_DOT = new Particle.DustOptions(Color.RED, 0.3f);
    private static final Particle.DustOptions LIGHT_DOT = new Particle.DustOptions(Color.fromRGB(255, 250, 225), 0.3f);

    private final Casings casings;
    private final double baseFov;
    private final boolean isReduced;

    /**
     * @param baseFov   The FOV that most players use.
     * @param isReduced Whether to leave out flashing and decorative effects.
     */
    public ShotEffects(@NotNull Casings casings, double baseFov, boolean isReduced) {
        this.casings = casings;
        this.baseFov = baseFov;
        this.isReduced = isReduced;
    }

    @Override
    public @NotNull MuzzleOptions getOptions(@NotNull MuzzleEffect effect) {
        return isReduced ? reduce(effect.options()) : effect.options();
    }

    static @NotNull MuzzleOptions reduce(@NotNull MuzzleOptions options) {
        return new MuzzleOptions(false, options.flashScale(), Math.min(options.smoke(), 1), 0);
    }

    @Override
    public void shot(@NotNull Shot shot) {
        WeaponAnimation animation = shot.animation();
        MuzzleEffect effect = animation.getMuzzle(shot.parts().muzzle());
        if (effect.report() != null)
            effect.report().use(new CastData(shot.shooter(), shot.weaponTitle(), shot.weaponStack()));

        MuzzleOptions options = getOptions(effect);
        Point tip = HeldPoint.tip(animation.getMap(), shot.parts().muzzle());
        ItemStack flash = createFlash(shot, effect, options);
        if (tip == null || (flash == null && options.smoke() == 0 && options.sparks() == 0))
            return;

        // World effects would be drawn behind the wall that the barrel is in
        if (shot.shooter() instanceof Player owner)
            spawnMuzzle(List.of(owner), WallClip.clamp(shot.eye(), getOwnerPoint(shot, shot.eye(), tip), ShotEffects::isAccessible), options, flash,
                HeldPoint.scale(animation.getMap(), Point::ownerHip, OWNER_SCALE) * HeldPoint.fovScale(baseFov, shot.zoom()));

        Location seen = WallClip.clamp(shot.eye(), HeldPoint.observer(shot.eye(), shot.bodyYaw(), animation.getMap(), tip, shot.leftArm(), shot.armRaised()), ShotEffects::isAccessible);
        spawnMuzzle(getObservers(shot.shooter(), seen, animation.getViewDistance()), seen, options, flash, HeldPoint.scale(animation.getMap(), Point::observer, OBSERVER_SCALE));
    }

    private static List<Player> getObservers(LivingEntity shooter, Location location, double distance) {
        List<Player> observers = new ArrayList<>();
        for (Player viewer : shooter.getTrackedBy()) {
            if (viewer != shooter && isInRange(viewer, location, distance))
                observers.add(viewer);
        }
        return observers;
    }

    private Location getOwnerPoint(Shot shot, Location eye, Point point) {
        return HeldPoint.owner(eye, point, shot.aim(), shot.snapshot().anchor(), shot.leftArm(), HeldPoint.fovScale(baseFov, shot.zoom()));
    }

    /**
     * Returns the item of a separate flash, or null. Never use this together with the flash of the model.
     */
    private static ItemStack createFlash(Shot shot, MuzzleEffect effect, MuzzleOptions options) {
        if (!needsSeparateFlash(shot.animation().getMap(), effect, options))
            return null;
        String model = effect.flashItems().get((int) Math.floorMod(shot.snapshot().dischargeId(), (long) effect.flashItems().size()));
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString(model));
        item.setItemMeta(meta);
        return item;
    }

    static boolean needsSeparateFlash(RuntimeMap map, MuzzleEffect effect, MuzzleOptions options) {
        return options.flash() && effect.type() != MuzzleType.SUPPRESSOR && !effect.flashItems().isEmpty()
            && !map.channels().containsKey(RuntimeMap.FLASH);
    }

    private static void spawnMuzzle(List<Player> viewers, Location location, MuzzleOptions options, ItemStack flash, double scale) {
        if (viewers.isEmpty())
            return;
        for (Player viewer : viewers) {
            if (options.smoke() > 0)
                viewer.spawnParticle(Particle.SMOKE, location, options.smoke(), 0.02, 0.02, 0.02, 0.005);
            if (options.sparks() > 0) {
                float size = (float) Math.clamp(0.3 * options.flashScale(), 0.05, 1.0);
                viewer.spawnParticle(Particle.DUST, location, options.sparks(), 0.05, 0.05, 0.05, 0.0, new Particle.DustOptions(SPARK_COLOR, size));
            }
        }

        if (flash != null) {
            // Clients turn the items of displays by 180 degrees, so the front of the model already points forwards
            FakeEntity entity = CompatibilityAPI.getEntityCompatibility().generateFakeItemDisplay(location, flash);
            FakeDisplayEntity display = (FakeDisplayEntity) entity;
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f((float) (scale * options.flashScale())), new Quaternionf()));
            display.setBrightness(FULL_BRIGHT);
            viewers.forEach(entity::show);
            TemporaryEntities.add(entity);
            WeaponMechanicsCosmetics.getInstance().getFoliaScheduler().async().runDelayed(() -> TemporaryEntities.remove(entity), FLASH_TICKS);
        }
    }

    /**
     * Releases the casing where the ejection port was when the casing left it.
     */
    @Override
    public void casing(@NotNull Shot shot, double ageMillis) {
        CasingConfig config = shot.animation().getCasing();
        Point port = shot.animation().getMap().point(EJECTION_PORT);
        LivingEntity shooter = shot.shooter();
        Location eye = shooter.getEyeLocation();
        if (config == null || port == null || eye.getWorld() != shot.eye().getWorld())
            return;

        // The casing catches up with the velocity of the shooter, so it must not start where the shooter is now
        double age = Math.clamp(ageMillis, 0.0, CasingRelease.MAX_AGE_MILLIS);
        Vector velocity = getVelocity(shot.eye(), eye, shot.ageMillis(System.nanoTime()));
        Location releaseEye = getReleaseEye(eye, velocity, age);

        Location owner = shooter instanceof Player ? getOwnerPoint(shot, releaseEye, port) : null;
        Location observer = HeldPoint.observer(releaseEye, shooter.getBodyYaw(), shot.animation().getMap(), port, shot.leftArm(), shot.armRaised());
        casings.release(new CasingRelease(shot.snapshot().dischargeId(), shot.weaponTitle(), shooter, owner, observer, velocity, age), config);
    }

    /**
     * Returns where the eye was some time ago, with the direction of now.
     */
    static @NotNull Location getReleaseEye(@NotNull Location eye, @NotNull Vector velocity, double ageMillis) {
        return eye.clone().subtract(velocity.clone().multiply(ageMillis / 1000.0));
    }

    /**
     * Returns the average velocity in blocks per second. The server doesn't know the velocity of walking players.
     */
    static @NotNull Vector getVelocity(@NotNull Location from, @NotNull Location to, double millis) {
        // Movement packets arrive once per tick, so shorter times would exaggerate
        Vector velocity = to.toVector().subtract(from.toVector()).multiply(1000.0 / Math.max(50.0, millis));
        return velocity.lengthSquared() > MAX_INHERITED_SPEED * MAX_INHERITED_SPEED ? new Vector() : velocity;
    }

    @Override
    public void foley(@NotNull LivingEntity shooter, @NotNull FoleySound sound) {
        Location location = shooter.getEyeLocation().subtract(0.0, 0.3, 0.0);
        float pitch = sound.variedPitch(ThreadLocalRandom.current().nextDouble());
        if (shooter instanceof Player owner)
            owner.playSound(location, sound.sound(), SoundCategory.PLAYERS, sound.volume(), pitch);
        for (Player viewer : getObservers(shooter, location, sound.distance()))
            viewer.playSound(location, sound.sound(), SoundCategory.PLAYERS, sound.volume(), pitch);
    }

    /**
     * Shows the beam of a light or laser until the first surface. It never lights up the world, and the dot is
     * in the center of the shooter's screen, so it doesn't tell the shooter anything new.
     */
    @Override
    public void device(@NotNull DeviceType type, @NotNull LivingEntity shooter, @NotNull WeaponAnimation animation, boolean leftArm, boolean armRaised) {
        if (type == DeviceType.LIGHT && isReduced)
            return;

        Location eye = shooter.getEyeLocation();
        World world = eye.getWorld();
        Vector direction = eye.getDirection();
        double range = WallClip.getAccessibleRange(eye, direction, type == DeviceType.LASER ? LASER_RANGE : LIGHT_RANGE, ShotEffects::isAccessible);
        if (range <= 0.0)
            return;

        RayTraceResult hit = world.rayTrace(eye, direction, range, FluidCollisionMode.NEVER, true, 0.0, entity -> isVisibleTarget(shooter, entity));

        // Slightly in front of the surface, so the dot isn't inside of it
        double distance = hit == null ? range : Math.max(0.0, hit.getHitPosition().distance(eye.toVector()) - 0.03);
        Location end = eye.clone().add(direction.clone().multiply(distance));

        if (type == DeviceType.LASER && hit != null)
            spawnDot(shooter, end, animation.getViewDistance(), LASER_DOT, true);
        if (isReduced)
            return;

        // Only observers see the beam, since it would be right in the face of the shooter
        Point point = getEmitter(animation.getMap(), type);
        if (point == null)
            return;
        Location emitter = WallClip.clamp(eye, HeldPoint.observer(eye, shooter.getBodyYaw(), animation.getMap(), point, leftArm, armRaised), ShotEffects::isAccessible);

        // The weapon can be next to a corner that the eye looks past
        Vector beam = WallClip.clamp(emitter, end, ShotEffects::isAccessible).toVector().subtract(emitter.toVector());
        double length = beam.length();
        if (length > MAX_BEAM_LENGTH)
            beam.multiply(MAX_BEAM_LENGTH / length);
        for (int i = 1; i <= BEAM_POINTS; i++) {
            Location dot = emitter.clone().add(beam.clone().multiply((double) i / BEAM_POINTS));
            spawnDot(shooter, dot, animation.getViewDistance(), type == DeviceType.LASER ? LASER_DOT : LIGHT_DOT, false);
        }
    }

    static @Nullable Point getEmitter(@NotNull RuntimeMap map, @NotNull DeviceType type) {
        Point point = map.point(type == DeviceType.LASER ? "laser_origin" : "lamp_origin");
        return point != null ? point : map.point("rail_origin");
    }

    private static boolean isVisibleTarget(LivingEntity shooter, org.bukkit.entity.Entity entity) {
        if (entity == shooter || !(entity instanceof LivingEntity living) || living.isInvisible())
            return false;
        if (entity instanceof Player player && player.getGameMode() == GameMode.SPECTATOR)
            return false;
        return !(shooter instanceof Player viewer) || viewer.canSee(entity); // never tell where hidden players are
    }

    private static void spawnDot(LivingEntity shooter, Location dot, double viewDistance, Particle.DustOptions options, boolean showOwner) {
        if (showOwner && shooter instanceof Player owner)
            owner.spawnParticle(Particle.DUST, dot, 1, 0.0, 0.0, 0.0, 0.0, options);
        for (Player viewer : getObservers(shooter, dot, viewDistance))
            viewer.spawnParticle(Particle.DUST, dot, 1, 0.0, 0.0, 0.0, 0.0, options);
    }

    /**
     * Never load chunks, and never look into the regions of other threads.
     */
    private static boolean isAccessible(Location location) {
        ServerImplementation scheduler = WeaponMechanicsCosmetics.getInstance().getFoliaScheduler();
        return location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4) && scheduler.isOwnedByCurrentRegion(location);
    }

    public static boolean isInRange(@NotNull Player viewer, @NotNull Location location, double distance) {
        return viewer.getWorld() == location.getWorld() && viewer.getLocation().distanceSquared(location) <= distance * distance;
    }
}

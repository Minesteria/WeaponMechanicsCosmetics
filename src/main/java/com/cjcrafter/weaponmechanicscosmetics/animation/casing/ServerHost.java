/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.foliascheduler.TaskImplementation;
import com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics;
import me.deecaad.core.compatibility.CompatibilityAPI;
import me.deecaad.core.compatibility.entity.EntityCompatibility;
import me.deecaad.core.compatibility.entity.FakeDisplayEntity;
import me.deecaad.core.compatibility.entity.FakeEntity;
import org.bukkit.Location;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Shows casings with the fake item displays of MechanicsCore.
 */
final class ServerHost implements CasingHost {

    @Override
    public boolean isSupported() {
        // Older versions only have the default method, which always throws an exception
        try {
            return CompatibilityAPI.getEntityCompatibility().getClass()
                .getMethod("generateFakeDisplay", Location.class, EntityType.class, Object.class)
                .getDeclaringClass() != EntityCompatibility.class;
        } catch (Exception | LinkageError ex) {
            return false;
        }
    }

    @Override
    public @NotNull CasingDisplay createDisplay(@NotNull Location location, @Nullable ItemStack item, @NotNull Quaterniond rotation, double scale) {
        FakeEntity entity = CompatibilityAPI.getEntityCompatibility().generateFakeItemDisplay(location, item);
        FakeDisplayEntity options = (FakeDisplayEntity) entity;
        options.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        options.setTransformation(createTransformation(rotation, scale));
        options.setTeleportDuration(1);
        options.setInterpolationDuration(1);
        return new Display(entity, options);
    }

    /**
     * Clients turn the items of displays by 180 degrees, which has to be undone.
     */
    static @NotNull Transformation createTransformation(@NotNull Quaterniond rotation, double scale) {
        Quaternionf left = new Quaternionf(new Quaterniond(rotation).rotateY(Math.PI));
        return new Transformation(new Vector3f(), left, new Vector3f((float) scale), new Quaternionf());
    }

    private static final class Display implements CasingDisplay {

        private final FakeEntity entity;
        private final FakeDisplayEntity options;
        private int moveTicks = 1;

        Display(FakeEntity entity, FakeDisplayEntity options) {
            this.entity = entity;
            this.options = options;
        }

        @Override
        public void show(@NotNull Player viewer) {
            entity.show(viewer);
        }

        @Override
        public void hide(@NotNull Player viewer) {
            entity.remove(viewer);
        }

        @Override
        public void move(@NotNull Vector3d position, int ticks) {
            if (moveTicks != ticks) {
                moveTicks = ticks;
                options.setTeleportDuration(ticks);
                entity.updateMeta();
            }
            entity.setPosition(position.x, position.y, position.z);
        }

        @Override
        public void transform(@NotNull Quaterniond rotation, double scale, int ticks) {
            options.setTransformation(createTransformation(rotation, scale));
            options.setInterpolationDuration(ticks);
            options.setInterpolationDelay(0); // always sent again, which starts the interpolation
            entity.updateMeta();
        }

        @Override
        public void remove() {
            entity.remove();
        }
    }

    @Override
    public @NotNull CasingSpace getSpace(@NotNull World world) {
        return new WorldSpace(world, (chunkX, chunkZ) -> WeaponMechanicsCosmetics.getInstance().getFoliaScheduler().isOwnedByCurrentRegion(world, chunkX, chunkZ));
    }

    @Override
    public @NotNull Surface getSurface(@NotNull World world, @NotNull Box box) {
        Sound sound = world.getBlockAt(box.blockX(), box.blockY(), box.blockZ()).getBlockData().getSoundGroup().getStepSound();
        return Surface.of(Registry.SOUNDS.getKeyOrThrow(sound).getKey());
    }

    @Override
    public @NotNull Runnable repeat(@NotNull World world, int chunkX, int chunkZ, @NotNull Runnable task) {
        TaskImplementation<Void> scheduled = WeaponMechanicsCosmetics.getInstance().getFoliaScheduler().region(world, chunkX, chunkZ).runAtFixedRate(task, 1L, 1L);
        return scheduled::cancel;
    }

    @Override
    public float getTickRate() {
        return WeaponMechanicsCosmetics.getInstance().getServer().getServerTickManager().getTickRate();
    }

    @Override
    public void register(@NotNull Listener listener) {
        WeaponMechanicsCosmetics.getInstance().getServer().getPluginManager().registerEvents(listener, WeaponMechanicsCosmetics.getInstance());
    }

    @Override
    public void warn(@NotNull String message, @NotNull Throwable error) {
        WeaponMechanicsCosmetics.getInstance().getDebugger().warning(message, error);
    }
}

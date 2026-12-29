/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.foliascheduler.ServerImplementation;
import com.cjcrafter.foliascheduler.TaskImplementation;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.ObserverBackend;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shows weapons to observers with ModelEngine. Has no ModelEngine types.
 */
public final class ModelEngineBackend implements ObserverBackend {

    private static final Set<Status> FAILED_PACK = EnumSet.of(Status.DECLINED, Status.FAILED_DOWNLOAD,
        Status.FAILED_RELOAD, Status.INVALID_URL, Status.DISCARDED);

    private final ModelProvider provider;
    private final ServerImplementation scheduler;
    private final Logger logger;
    private final Set<ModelView> views = ConcurrentHashMap.newKeySet();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    public ModelEngineBackend(@NotNull ModelEngineProvider provider, @NotNull ServerImplementation scheduler, @NotNull Logger logger) {
        this.provider = provider;
        this.scheduler = scheduler;
        this.logger = logger;
        provider.start(() -> views.forEach(ModelView::suspend));
    }

    @Override
    public @Nullable View open(@NotNull Context context) {
        RigOptions options = context.compat().rig();
        // Other entities have their hands somewhere else
        if (options == null || !(context.shooter() instanceof Player player))
            return null;

        AtomicReference<TaskImplementation<Void>> task = new AtomicReference<>();
        AtomicReference<ModelView> self = new AtomicReference<>();
        PlayerShooter shooter = new PlayerShooter(player, context.leftArm(), options.translation());
        ModelView view = new ModelView(provider, options, player, shooter, context.heldItem(), this::warnOnce, () -> {
            views.remove(self.get());
            if (task.get() != null)
                task.get().cancel();
        });
        self.set(view);
        views.add(view);
        task.set(scheduler.entity(player).runAtFixedRate((Runnable) view::tick, view::close, 1L, 1L));
        return view;
    }

    @Override
    public void shutdown() {
        List.copyOf(views).forEach(ModelView::close);
    }

    private void warnOnce(String message, @Nullable Throwable ex) {
        if (warned.add(message))
            logger.log(Level.WARNING, message, ex);
    }

    private record PlayerShooter(Player player, boolean isLeftArm, RigOptions.Vec translation) implements ModelView.Shooter {

        @Override
        public @Nullable ModelProvider.Placement placement(@NotNull ItemConsumable.Animation armPose) {
            Pose pose = player.getPose();
            if (player.isDead() || player.isInsideVehicle() || (pose != Pose.STANDING && pose != Pose.SNEAKING))
                return null;

            AttributeInstance scale = player.getAttribute(Attribute.SCALE);
            if (scale != null && scale.getValue() != 1.0)
                return null;

            Location feet = player.getLocation();
            HandPose hand = HandPose.of(player.getBodyYaw(), feet.getYaw(), feet.getPitch(), pose == Pose.SNEAKING, isLeftArm, armPose, translation);
            if (hand == null)
                return null;

            Vector3f offset = hand.offset();
            Location location = new Location(feet.getWorld(), feet.getX() + offset.x, feet.getY() + offset.y, feet.getZ() + offset.z);
            return new ModelProvider.Placement(location, hand.rotation());
        }

        @Override
        public @NotNull Collection<Player> observers() {
            return player.getTrackedBy().stream().filter(viewer -> !viewer.equals(player) && canUseModel(viewer)).toList();
        }

        /**
         * Somebody who spectates the shooter looks through their eyes. Without the resource pack, the model
         * would have no texture.
         */
        private boolean canUseModel(Player viewer) {
            if (!Bukkit.isOwnedByCurrentRegion(viewer))
                return true;
            // The status is null when a proxy has sent the pack
            Status status = viewer.getResourcePackStatus();
            return (status == null || !FAILED_PACK.contains(status)) && !player.equals(viewer.getSpectatorTarget());
        }
    }
}

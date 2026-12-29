/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.listeners;

import com.cjcrafter.weaponmechanicscosmetics.config.ThirdPersonPose;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import me.deecaad.weaponmechanics.WeaponMechanics;
import me.deecaad.weaponmechanics.wrappers.HandData;
import me.deecaad.weaponmechanics.wrappers.PlayerWrapper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * This packet listener detects when an outgoing set entity equipment packet
 * contains a WeaponMechanics item. If that WeaponMechanics item has a
 * configured pose, we make the item "consumable" and tell the viewer that the
 * item is being used. This way, the player's arms stick up and appear to be
 * "aiming".
 *
 * <p>Packets are handled on netty threads, where the world and entities cannot
 * be accessed. The Bukkit events in this class remember which entity ids are
 * players, and everything else comes from the packets themselves. Each viewer
 * has its own packets, and the items inside of them are copies, so neither the
 * real inventory nor other viewers are affected.
 */
public class CrossbowPacketListener implements Listener, PacketListener {

    private record Shooter(@NotNull Player player, @NotNull PlayerWrapper wrapper) {
    }

    private final Map<Integer, Shooter> shooters = new ConcurrentHashMap<>();

    // The inner map is only used by the netty thread of that viewer
    private final Map<User, Map<Integer, ViewerPose>> viewers = new ConcurrentHashMap<>();

    /**
     * WeaponMechanics creates new wrappers after a reload, so the remembered
     * wrappers must be replaced. Call this on the main thread.
     */
    public void refreshShooters() {
        // Players may have left while the plugin was reloading
        shooters.values().removeIf(shooter -> !shooter.player().isValid());
        shooters.values().forEach(shooter -> addShooter(shooter.player()));
        Bukkit.getOnlinePlayers().forEach(this::addShooter);
    }

    private void addShooter(Player player) {
        shooters.put(player.getEntityId(), new Shooter(player, WeaponMechanics.getInstance().getPlayerWrapper(player)));
    }

    /**
     * Called right before a viewer receives the first packets of an entity.
     * This also includes NPCs, which never join the server.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrack(PlayerTrackEntityEvent event) {
        if (event.getEntity() instanceof Player player)
            addShooter(player);
    }

    @EventHandler
    public void onRemove(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof Player player)
            shooters.remove(player.getEntityId());
    }

    @Override
    public void onUserDisconnect(UserDisconnectEvent event) {
        viewers.remove(event.getUser());
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.isCancelled())
            return;

        PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Server.ENTITY_METADATA)
            handleEntityMetadata(event);
        else if (type == PacketType.Play.Server.ENTITY_EQUIPMENT)
            handleEntityEquipment(event);
        else if (type == PacketType.Play.Server.SPAWN_ENTITY)
            handleSpawnEntity(event);
    }

    /**
     * The viewer forgets everything about an entity when it is spawned again.
     */
    private void handleSpawnEntity(PacketSendEvent event) {
        Map<Integer, ViewerPose> poses = viewers.get(event.getUser());
        if (poses != null && !poses.isEmpty())
            poses.remove(new WrapperPlayServerSpawnEntity(event).getEntityId());
    }

    /**
     * Returns true when the entity is a player, and not the receiver itself.
     * Ids of other fake entities can be anything (including negative numbers),
     * and their packets are never changed. We also never change the
     * packets about the receiver themselves, since that would override the
     * items in their own hands.
     */
    private boolean isOtherPlayer(PacketSendEvent event, int entityId) {
        return event.getUser().getEntityId() != entityId && isPlayer(entityId);
    }

    boolean isPlayer(int entityId) {
        return shooters.containsKey(entityId);
    }

    private ViewerPose getViewerPose(User viewer, int entityId) {
        return viewers.computeIfAbsent(viewer, ignore -> new HashMap<>()).computeIfAbsent(entityId, ignore -> new ViewerPose());
    }

    private void handleEntityEquipment(PacketSendEvent event) {
        WrapperPlayServerEntityEquipment packet = new WrapperPlayServerEntityEquipment(event);
        int entityId = packet.getEntityId();
        if (!isOtherPlayer(event, entityId))
            return;

        User viewer = event.getUser();
        ViewerPose viewerPose = getViewerPose(viewer, entityId);

        boolean isHandChanged = false;
        for (Equipment equipment : packet.getEquipment()) {
            if (equipment.getSlot() != EquipmentSlot.MAIN_HAND && equipment.getSlot() != EquipmentSlot.OFF_HAND)
                continue;

            boolean isMainHand = equipment.getSlot() == EquipmentSlot.MAIN_HAND;
            ThirdPersonPose.PoseOverride pose = findPose(entityId, isMainHand, getWeaponTitle(equipment.getItem()));

            ViewerPose.HandPose handPose;
            if (pose == null) {
                handPose = ViewerPose.HandPose.UNMANAGED;
            } else if (pose.pose() == ItemConsumable.Animation.NONE && pose.overrideItem() == null) {
                handPose = ViewerPose.HandPose.IDLE;
            } else {
                handPose = ViewerPose.HandPose.ACTIVE;
                equipment.setItem(createPosedItem(equipment.getItem(), pose));
            }

            viewerPose.setHand(isMainHand, handPose, equipment.getItem().getType());
            isHandChanged = true;
        }

        // The item has to arrive before the viewer is told that it is used
        if (isHandChanged)
            event.getTasksAfterSend().add(() -> sendFlags(viewer, entityId, viewerPose));
    }

    private void handleEntityMetadata(PacketSendEvent event) {
        WrapperPlayServerEntityMetadata packet = new WrapperPlayServerEntityMetadata(event);
        if (!isOtherPlayer(event, packet.getEntityId()))
            return;

        // The server doesn't know about the poses, so its flags would stop the
        // pose or show the weapon in the wrong hand
        List<EntityData<?>> metadata = getViewerPose(event.getUser(), packet.getEntityId()).onMetadata(packet.getEntityMetadata());
        if (metadata != null)
            packet.setEntityMetadata(metadata);
    }

    /**
     * Sends the flags to one viewer. These packets are "silent", which means
     * that they are not passed to packet listeners. Otherwise, this class
     * would handle its own packets.
     */
    private static void sendFlags(User viewer, int entityId, ViewerPose viewerPose) {
        for (byte flags : viewerPose.nextFlags())
            viewer.sendPacketSilently(new WrapperPlayServerEntityMetadata(entityId, List.of(ViewerPose.createFlags(flags))));
    }

    /**
     * Returns the pose for the weapon, or null when the item is not a weapon
     * or when the weapon does not use poses.
     */
    @Nullable ThirdPersonPose.PoseOverride findPose(int entityId, boolean isMainHand, @Nullable String weaponTitle) {
        Shooter shooter = shooters.get(entityId);
        if (shooter == null || weaponTitle == null)
            return null;

        ThirdPersonPose poses = WeaponMechanics.getInstance().getWeaponConfigurations().getObject(weaponTitle + ".Cosmetics.Third_Person_Pose", ThirdPersonPose.class);
        if (poses == null)
            return null;

        HandData hand = shooter.wrapper().getHandData(isMainHand);
        if (hand.hasRunningFirearmAction())
            return poses.getFirearmActionPose();
        else if (hand.isReloading())
            return poses.getReloadPose();
        else if (hand.getZoomData().isZooming())
            return poses.getScopePose();
        else
            return poses.getDefaultPose();
    }

    /**
     * Makes the weapon "consumable" (yes, into food), which lets us choose the
     * animation. The override item comes from the config and is shared by all
     * viewers, so this always returns a copy.
     */
    static @NotNull ItemStack createPosedItem(@NotNull ItemStack weapon, @NotNull ThirdPersonPose.PoseOverride pose) {
        ItemStack item = (pose.overrideItem() != null ? pose.overrideItem() : weapon).copy();
        item.setComponent(ComponentTypes.CONSUMABLE, new ItemConsumable(
            Float.MAX_VALUE, // a really long time, so the player never eats the item
            pose.pose(),
            Sounds.ITEM_CROSSBOW_QUICK_CHARGE_1,  // something quiet, should never be heard since consume time is high
            false, // no particles
            List.of() // no effects
        ));
        return item;
    }

    static @Nullable String getWeaponTitle(@NotNull ItemStack item) {
        NBTCompound customData = item.getComponent(ComponentTypes.CUSTOM_DATA).orElse(null);
        if (customData == null)
            return null;

        NBTCompound publicBukkitValues = customData.getCompoundTagOrNull("PublicBukkitValues");
        if (publicBukkitValues == null)
            return null;

        return publicBukkitValues.getStringTagValueOrNull("weaponmechanics:weapon-title");
    }
}

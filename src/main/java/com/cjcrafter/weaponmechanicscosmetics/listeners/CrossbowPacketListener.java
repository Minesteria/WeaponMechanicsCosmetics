/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.listeners;

import com.cjcrafter.weaponmechanicscosmetics.config.ThirdPersonPose;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.AnimationManager;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.HandView;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.HandViews;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.VisualItems;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetCursorItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * This packet listener detects when an outgoing set entity equipment packet
 * contains a WeaponMechanics item. If that WeaponMechanics item has a
 * configured pose, we make the item "consumable" and tell the viewer that the
 * item is being used. This way, the player's arms stick up and appear to be
 * "aiming".
 *
 * <p>Animated weapons (see {@link AnimationManager}) are also drawn here, so every
 * packet with a weapon shows the current frame and the pose together. The items in
 * packets are replaced by copies, and packets are never dropped.
 *
 * <p>Packets are handled on netty threads, where the world and entities cannot
 * be accessed. The Bukkit events in this class remember which entity ids are
 * players, and everything else comes from the packets themselves. Each viewer
 * has its own packets, and the items inside of them are copies, so neither the
 * real inventory nor other viewers are affected.
 */
public class CrossbowPacketListener implements Listener, PacketListener, AnimationManager.EquipmentSender {

    private record Shooter(@NotNull Player player, @NotNull PlayerWrapper wrapper) {
    }

    private record Window(int id, int size) {
    }

    private final Map<Integer, Shooter> shooters = new ConcurrentHashMap<>();

    // The inner map is only used by the netty thread of that viewer
    private final Map<User, Map<Integer, ViewerPose>> viewers = new ConcurrentHashMap<>();
    private final Map<User, Window> windows = new ConcurrentHashMap<>();

    private final HandViews views;
    private final VisualItems visuals;
    private final AnimationManager animations;

    public CrossbowPacketListener() {
        this(new HandViews(), WeaponAnimation::find);
    }

    CrossbowPacketListener(@NotNull HandViews views, @NotNull Function<String, WeaponAnimation> findAnimation) {
        this.views = views;
        this.visuals = new VisualItems(findAnimation);
        this.animations = new AnimationManager(views, this);
    }

    public @NotNull AnimationManager getAnimations() {
        return animations;
    }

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
        windows.remove(event.getUser());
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
        else if (!isAnimating())
            return;
        else if (type == PacketType.Play.Server.SET_SLOT)
            handleSetSlot(event);
        else if (type == PacketType.Play.Server.WINDOW_ITEMS)
            handleWindowItems(event);
        else if (type == PacketType.Play.Server.SET_PLAYER_INVENTORY)
            handleSetPlayerInventory(event);
        else if (type == PacketType.Play.Server.SET_CURSOR_ITEM)
            handleSetCursorItem(event);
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
        User viewer = event.getUser();
        int entityId = packet.getEntityId();
        boolean isOwner = viewer.getEntityId() == entityId;
        boolean isOtherPlayer = isOtherPlayer(event, entityId);

        boolean isHandChanged = false;
        for (Equipment equipment : packet.getEquipment()) {
            if (equipment.getSlot() != EquipmentSlot.MAIN_HAND && equipment.getSlot() != EquipmentSlot.OFF_HAND)
                continue;

            boolean isMainHand = equipment.getSlot() == EquipmentSlot.MAIN_HAND;
            boolean isHidden = false;
            if (isAnimating()) {
                HandView view = views.get(entityId, isMainHand);
                isHidden = isHidden(viewer, view, equipment.getItem());
                equipment.setItem(visuals.decorate(equipment.getItem(), view, isOwner));
            }

            if (isOtherPlayer) {
                equipment.setItem(poseItem(viewer, entityId, isMainHand, equipment.getItem()));
                isHandChanged = true;
            }
            // The pose can use another item, so this has to be last
            if (isHidden)
                equipment.setItem(VisualItems.hide(equipment.getItem()));
        }

        // The item has to arrive before the viewer is told that it is used
        if (isHandChanged)
            event.getTasksAfterSend().add(() -> sendFlags(viewer, entityId, getViewerPose(viewer, entityId)));
    }

    /**
     * Whether the viewer sees something else instead of the item.
     */
    private static boolean isHidden(User viewer, @Nullable HandView view, ItemStack item) {
        return view != null && !view.hiddenTo().isEmpty() && view.hiddenTo().contains(viewer.getUUID())
            && view.title().equals(getWeaponTitle(item));
    }

    /**
     * Remembers the item that the viewer is about to see. Only call this on the netty thread of the viewer.
     *
     * @return The item, or a copy of it that is shown in a pose.
     */
    private ItemStack poseItem(User viewer, int entityId, boolean isMainHand, ItemStack item) {
        ThirdPersonPose.PoseOverride pose = findPose(entityId, isMainHand, getWeaponTitle(item));

        ViewerPose.HandPose handPose;
        if (pose == null) {
            handPose = ViewerPose.HandPose.UNMANAGED;
        } else if (pose.pose() == ItemConsumable.Animation.NONE && pose.overrideItem() == null) {
            handPose = ViewerPose.HandPose.IDLE;
        } else {
            handPose = ViewerPose.HandPose.ACTIVE;
            item = createPosedItem(item, pose);
        }

        getViewerPose(viewer, entityId).setHand(isMainHand, handPose, item.getType());
        return item;
    }

    /**
     * Shows another frame of an animated weapon to one viewer. This does the same as
     * {@link #handleEntityEquipment}, so the pose doesn't restart.
     */
    @Override
    public void sendHand(@NotNull User viewer, int entityId, boolean isMainHand, @NotNull ItemStack item, boolean isHidden) {
        ChannelHelper.runInEventLoop(viewer.getChannel(), () -> {
            // Never remember viewers that have already left
            if (!ChannelHelper.isOpen(viewer.getChannel()) || viewer.getEncoderState() != ConnectionState.PLAY)
                return;

            boolean isPlayer = isPlayer(entityId);
            ItemStack shown = isPlayer ? poseItem(viewer, entityId, isMainHand, item) : item;
            if (isHidden)
                shown = VisualItems.hide(shown);
            EquipmentSlot slot = isMainHand ? EquipmentSlot.MAIN_HAND : EquipmentSlot.OFF_HAND;
            viewer.sendPacketSilently(new WrapperPlayServerEntityEquipment(entityId, List.of(new Equipment(slot, shown))));
            if (isPlayer)
                sendFlags(viewer, entityId, getViewerPose(viewer, entityId));
        });
    }

    @Override
    public @NotNull ItemConsumable.Animation getArmPose(int entityId, boolean isMainHand, @NotNull String weaponTitle) {
        ThirdPersonPose.PoseOverride pose = findPose(entityId, isMainHand, weaponTitle);
        return pose == null ? ItemConsumable.Animation.NONE : pose.pose();
    }

    boolean isAnimating() {
        return animations.isActive();
    }

    private void handleSetSlot(PacketSendEvent event) {
        PacketWrapper<?> lastWrapper = event.getLastUsedWrapper();
        WrapperPlayServerSetSlot packet = new WrapperPlayServerSetSlot(event);
        User viewer = event.getUser();
        int slot = getInventorySlot(viewer, packet.getWindowId(), packet.getSlot());
        ItemStack visual = visuals.decorate(packet.getItem(), views.getBySlot(viewer.getEntityId(), slot), true);

        // The original buffer can be used when nothing has changed
        if (visual == packet.getItem())
            event.setLastUsedWrapper(lastWrapper);
        else
            packet.setItem(visual);
    }

    private void handleSetPlayerInventory(PacketSendEvent event) {
        PacketWrapper<?> lastWrapper = event.getLastUsedWrapper();
        WrapperPlayServerSetPlayerInventory packet = new WrapperPlayServerSetPlayerInventory(event);
        ItemStack visual = visuals.decorate(packet.getStack(), views.getBySlot(event.getUser().getEntityId(), packet.getSlot()), true);
        if (visual == packet.getStack())
            event.setLastUsedWrapper(lastWrapper);
        else
            packet.setStack(visual);
    }

    private void handleSetCursorItem(PacketSendEvent event) {
        PacketWrapper<?> lastWrapper = event.getLastUsedWrapper();
        WrapperPlayServerSetCursorItem packet = new WrapperPlayServerSetCursorItem(event);
        ItemStack visual = visuals.decorate(packet.getStack(), null, true);
        if (visual == packet.getStack())
            event.setLastUsedWrapper(lastWrapper);
        else
            packet.setStack(visual);
    }

    private void handleWindowItems(PacketSendEvent event) {
        PacketWrapper<?> lastWrapper = event.getLastUsedWrapper();
        WrapperPlayServerWindowItems packet = new WrapperPlayServerWindowItems(event);
        User viewer = event.getUser();
        if (packet.getWindowId() != 0)
            windows.put(viewer, new Window(packet.getWindowId(), packet.getItems().size()));

        List<ItemStack> items = new ArrayList<>(packet.getItems());
        boolean isChanged = false;
        for (int i = 0; i < items.size(); i++) {
            ItemStack item = items.get(i);
            if (item.isEmpty())
                continue;
            ItemStack visual = visuals.decorate(item, views.getBySlot(viewer.getEntityId(), getInventorySlot(viewer, packet.getWindowId(), i)), true);
            isChanged |= visual != item;
            items.set(i, visual);
        }

        ItemStack carried = packet.getCarriedItem().orElse(ItemStack.EMPTY);
        ItemStack visualCarried = visuals.decorate(carried, null, true);
        if (!isChanged && visualCarried == carried) {
            event.setLastUsedWrapper(lastWrapper);
            return;
        }
        packet.setItems(items);
        packet.setCarriedItem(visualCarried);
    }

    /**
     * Converts the slot of a window to a slot of the player's own inventory, or -1 if it isn't a slot that
     * can be held. The hotbar is always at the end of other windows.
     */
    private int getInventorySlot(User viewer, int windowId, int slot) {
        if (windowId == 0) {
            if (slot == 45)
                return HandView.OFF_HAND_SLOT;
            return slot >= 36 && slot < 45 ? slot - 36 : -1;
        }

        Window window = windows.get(viewer);
        if (window == null || window.id() != windowId)
            return -1;
        int hotbarSlot = slot - (window.size() - 9);
        return hotbarSlot >= 0 && hotbarSlot < 9 ? hotbarSlot : -1;
    }

    /**
     * Clients in creative mode send whole items, which must not contain anything that was only visual.
     */
    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.isCancelled() || event.getPacketType() != PacketType.Play.Client.CREATIVE_INVENTORY_ACTION)
            return;

        PacketWrapper<?> lastWrapper = event.getLastUsedWrapper();
        WrapperPlayClientCreativeInventoryAction packet = new WrapperPlayClientCreativeInventoryAction(event);
        ItemStack real = packet.getItemStack() == null ? null : VisualItems.restore(packet.getItemStack());
        if (real == packet.getItemStack()) {
            event.setLastUsedWrapper(lastWrapper);
            return;
        }
        packet.setItemStack(real);

        // The server thinks that the client already has the real item, so it would keep showing the old frame
        int slot = packet.getSlot();
        if (slot < 9 || slot > 45)
            return;
        int inventorySlot = slot == 45 ? 40 : slot >= 36 ? slot - 36 : slot;
        User user = event.getUser();
        ItemStack visual = visuals.decorate(real, views.getBySlot(user.getEntityId(), getInventorySlot(user, 0, slot)), true);
        user.sendPacketSilently(new WrapperPlayServerSetPlayerInventory(inventorySlot, visual));
    }

    private void handleEntityMetadata(PacketSendEvent event) {
        WrapperPlayServerEntityMetadata packet = new WrapperPlayServerEntityMetadata(event);
        if (isAnimating())
            showParts(packet);
        if (!isOtherPlayer(event, packet.getEntityId()))
            return;

        // The server doesn't know about the poses, so its flags would stop the
        // pose or show the weapon in the wrong hand
        List<EntityData<?>> metadata = getViewerPose(event.getUser(), packet.getEntityId()).onMetadata(packet.getEntityMetadata());
        if (metadata != null)
            packet.setEntityMetadata(metadata);
    }

    /**
     * Shows the attachments of dropped and displayed weapons.
     */
    private void showParts(WrapperPlayServerEntityMetadata packet) {
        List<EntityData<?>> metadata = packet.getEntityMetadata();
        for (int i = 0; i < metadata.size(); i++) {
            if (!(metadata.get(i).getValue() instanceof ItemStack item))
                continue;
            ItemStack visual = visuals.decorate(item, null, false);
            if (visual == item)
                continue;
            metadata = new ArrayList<>(metadata);
            metadata.set(i, new EntityData<>(metadata.get(i).getIndex(), EntityDataTypes.ITEMSTACK, visual));
            packet.setEntityMetadata(metadata);
        }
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
        return VisualItems.getWeaponTitle(item);
    }
}

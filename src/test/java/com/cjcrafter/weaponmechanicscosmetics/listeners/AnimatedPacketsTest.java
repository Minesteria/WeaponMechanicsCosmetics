/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.listeners;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.HandView;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.HandViews;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.TestWeapons;
import com.cjcrafter.weaponmechanicscosmetics.animation.render.WeaponAnimation;
import com.cjcrafter.weaponmechanicscosmetics.config.ThirdPersonPose.PoseOverride;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemCustomModelData;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.PacketEventsImplHelper;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetCursorItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Passes real packets with animated weapons through PacketEvents.
 */
class AnimatedPacketsTest {

    private static final int SHOOTER = 7;
    private static final ChannelFrame FRAME = new ChannelFrame(5, 4, 0, 0, 2);
    private static final List<Float> FRAME_FLOATS = List.of(0f, 5f, 4f, 0f, 0f, 2f);

    private static final HandViews VIEWS = new HandViews();
    private static WeaponAnimation animation;
    private static boolean hasPose;
    private static CrossbowPacketListener listener;

    private final List<PacketWrapper<?>> sent = new ArrayList<>();
    private User shooter;
    private User viewer;

    @BeforeAll
    static void setup() throws Exception {
        TestWeapons.setupPacketEvents();
        animation = TestWeapons.createAnimation();
        listener = new CrossbowPacketListener(VIEWS, title -> title.equals("Pistol") ? animation : null) {
            @Override
            boolean isPlayer(int entityId) {
                return entityId == SHOOTER;
            }

            @Override
            boolean isAnimating() {
                return true;
            }

            @Override
            @Nullable PoseOverride findPose(int entityId, boolean isMainHand, @Nullable String weaponTitle) {
                return hasPose && "Pistol".equals(weaponTitle) ? new PoseOverride(ItemConsumable.Animation.BOW, null) : null;
            }
        };
        PacketEvents.getAPI().getEventManager().registerListener(listener, PacketListenerPriority.NORMAL);
    }

    @AfterAll
    static void cleanup() {
        PacketEvents.setAPI(null);
    }

    @BeforeEach
    void reset() {
        hasPose = false;
        shooter = createUser(SHOOTER);
        viewer = createUser(1);
        setView(true, null);
        setView(false, null);
    }

    private User createUser(int entityId) {
        User user = new User(new EmbeddedChannel(), ConnectionState.PLAY, ClientVersion.V_26_3, new UserProfile(UUID.randomUUID(), "user")) {
            @Override
            public void sendPacketSilently(PacketWrapper<?> wrapper) {
                sent.add(wrapper);
            }
        };
        user.setEntityId(entityId);
        return user;
    }

    private static void setView(boolean isMainHand, @Nullable HandView view) {
        TestWeapons.setView(VIEWS, SHOOTER, isMainHand, view);
    }

    private static ByteBuf encode(PacketWrapper<?> packet) {
        ByteBuf buffer = Unpooled.buffer();
        packet.buffer = buffer;
        packet.writeVarInt(packet.getNativePacketId());
        packet.write();
        return buffer;
    }

    private static <T extends PacketWrapper<?>> T send(User user, T packet) throws Exception {
        ByteBuf buffer = encode(packet);
        var event = PacketEventsImplHelper.handleClientBoundPacket(user.getChannel(), user, null, buffer, false);
        assertFalse(event.isCancelled());
        event.getTasksAfterSend().forEach(Runnable::run);

        packet.buffer = buffer;
        packet.readVarInt();
        packet.read();
        assertFalse(buffer.isReadable(), "leftover bytes");
        return packet;
    }

    private static List<Float> floats(ItemStack item) {
        return item.getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS).map(ItemCustomModelData::getFloats).orElse(List.of());
    }

    @Test
    void setSlotKeepsStateIdAndSlot() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 3, FRAME));
        ItemStack weapon = TestWeapons.createItem("Pistol", 17);

        WrapperPlayServerSetSlot held = send(shooter, new WrapperPlayServerSetSlot(0, 1234, 39, weapon));
        assertEquals(0, held.getWindowId());
        assertEquals(1234, held.getStateId());
        assertEquals(39, held.getSlot());
        assertEquals(FRAME_FLOATS, floats(held.getItem()));
        assertEquals(List.of(), floats(weapon));

        // Another weapon with the same title, which is not in the hand
        for (int slot : new int[]{36, 40, 45, 12})
            assertEquals(List.of(), floats(send(shooter, new WrapperPlayServerSetSlot(0, 1, slot, weapon)).getItem()), "slot " + slot);
        assertEquals(List.of(), floats(send(viewer, new WrapperPlayServerSetSlot(0, 1, 39, weapon)).getItem()));
    }

    @Test
    void offHandHasItsOwnFrame() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 0, FRAME));
        setView(false, TestWeapons.createView("Pistol", animation, HandView.OFF_HAND_SLOT, new ChannelFrame(1, 0, 0, 0, 0)));
        ItemStack weapon = TestWeapons.createItem("Pistol", 17);
        assertEquals(List.of(0f, 1f), floats(send(shooter, new WrapperPlayServerSetSlot(0, 1, 45, weapon)).getItem()));
        assertEquals(List.of(0f, 1f), floats(send(shooter, new WrapperPlayServerSetPlayerInventory(40, weapon)).getStack()));
        assertEquals(FRAME_FLOATS, floats(send(shooter, new WrapperPlayServerSetPlayerInventory(0, weapon)).getStack()));
    }

    @Test
    void windowsOnlyChangeTheHeldWeapon() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 3, FRAME));

        // A chest with 27 slots, followed by the inventory
        List<ItemStack> items = new ArrayList<>(Collections.nCopies(63, ItemStack.EMPTY));
        items.set(0, TestWeapons.createItem("Pistol", 1, "Test_Suppressor"));
        items.set(54 + 3, TestWeapons.createItem("Pistol", 17));
        items.set(54 + 4, TestWeapons.createItem("Pistol", 17));
        WrapperPlayServerWindowItems window = send(shooter, new WrapperPlayServerWindowItems(5, 99, items, TestWeapons.createItem("Pistol", 2, "Test_Red_Dot")));

        assertEquals(5, window.getWindowId());
        assertEquals(99, window.getStateId());
        assertEquals(63, window.getItems().size());
        assertEquals(FRAME_FLOATS, floats(window.getItems().get(57)));
        assertEquals(List.of(), floats(window.getItems().get(58)));
        assertEquals(List.of("stock", "suppressor"), window.getItems().get(0).getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS).orElseThrow().getStrings());
        assertEquals(List.of("red_dot"), window.getCarriedItem().orElseThrow().getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS).orElseThrow().getStrings());

        // The size of the window is needed to know what is held
        assertEquals(FRAME_FLOATS, floats(send(shooter, new WrapperPlayServerSetSlot(5, 100, 57, TestWeapons.createItem("Pistol", 16))).getItem()));
        assertEquals(List.of(), floats(send(shooter, new WrapperPlayServerSetSlot(6, 100, 57, TestWeapons.createItem("Pistol", 16))).getItem()));
        assertEquals(List.of(), floats(send(shooter, new WrapperPlayServerSetCursorItem(TestWeapons.createItem("Pistol", 16))).getStack()));
    }

    @Test
    void otherItemsKeepTheirExactBytes() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 0, FRAME));
        ItemStack legacy = TestWeapons.createItem("AK_47", 30, "Test_Red_Dot");
        ItemStack stone = ItemStack.builder().type(ItemTypes.STONE).amount(3).build();
        List<PacketWrapper<?>> packets = List.of(new WrapperPlayServerSetSlot(0, 8, 36, legacy), new WrapperPlayServerSetPlayerInventory(0, stone),
            new WrapperPlayServerSetCursorItem(legacy), new WrapperPlayServerWindowItems(0, 8, List.of(stone, legacy, ItemStack.EMPTY), stone));

        for (PacketWrapper<?> packet : packets) {
            ByteBuf buffer = encode(packet);
            byte[] before = ByteBufUtil.getBytes(buffer);
            var event = PacketEventsImplHelper.handleClientBoundPacket(shooter.getChannel(), shooter, null, buffer, false);
            assertNull(event.getLastUsedWrapper(), "must not be encoded again");
            assertArrayEquals(before, ByteBufUtil.getBytes(buffer));
        }
    }

    @Test
    void creativeItemsAreRestored() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 0, FRAME));
        ItemStack real = TestWeapons.createItem("Pistol", 17, "Test_Red_Dot");
        ItemStack visual = send(shooter, new WrapperPlayServerSetSlot(0, 1, 36, real)).getItem();
        assertEquals(FRAME_FLOATS, floats(visual));

        WrapperPlayClientCreativeInventoryAction packet = new WrapperPlayClientCreativeInventoryAction(37, visual);
        ByteBuf buffer = encode(packet);
        PacketEventsImplHelper.handleServerBoundPacket(shooter.getChannel(), shooter, null, buffer, false);
        packet.buffer = buffer;
        packet.readVarInt();
        packet.read();
        assertEquals(37, packet.getSlot());
        assertEquals(real, packet.getItemStack());

        // The server thinks that the client already has this item, so nothing else would remove the frame
        assertEquals(1, sent.size());
        WrapperPlayServerSetPlayerInventory update = (WrapperPlayServerSetPlayerInventory) sent.getFirst();
        assertEquals(1, update.getSlot());
        assertEquals(List.of(), floats(update.getStack()));
    }

    @Test
    void creativeItemsKeepTheFrameOfTheirSlot() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 0, FRAME));
        ItemStack visual = send(shooter, new WrapperPlayServerSetSlot(0, 1, 36, TestWeapons.createItem("Pistol", 17))).getItem();
        for (int slot : new int[]{36, -1}) { // the second one drops the item
            ByteBuf buffer = encode(new WrapperPlayClientCreativeInventoryAction(slot, visual));
            PacketEventsImplHelper.handleServerBoundPacket(shooter.getChannel(), shooter, null, buffer, false);
        }
        assertEquals(1, sent.size());
        assertEquals(FRAME_FLOATS, floats(((WrapperPlayServerSetPlayerInventory) sent.getFirst()).getStack()));
    }

    @Test
    void poseAndFrameAreCombined() throws Exception {
        hasPose = true;
        setView(true, TestWeapons.createView("Pistol", animation, 0, FRAME));
        ItemStack weapon = TestWeapons.createItem("Pistol", 17);

        WrapperPlayServerEntityEquipment packet = send(viewer, new WrapperPlayServerEntityEquipment(SHOOTER, List.of(new Equipment(EquipmentSlot.MAIN_HAND, weapon))));
        ItemStack shown = packet.getEquipment().get(0).getItem();
        assertTrue(shown.hasComponent(ComponentTypes.CONSUMABLE));
        assertEquals(FRAME_FLOATS, floats(shown));
        assertEquals(1, sent.size(), "starts the pose");

        // The next frame has the same pose, so it isn't started again
        sent.clear();
        listener.sendHand(viewer, SHOOTER, true, weapon, false);
        ((EmbeddedChannel) viewer.getChannel()).runPendingTasks();
        assertEquals(1, sent.size());
        WrapperPlayServerEntityEquipment frame = assertInstanceOf(WrapperPlayServerEntityEquipment.class, sent.get(0));
        assertTrue(frame.getEquipment().get(0).getItem().hasComponent(ComponentTypes.CONSUMABLE));
        assertFalse(weapon.hasComponent(ComponentTypes.CONSUMABLE));
    }

    @Test
    void hiddenItemsStayHidden() throws Exception {
        setView(true, TestWeapons.createView("Pistol", animation, 0, FRAME, viewer.getUUID()));
        User other = createUser(2);
        for (ItemStack item : List.of(TestWeapons.createItem("Pistol", 17), TestWeapons.createItem("AK_47", 30))) {
            boolean isAnimated = floats(send(other, new WrapperPlayServerEntityEquipment(SHOOTER, List.of(new Equipment(EquipmentSlot.MAIN_HAND, item)))).getEquipment().get(0).getItem()).equals(FRAME_FLOATS);
            ItemStack shown = send(viewer, new WrapperPlayServerEntityEquipment(SHOOTER, List.of(new Equipment(EquipmentSlot.MAIN_HAND, item)))).getEquipment().get(0).getItem();
            assertEquals(isAnimated, isInvisible(shown));
            assertFalse(shown.isEmpty(), "an empty hand would lower the arm");
        }

        // Poses can replace the item, and later frames are sent separately
        hasPose = true;
        ItemStack weapon = TestWeapons.createItem("Pistol", 17);
        ItemStack posed = send(viewer, new WrapperPlayServerEntityEquipment(SHOOTER, List.of(new Equipment(EquipmentSlot.MAIN_HAND, weapon)))).getEquipment().get(0).getItem();
        assertTrue(isInvisible(posed) && posed.hasComponent(ComponentTypes.CONSUMABLE));

        sent.clear();
        listener.sendHand(viewer, SHOOTER, true, weapon, true);
        ((EmbeddedChannel) viewer.getChannel()).runPendingTasks();
        ItemStack frame = assertInstanceOf(WrapperPlayServerEntityEquipment.class, sent.get(0)).getEquipment().get(0).getItem();
        assertTrue(isInvisible(frame) && frame.hasComponent(ComponentTypes.CONSUMABLE));
    }

    private static boolean isInvisible(ItemStack item) {
        return item.getComponent(ComponentTypes.ITEM_MODEL).map(model -> model.getModelLocation().toString()).orElse("").equals("minecraft:air");
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.listeners;

import com.cjcrafter.weaponmechanicscosmetics.config.ThirdPersonPose.PoseOverride;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.PacketEventsImplHelper;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import io.github.retrooper.packetevents.impl.netty.BuildData;
import io.github.retrooper.packetevents.impl.netty.factory.NettyPacketEventsBuilder;
import io.github.retrooper.packetevents.impl.netty.manager.player.PlayerManagerAbstract;
import io.github.retrooper.packetevents.impl.netty.manager.protocol.ProtocolManagerAbstract;
import io.github.retrooper.packetevents.impl.netty.manager.server.ServerManagerAbstract;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Encodes real 26.3 packets, and passes them through PacketEvents.
 */
class CrossbowPacketListenerTest {

    private static final int SHOOTER = 7;
    private static final PoseOverride BOW = new PoseOverride(ItemConsumable.Animation.BOW, null);

    private record Sent(User viewer, int entityId, byte flags) {
    }

    private static final List<Sent> SENT = new ArrayList<>();
    private static final Map<String, PoseOverride> POSES = new HashMap<>();
    private static final CrossbowPacketListener LISTENER = new CrossbowPacketListener() {
        @Override
        boolean isPlayer(int entityId) {
            return entityId == SHOOTER;
        }

        @Override
        @Nullable PoseOverride findPose(int entityId, boolean isMainHand, @Nullable String weaponTitle) {
            return POSES.get(weaponTitle);
        }
    };

    private User viewer;

    @BeforeAll
    static void setup() {
        PacketEvents.setAPI(NettyPacketEventsBuilder.buildNoCache(new BuildData("test"), null, new ProtocolManagerAbstract() {
            @Override
            public com.github.retrooper.packetevents.protocol.ProtocolVersion getPlatformVersion() {
                return com.github.retrooper.packetevents.protocol.ProtocolVersion.UNKNOWN;
            }
        }, new ServerManagerAbstract() {
            @Override
            public ServerVersion getVersion() {
                return ServerVersion.V_26_3;
            }
        }, new PlayerManagerAbstract() {
            @Override
            public int getPing(Object player) {
                return 0;
            }

            @Override
            public Object getChannel(Object player) {
                return null;
            }
        }));
        com.github.retrooper.packetevents.protocol.packettype.PacketType.prepare();
        PacketEvents.getAPI().getEventManager().registerListener(LISTENER, PacketListenerPriority.NORMAL);
    }

    @AfterAll
    static void cleanup() {
        PacketEvents.setAPI(null);
    }

    @BeforeEach
    void reset() {
        SENT.clear();
        POSES.clear();
        viewer = createViewer(1);
    }

    private static User createViewer(int entityId) {
        User user = new User(new EmbeddedChannel(), ConnectionState.PLAY, ClientVersion.V_26_3, new UserProfile(UUID.randomUUID(), "viewer")) {
            @Override
            public void sendPacketSilently(PacketWrapper<?> wrapper) {
                WrapperPlayServerEntityMetadata packet = (WrapperPlayServerEntityMetadata) wrapper;
                assertEquals(1, packet.getEntityMetadata().size());
                assertEquals(8, packet.getEntityMetadata().get(0).getIndex());
                SENT.add(new Sent(this, packet.getEntityId(), (byte) packet.getEntityMetadata().get(0).getValue()));
            }

            @Override
            public void sendPacket(PacketWrapper<?> wrapper) {
                fail("Must be sent silently, or the listener handles its own packets");
            }
        };
        user.setEntityId(entityId);
        return user;
    }

    private static PacketSendEvent send(User viewer, PacketWrapper<?> packet) throws Exception {
        ByteBuf buffer = Unpooled.buffer();
        packet.buffer = buffer;
        packet.writeVarInt(packet.getNativePacketId());
        packet.write();

        PacketSendEvent event = PacketEventsImplHelper.handleClientBoundPacket(viewer.getChannel(), viewer, null, buffer, false);
        event.getTasksAfterSend().forEach(Runnable::run);

        // Read what was really written to the viewer's buffer
        packet.buffer = buffer;
        packet.readVarInt();
        packet.read();
        assertFalse(buffer.isReadable(), "leftover bytes");
        return event;
    }

    private static List<EntityData<?>> sendMetadata(User viewer, int entityId, EntityData<?>... metadata) throws Exception {
        WrapperPlayServerEntityMetadata packet = new WrapperPlayServerEntityMetadata(entityId, List.of(metadata));
        send(viewer, packet);
        assertEquals(entityId, packet.getEntityId());
        return packet.getEntityMetadata();
    }

    private static ItemStack sendItem(User viewer, int entityId, EquipmentSlot slot, ItemStack item) throws Exception {
        WrapperPlayServerEntityEquipment packet = new WrapperPlayServerEntityEquipment(entityId, List.of(new Equipment(slot, item)));
        send(viewer, packet);
        return packet.getEquipment().get(0).getItem();
    }

    private static ItemStack createWeapon(String title) {
        NBTCompound values = new NBTCompound();
        values.setTag("weaponmechanics:weapon-title", new NBTString(title));
        NBTCompound customData = new NBTCompound();
        customData.setTag("PublicBukkitValues", values);
        return ItemStack.builder().type(ItemTypes.FEATHER).amount(1).component(ComponentTypes.CUSTOM_DATA, customData).build();
    }

    private static EntityData<Byte> flags(int flags) {
        return new EntityData<>(8, EntityDataTypes.BYTE, (byte) flags);
    }

    @Test
    void readsWeaponTitle() {
        assertEquals("AK_47", CrossbowPacketListener.getWeaponTitle(createWeapon("AK_47")));
        assertNull(CrossbowPacketListener.getWeaponTitle(ItemStack.builder().type(ItemTypes.FEATHER).amount(1).build()));
        assertNull(CrossbowPacketListener.getWeaponTitle(ItemStack.EMPTY));
    }

    @Test
    void showsWeaponInPose() throws Exception {
        POSES.put("AK_47", BOW);
        ItemStack weapon = createWeapon("AK_47");
        ItemStack shown = sendItem(viewer, SHOOTER, EquipmentSlot.MAIN_HAND, weapon);

        ItemConsumable consumable = shown.getComponent(ComponentTypes.CONSUMABLE).orElseThrow();
        assertEquals(ItemConsumable.Animation.BOW, consumable.getAnimation());
        assertEquals("AK_47", CrossbowPacketListener.getWeaponTitle(shown));
        assertFalse(weapon.hasComponent(ComponentTypes.CONSUMABLE));
        assertEquals(List.of(new Sent(viewer, SHOOTER, (byte) 1)), SENT);

        // The same item is sent for every shot, but the pose does not restart
        sendItem(viewer, SHOOTER, EquipmentSlot.MAIN_HAND, weapon);
        assertEquals(1, SENT.size());
    }

    @Test
    void stopsPoseWhenWeaponIsPutAway() throws Exception {
        POSES.put("AK_47", BOW);
        sendItem(viewer, SHOOTER, EquipmentSlot.OFF_HAND, createWeapon("AK_47"));
        sendItem(viewer, SHOOTER, EquipmentSlot.OFF_HAND, ItemStack.EMPTY);
        assertEquals(List.of(new Sent(viewer, SHOOTER, (byte) 3), new Sent(viewer, SHOOTER, (byte) 0)), SENT);
    }

    @Test
    void overrideItemIsNotShared() throws Exception {
        ItemStack override = ItemStack.builder().type(ItemTypes.CROSSBOW).amount(1).build();
        POSES.put("AK_47", new PoseOverride(ItemConsumable.Animation.CROSSBOW, override));

        ItemStack shown = sendItem(viewer, SHOOTER, EquipmentSlot.MAIN_HAND, createWeapon("AK_47"));
        assertEquals(ItemTypes.CROSSBOW, shown.getType());
        assertTrue(shown.hasComponent(ComponentTypes.CONSUMABLE));
        assertFalse(override.hasComponent(ComponentTypes.CONSUMABLE), "the item from the config was modified");
    }

    @Test
    void preservesUnrelatedMetadata() throws Exception {
        POSES.put("AK_47", BOW);
        sendItem(viewer, SHOOTER, EquipmentSlot.MAIN_HAND, createWeapon("AK_47"));

        List<EntityData<?>> metadata = sendMetadata(viewer, SHOOTER,
            new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x22), flags(4), new EntityData<>(9, EntityDataTypes.FLOAT, 13.5f));

        assertEquals(3, metadata.size());
        assertEquals((byte) 0x22, metadata.get(0).getValue());
        assertEquals((byte) 0b101, metadata.get(1).getValue(), "keeps the riptide flag");
        assertEquals(13.5f, metadata.get(2).getValue());
    }

    @Test
    void viewersAreIndependent() throws Exception {
        POSES.put("AK_47", BOW);
        User other = createViewer(2);
        sendItem(viewer, SHOOTER, EquipmentSlot.MAIN_HAND, createWeapon("AK_47"));

        assertEquals((byte) 1, sendMetadata(viewer, SHOOTER, flags(0)).get(0).getValue());
        assertEquals((byte) 0, sendMetadata(other, SHOOTER, flags(0)).get(0).getValue());
    }

    @Test
    void ignoresReceiverAndOtherEntityIds() throws Exception {
        POSES.put("AK_47", BOW);
        User shooter = createViewer(SHOOTER);

        // Negative ids are used by the fake entities of other plugins
        for (int entityId : new int[]{-SHOOTER, 0, 99, Integer.MIN_VALUE}) {
            assertFalse(sendItem(viewer, entityId, EquipmentSlot.MAIN_HAND, createWeapon("AK_47")).hasComponent(ComponentTypes.CONSUMABLE));
            assertEquals((byte) 3, sendMetadata(viewer, entityId, flags(3)).get(0).getValue());
        }
        assertFalse(sendItem(shooter, SHOOTER, EquipmentSlot.MAIN_HAND, createWeapon("AK_47")).hasComponent(ComponentTypes.CONSUMABLE));
        assertEquals((byte) 1, sendMetadata(shooter, SHOOTER, flags(1)).get(0).getValue());
        assertTrue(SENT.isEmpty());
    }
}

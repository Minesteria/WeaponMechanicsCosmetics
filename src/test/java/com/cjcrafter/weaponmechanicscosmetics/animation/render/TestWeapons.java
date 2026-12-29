/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.CompatConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ClipRoutes;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.nbt.NBTByteArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTInt;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import io.github.retrooper.packetevents.impl.netty.BuildData;
import io.github.retrooper.packetevents.impl.netty.factory.NettyPacketEventsBuilder;
import io.github.retrooper.packetevents.impl.netty.manager.player.PlayerManagerAbstract;
import io.github.retrooper.packetevents.impl.netty.manager.protocol.ProtocolManagerAbstract;
import io.github.retrooper.packetevents.impl.netty.manager.server.ServerManagerAbstract;

import me.deecaad.weaponmechanics.weapon.trigger.Trigger;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Animated weapons and their items for tests.
 */
public final class TestWeapons {

    private TestWeapons() {
    }

    public static void setupPacketEvents() {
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
    }

    public static Path resource(String name) throws Exception {
        return Path.of(TestWeapons.class.getResource("/animation/" + name).toURI());
    }

    /**
     * The pistol from the test resources, with a light/laser.
     */
    public static RuntimeMap loadMap() throws Exception {
        String json = Files.readString(resource("pistol-map.json"));
        json = json.replace("\"channels\": {", "\"channels\": {\"rail_on\": {\"component\": \"minecraft:custom_model_data\", \"type\": \"flags\", \"index\": 0},");
        json = json.replace("\"slots\": {", "\"slots\": {\"rail\": {\"index\": 2, \"attachments\": {\"Test_Laser\": \"laser\"}},");
        Path file = Files.createTempFile("map", ".json");
        try {
            Files.writeString(file, json);
            return RuntimeMap.load(file);
        } finally {
            Files.delete(file);
        }
    }

    public static WeaponAnimation createAnimation() throws Exception {
        FireProfile profile = new FireProfile(true, 5, 4, 0, 1.0, 0.6, true,
            EnumSet.of(Role.SLIDE, Role.TRIGGER, Role.CASING, Role.MAGAZINE), Map.of(), null);
        return createAnimation(loadMap(), MotionSet.load(resource("pistol-motion.json")), profile, Map.of(), null);
    }

    public static WeaponAnimation createAnimation(RuntimeMap map, MotionSet motions, FireProfile profile, Map<String, FoleySound> foley, Trigger deviceTrigger) {
        return new WeaponAnimation(map, motions, ClipRoutes.DEFAULT, profile, Map.of(), null, foley, 48.0, deviceTrigger, false, CompatConfig.NONE);
    }

    /**
     * The files of the finished G19, where strings start at 1, and attachments are written with their titles.
     */
    public static Path g19v1() throws Exception {
        return Path.of(TestWeapons.class.getResource("/render/G19_v1/runtime-map.json").toURI());
    }

    public static Path g19(String name) throws Exception {
        return Path.of(TestWeapons.class.getResource("/render/G19_Gen6/" + name).toURI());
    }

    public static HandView createView(String title, WeaponAnimation animation, int slot, ChannelFrame frame, UUID... hiddenTo) {
        HandView view = new HandView(title, animation, slot, frame, false, false, ConcurrentHashMap.newKeySet());
        view.hiddenTo().addAll(java.util.List.of(hiddenTo));
        return view;
    }

    public static void setView(HandViews views, int entityId, boolean mainHand, HandView view) {
        views.set(entityId, mainHand, view);
    }

    public static ItemStack createItem(String title, int ammo, String... attachments) {
        NBTCompound values = new NBTCompound();
        values.setTag("weaponmechanics:weapon-title", new NBTString(title));
        values.setTag("weaponmechanics:ammo-left", new NBTInt(ammo));
        if (attachments.length > 0) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                for (String attachment : attachments) {
                    byte[] text = attachment.getBytes(StandardCharsets.UTF_8);
                    out.writeInt(text.length);
                    out.write(text);
                }
            } catch (IOException ex) {
                throw new AssertionError(ex);
            }
            values.setTag("weaponmechanics:attachments", new NBTByteArray(bytes.toByteArray()));
        }
        NBTCompound customData = new NBTCompound();
        customData.setTag("PublicBukkitValues", values);
        return ItemStack.builder().type(ItemTypes.FEATHER).amount(1).component(ComponentTypes.CUSTOM_DATA, customData).build();
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.color.Color;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemCustomModelData;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.nbt.NBTByteArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VisualItemsTest {

    private static final ChannelFrame FRAME = new ChannelFrame(5, 4, 0, 0, 2);
    private static WeaponAnimation animation;
    private static VisualItems visuals;

    @BeforeAll
    static void setup() throws Exception {
        TestWeapons.setupPacketEvents();
        animation = TestWeapons.createAnimation();
        visuals = new VisualItems(title -> title.equals("Pistol") ? animation : null);
    }

    @AfterAll
    static void cleanup() {
        PacketEvents.setAPI(null);
    }

    private static ItemCustomModelData modelData(ItemStack item) {
        return item.getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS).orElseThrow();
    }

    @Test
    void ignoresOtherWeapons() {
        ItemStack legacy = TestWeapons.createItem("AK_47", 30, "Test_Red_Dot");
        assertSame(legacy, visuals.decorate(legacy, TestWeapons.createView("Pistol", animation, 0, FRAME), true));
        assertSame(ItemStack.EMPTY, visuals.decorate(ItemStack.EMPTY, null, true));

        // Missing values already look like an idle weapon without attachments
        ItemStack idle = TestWeapons.createItem("Pistol", 17);
        assertSame(idle, visuals.decorate(idle, null, true));
    }

    @Test
    void neverMutatesTheSource() {
        ItemStack source = TestWeapons.createItem("Pistol", 17, "Test_Red_Dot");
        source.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, new ItemCustomModelData(List.of(3f), List.of(), List.of(), List.of()));
        ItemStack before = source.copy();
        NBTCompound nbt = source.getComponent(ComponentTypes.CUSTOM_DATA).orElseThrow().copy();

        ItemStack visual = visuals.decorate(source, TestWeapons.createView("Pistol", animation, 0, FRAME), true);
        assertNotSame(source, visual);
        assertEquals(before, source);
        assertEquals(nbt, source.getComponent(ComponentTypes.CUSTOM_DATA).orElseThrow());
    }

    @Test
    void keepsExistingModelData() {
        ItemStack source = TestWeapons.createItem("Pistol", 17, "Test_Suppressor");
        source.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, new ItemCustomModelData(
            List.of(3f, 0f, 0f, 0f, 0f, 0f, 77f), List.of(false, true), List.of("a", "b", "c", "extra"), List.of(new Color(1, 2, 3))));

        ItemCustomModelData data = modelData(visuals.decorate(source, TestWeapons.createView("Pistol", animation, 0, FRAME), false));
        assertEquals(List.of(3f, 5f, 4f, 0f, 0f, 2f, 77f), data.getFloats());
        assertEquals(List.of(false, true), data.getFlags());
        assertEquals(List.of("stock", "suppressor", "stock", "extra"), data.getStrings());
        assertEquals(List.of(new Color(1, 2, 3)), data.getColors());
    }

    @Test
    void padsOnlyAsNeeded() {
        ItemStack item = TestWeapons.createItem("Pistol", 17, "Unknown", "Test_Suppressor");
        ItemCustomModelData data = modelData(visuals.decorate(item, TestWeapons.createView("Pistol", animation, 0, new ChannelFrame(0, 2, 0, 0, 0)), false));
        assertEquals(List.of(0f, 0f, 2f), data.getFloats());
        assertEquals(List.of("stock", "suppressor"), data.getStrings());
        assertEquals(List.of(), data.getFlags());
    }

    @Test
    void showsDevice() {
        ItemStack item = TestWeapons.createItem("Pistol", 17, "Test_Laser");
        ItemCustomModelData data = modelData(VisualItems.decorate(item, animation.getMap(), animation.getCompat(),
            WeaponParts.of(animation.getMap(), List.of("Test_Laser")), ChannelFrame.IDLE, true, false, false));
        assertEquals(List.of(true), data.getFlags());
        assertEquals(List.of("stock", "stock", "laser"), data.getStrings());
        assertEquals(List.of(), data.getFloats());
    }

    @Test
    void finalLayoutHasNoFlashAndCasing() throws Exception {
        RuntimeMap map = RuntimeMap.load(TestWeapons.g19("runtime-map.json"));
        ItemStack item = TestWeapons.createItem("G19_Gen6", 17);
        ItemCustomModelData data = modelData(VisualItems.decorate(item, map, animation.getCompat(), WeaponParts.of(map, List.of("G19_Red_Dot", "G19_Fast_Mag")),
            new ChannelFrame(150, 6, 0, 1, 2, 5, 4), true, true, false));
        assertEquals(List.of(0f, 150f, 6f, 1f, 5f), data.getFloats());
        assertEquals(List.of(false, true, true), data.getFlags());
        assertEquals(List.of("", "G19_Red_Dot", "stock", "stock", "G19_Fast_Mag"), data.getStrings());
    }

    @Test
    void everyChannelComesFromTheMap() throws Exception {
        RuntimeMap map = RuntimeMap.load(TestWeapons.g19v1());
        WeaponParts parts = WeaponParts.of(map, List.of("G19_Red_Dot", "G19_Laser", "Other_Weapon_Part"));
        ItemStack item = TestWeapons.createItem("G19_Gen6", 17);
        item.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, new ItemCustomModelData(List.of(3f), List.of(true), List.of("skin"), List.of()));
        ItemCustomModelData data = modelData(VisualItems.decorate(item, map, animation.getCompat(), parts,
            new ChannelFrame(150, 6, 0, 1, 2, 5, 4), true, true, false));

        // pose, slide, trigger, kick, flash, casing. Index 0 of every list belongs to others
        assertEquals(List.of(3f, 150f, 6f, 1f, 5f, 2f, 4f), data.getFloats());
        assertEquals(List.of(true, true, true), data.getFlags());
        assertEquals(List.of("skin", "G19_Red_Dot", "stock", "G19_Laser"), data.getStrings());
    }

    @Test
    void realLayoutPadsWithNeutralValues() throws Exception {
        RuntimeMap map = RuntimeMap.load(TestWeapons.g19("runtime-map.json"));
        ItemStack item = TestWeapons.createItem("G19_Gen6", 17);
        assertSame(item, VisualItems.decorate(item, map, animation.getCompat(), WeaponParts.of(map, List.of()), ChannelFrame.IDLE, false, false, true));

        ItemCustomModelData data = modelData(VisualItems.decorate(item, map, animation.getCompat(), WeaponParts.of(map, List.of("G19_Suppressor")),
            ChannelFrame.IDLE, false, true, false));
        assertEquals(List.of(), data.getFloats());
        assertEquals(List.of(false, false, true), data.getFlags());
        assertEquals(List.of("", "stock", "G19_Suppressor"), data.getStrings());
    }

    @Test
    void hiddenItemsKeepEverythingButTheModel() {
        ItemStack item = TestWeapons.createItem("Pistol", 17);
        ItemStack before = item.copy();
        ItemStack hidden = VisualItems.hide(item);
        assertEquals("minecraft:air", hidden.getComponent(ComponentTypes.ITEM_MODEL).orElseThrow().getModelLocation().toString());
        assertEquals(item.getType(), hidden.getType());
        assertEquals(before, item);
        assertSame(ItemStack.EMPTY, VisualItems.hide(ItemStack.EMPTY));
    }

    @Test
    void frameIsOnlyForTheHeldTitle() {
        ItemStack item = TestWeapons.createItem("Pistol", 17);
        assertSame(item, visuals.decorate(item, TestWeapons.createView("Other", animation, 0, FRAME), true));
    }

    @Test
    void creativeClientsGiveBackTheRealItem() {
        ItemStack plain = TestWeapons.createItem("Pistol", 17, "Test_Red_Dot");
        ItemStack skinned = plain.copy();
        skinned.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, new ItemCustomModelData(List.of(3f), List.of(true), List.of("skin"), List.of(new Color(4, 5, 6))));

        for (ItemStack real : List.of(plain, skinned)) {
            ItemStack visual = visuals.decorate(real, TestWeapons.createView("Pistol", animation, 0, FRAME), true);
            assertNotEquals(real, visual);
            assertEquals(real, VisualItems.restore(visual));
            assertSame(real, VisualItems.restore(real));
        }
    }

    @Test
    void ignoresCorruptAttachments() {
        NBTCompound values = new NBTCompound();
        for (byte[] bytes : List.of(new byte[]{1, 2}, new byte[]{0x7f, 0, 0, 0, 1}, new byte[]{-1, -1, -1, -1})) {
            values.setTag("weaponmechanics:attachments", new NBTByteArray(bytes));
            assertEquals(List.of(), VisualItems.getAttachments(values));
        }
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.CompatConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.CompatFactory;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import com.github.retrooper.packetevents.protocol.color.Color;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemCustomModelData;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemModel;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.nbt.NBTByte;
import com.github.retrooper.packetevents.protocol.nbt.NBTByteArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTFloat;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.nbt.NBTType;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Writes the animation channels to copies of items. The items passed to this class are never modified.
 */
public final class VisualItems {

    private static final String BUKKIT_VALUES = "PublicBukkitValues";
    private static final String WEAPON_TITLE = "weaponmechanics:weapon-title";
    private static final String ATTACHMENTS = "weaponmechanics:attachments";

    // Holds the original model data, see restore()
    private static final String ORIGINAL = "weaponmechanicscosmetics:original";

    private final Function<String, WeaponAnimation> animations;

    /**
     * @param animations Finds the animation of a weapon title, or null. Must be thread safe.
     */
    public VisualItems(@NotNull Function<String, WeaponAnimation> animations) {
        this.animations = animations;
    }

    /**
     * Returns how the item should look.
     *
     * @param view       The animated weapon that this item might be, or null when it is not held.
     * @param restorable Whether the client may send this item back to the server. Use true for items that
     *                   the receiver owns.
     * @return A decorated copy, or the same item when there is nothing to change.
     */
    public @NotNull ItemStack decorate(@NotNull ItemStack item, @Nullable HandView view, boolean restorable) {
        NBTCompound values = getBukkitValues(item);
        String title = getWeaponTitle(values);
        WeaponAnimation animation = title == null ? null : animations.apply(title);
        if (animation == null)
            return item;

        boolean isHeld = view != null && view.title().equals(title) && view.animation() == animation;
        return decorate(item, animation.getMap(), animation.getCompat(), WeaponParts.of(animation.getMap(), getAttachments(values)),
            isHeld ? view.frame() : ChannelFrame.IDLE, isHeld && view.deviceOn(), isHeld && view.hideSupportHand(), restorable);
    }

    static @NotNull ItemStack decorate(@NotNull ItemStack item, @NotNull RuntimeMap map, @NotNull CompatConfig compat, @NotNull WeaponParts parts,
                                       @NotNull ChannelFrame frame, boolean deviceOn, boolean hideSupportHand, boolean restorable) {
        ItemCustomModelData original = item.getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS).orElse(null);
        List<Float> floats = original == null ? new ArrayList<>() : new ArrayList<>(original.getFloats());
        List<Boolean> flags = original == null ? new ArrayList<>() : new ArrayList<>(original.getFlags());
        List<String> strings = original == null ? new ArrayList<>() : new ArrayList<>(original.getStrings());
        List<Color> colors = original == null ? List.of() : original.getColors();

        map.channels().forEach((name, channel) -> {
            switch (name) {
                case RuntimeMap.BODY -> set(floats, channel.index(), (float) frame.body(), 0f);
                case RuntimeMap.SLIDE -> set(floats, channel.index(), (float) frame.slide(), 0f);
                case RuntimeMap.MAG -> set(floats, channel.index(), (float) frame.mag(), 0f);
                case RuntimeMap.TRIGGER -> set(floats, channel.index(), (float) frame.trigger(), 0f);
                case RuntimeMap.FLASH -> set(floats, channel.index(), (float) frame.flash(), 0f);
                case RuntimeMap.KICK -> set(floats, channel.index(), (float) frame.kick(), 0f);
                case RuntimeMap.CASING -> set(floats, channel.index(), (float) frame.casing(), 0f);
                case RuntimeMap.RAIL_ON, RuntimeMap.RAIL_ACTIVE -> set(flags, channel.index(), deviceOn, false);
                case RuntimeMap.HIDE_SUPPORT_HAND -> set(flags, channel.index(), hideSupportHand, false);
                default -> {
                } // the legacy skin, and the slots below
            }
        });
        setParts(strings, map, parts);

        ItemCustomModelData visual = new ItemCustomModelData(floats, flags, strings, colors);
        if (!compat.hasTemplate() && (original == null ? floats.isEmpty() && flags.isEmpty() && strings.isEmpty() : original.equals(visual)))
            return item;

        ItemStack copy = item.copy();
        if (compat.hasTemplate())
            CompatFactory.applyTemplate(compat, copy);
        copy.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, visual);
        if (restorable)
            rememberOriginal(copy, item, original);
        return copy;
    }

    private static void setParts(List<String> strings, RuntimeMap map, WeaponParts parts) {
        // The values that look like an item without any strings. Indexes between the slots belong to others
        List<String> defaults = new ArrayList<>();
        List<String> values = new ArrayList<>();
        List<String> choices = parts.list();
        for (int i = 0; i < choices.size(); i++) {
            String name = WeaponParts.SLOTS.get(i);
            RuntimeMap.Slot slot = map.slots().get(name);
            if (slot == null)
                continue;
            while (defaults.size() <= slot.index()) {
                defaults.add("");
                values.add(null);
            }
            defaults.set(slot.index(), map.value(name, WeaponParts.STOCK));
            values.set(slot.index(), map.value(name, choices.get(i)));
        }

        // Only as long as needed
        int size = defaults.size();
        while (size > strings.size() && Objects.equals(values.get(size - 1) == null ? "" : values.get(size - 1), defaults.get(size - 1)))
            size--;
        for (int i = 0; i < size; i++) {
            if (i == strings.size())
                strings.add(defaults.get(i));
            if (values.get(i) != null)
                strings.set(i, values.get(i));
        }
    }

    private static final ItemModel INVISIBLE = new ItemModel(new ResourceLocation("minecraft", "air"));

    /**
     * Returns a copy that is not drawn. The client still raises the arm when the item has a pose.
     */
    public static @NotNull ItemStack hide(@NotNull ItemStack item) {
        if (item.isEmpty())
            return item;
        ItemStack copy = item.copy();
        copy.setComponent(ComponentTypes.ITEM_MODEL, INVISIBLE);
        return copy;
    }

    /**
     * Missing values have the default value on the client, so only pad when needed.
     */
    private static <T> void set(List<T> list, int index, T value, T defaultValue) {
        if (index >= list.size() && value.equals(defaultValue))
            return;
        while (list.size() <= index)
            list.add(defaultValue);
        list.set(index, value);
    }

    /**
     * Clients in creative mode send whole items to the server, which would turn visual copies into real
     * items. This remembers what has to be restored.
     */
    private static void rememberOriginal(ItemStack copy, ItemStack item, @Nullable ItemCustomModelData original) {
        NBTCompound tag = new NBTCompound();
        if (original != null) {
            NBTList<NBTFloat> floats = new NBTList<>(NBTType.FLOAT);
            original.getFloats().forEach(value -> floats.addTag(new NBTFloat(value)));
            byte[] flags = new byte[original.getFlags().size()];
            for (int i = 0; i < flags.length; i++)
                flags[i] = (byte) (original.getFlags().get(i) ? 1 : 0);
            NBTList<NBTString> strings = new NBTList<>(NBTType.STRING);
            original.getStrings().forEach(value -> strings.addTag(new NBTString(value)));

            tag.setTag("floats", floats);
            tag.setTag("flags", new NBTByteArray(flags));
            tag.setTag("strings", strings);
        } else {
            tag.setTag("none", new NBTByte((byte) 1));
        }

        // Templates may change the model
        ItemModel model = item.getComponent(ComponentTypes.ITEM_MODEL).orElse(null);
        if (!Objects.equals(model, copy.getComponent(ComponentTypes.ITEM_MODEL).orElse(null)))
            tag.setTag("item_model", new NBTString(model == null ? "" : model.getModelLocation().toString()));

        // NBT is shared with the source item, so it has to be copied first
        NBTCompound customData = copy.getComponent(ComponentTypes.CUSTOM_DATA).map(NBTCompound::copy).orElseGet(NBTCompound::new);
        customData.setTag(ORIGINAL, tag);
        copy.setComponent(ComponentTypes.CUSTOM_DATA, customData);
    }

    /**
     * Undoes {@link #decorate} for items which were sent by a client.
     *
     * @return The real item, or the same item when it was not decorated.
     */
    public static @NotNull ItemStack restore(@NotNull ItemStack item) {
        NBTCompound customData = item.getComponent(ComponentTypes.CUSTOM_DATA).orElse(null);
        if (customData == null || !(customData.getTagOrNull(ORIGINAL) instanceof NBTCompound tag))
            return item;

        ItemStack copy = item.copy();
        customData = customData.copy();
        customData.removeTag(ORIGINAL);
        if (customData.isEmpty())
            copy.getComponents().getPatches().remove(ComponentTypes.CUSTOM_DATA);
        else
            copy.setComponent(ComponentTypes.CUSTOM_DATA, customData);

        if (tag.getTagOrNull("item_model") instanceof NBTString model) {
            if (model.getValue().isEmpty())
                copy.getComponents().getPatches().remove(ComponentTypes.ITEM_MODEL);
            else
                copy.setComponent(ComponentTypes.ITEM_MODEL, new ItemModel(new ResourceLocation(model.getValue())));
        }

        if (tag.contains("none")) {
            copy.getComponents().getPatches().remove(ComponentTypes.CUSTOM_MODEL_DATA_LISTS);
            return copy;
        }

        // Written by the client, so don't trust the types
        List<Float> floats = new ArrayList<>();
        if (tag.getTagOrNull("floats") instanceof NBTList<?> list)
            list.getTags().forEach(value -> floats.add(value instanceof NBTFloat number ? number.getAsFloat() : 0f));
        List<Boolean> flags = new ArrayList<>();
        if (tag.getTagOrNull("flags") instanceof NBTByteArray array) {
            for (byte value : array.getValue())
                flags.add(value != 0);
        }
        List<String> strings = new ArrayList<>();
        if (tag.getTagOrNull("strings") instanceof NBTList<?> list)
            list.getTags().forEach(value -> strings.add(value instanceof NBTString string ? string.getValue() : ""));
        List<Color> colors = item.getComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS).map(ItemCustomModelData::getColors).orElse(List.of());
        copy.setComponent(ComponentTypes.CUSTOM_MODEL_DATA_LISTS, new ItemCustomModelData(floats, flags, strings, colors));
        return copy;
    }

    public static @Nullable String getWeaponTitle(@NotNull ItemStack item) {
        return getWeaponTitle(getBukkitValues(item));
    }

    private static @Nullable String getWeaponTitle(@Nullable NBTCompound values) {
        return values != null && values.getTagOrNull(WEAPON_TITLE) instanceof NBTString title ? title.getValue() : null;
    }

    private static @Nullable NBTCompound getBukkitValues(ItemStack item) {
        NBTCompound customData = item.getComponent(ComponentTypes.CUSTOM_DATA).orElse(null);
        return customData != null && customData.getTagOrNull(BUKKIT_VALUES) instanceof NBTCompound values ? values : null;
    }

    /**
     * Reads CustomTag.ATTACHMENTS, where every string is stored as its length and its UTF-8 bytes.
     */
    static @NotNull List<String> getAttachments(@Nullable NBTCompound values) {
        if (values == null || !(values.getTagOrNull(ATTACHMENTS) instanceof NBTByteArray array))
            return List.of();

        List<String> attachments = new ArrayList<>();
        ByteBuffer buffer = ByteBuffer.wrap(array.getValue());
        while (buffer.remaining() >= 4) {
            int length = buffer.getInt();
            if (length < 0 || length > buffer.remaining())
                break;
            attachments.add(new String(buffer.array(), buffer.position(), length, StandardCharsets.UTF_8));
            buffer.position(buffer.position() + length);
        }
        return attachments;
    }
}

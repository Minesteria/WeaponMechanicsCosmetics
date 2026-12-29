/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat;

import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a ModelEngine blueprint is used as a weapon. Coordinates are in Blockbench units, where the barrel points at -z.
 *
 * @param model       The id of the blueprint.
 * @param scale       The size of the model, where 1.0 is 16 units per block.
 * @param origin      The point of the blueprint which is at the center of the held item.
 * @param translation The third person translation of the held item, in pixels.
 * @param parts       The bones which are only visible when their choice is attached.
 * @param action      How far bones have moved when the slide or bolt is open.
 * @param hidden      Bones which are never visible, like the hand of the first person view.
 */
public record RigOptions(@NotNull String model, double scale, @NotNull Vec origin, @NotNull Vec translation,
                         @NotNull List<Part> parts, @NotNull Map<String, Vec> action, @NotNull Set<String> hidden) {

    /**
     * The order of the choices in an animation frame.
     */
    public static final List<String> SLOTS = List.of("optic", "muzzle", "rail", "magazine", "grip");

    private static final String SECTION = "Model_Engine.";

    public RigOptions {
        parts = List.copyOf(parts);
        action = Map.copyOf(action);
        hidden = Set.copyOf(hidden);
    }

    static @NotNull RigOptions parse(@NotNull SerializeData data) throws SerializerException {
        String model = data.of(SECTION + "Model").assertExists().get(String.class).get();
        double scale = data.of(SECTION + "Scale").assertRange(0.001, 100.0).getDouble().orElse(1.0);

        List<Part> parts = new ArrayList<>();
        for (String[] words : lines(data, "Parts", 3, "optic red_dot optic_red_dot")) {
            int slot = SLOTS.indexOf(words[0]);
            if (slot == -1)
                throw data.exception(SECTION + "Parts", "Unknown slot '" + words[0] + "', expected one of " + SLOTS);
            parts.add(new Part(slot, words[1], words[2]));
        }

        Map<String, Vec> action = new HashMap<>();
        for (String[] words : lines(data, "Action", 4, "slide 0 0 8"))
            action.put(words[0], vector(data, "Action", words, 1));

        Set<String> hidden = Set.copyOf(strings(data, "Hidden"));
        return new RigOptions(model, scale, vector(data, "Origin"), vector(data, "Translation"), parts, action, hidden);
    }

    private static List<String[]> lines(SerializeData data, String key, int words, String example) throws SerializerException {
        List<String[]> lines = new ArrayList<>();
        for (String line : strings(data, key)) {
            String[] split = line.trim().split("\\s+");
            if (split.length != words)
                throw data.exception(SECTION + key, "Expected " + words + " words like '" + example + "'", "Found value: " + line);
            lines.add(split);
        }
        return lines;
    }

    private static List<String> strings(SerializeData data, String key) {
        List<?> list = data.of(SECTION + key).get(List.class).orElse(List.of());
        return list.stream().map(String::valueOf).toList();
    }

    private static Vec vector(SerializeData data, String key) throws SerializerException {
        String value = data.of(SECTION + key).get(String.class).orElse("0 0 0").trim();
        return vector(data, key, value.split("\\s+"), 0);
    }

    private static Vec vector(SerializeData data, String key, String[] words, int from) throws SerializerException {
        try {
            if (words.length == from + 3)
                return new Vec(Float.parseFloat(words[from]), Float.parseFloat(words[from + 1]), Float.parseFloat(words[from + 2]));
        } catch (NumberFormatException ignore) {
            // same message as for the wrong amount of numbers
        }
        throw data.exception(SECTION + key, "Expected 3 numbers like '0 18 0'", "Found value: " + String.join(" ", words));
    }

    /**
     * Returns whether this bone may be visible, or null when it is a normal part of the weapon. This does not
     * include its parents.
     *
     * @param choices  The choice for each of {@link #SLOTS}, or "stock".
     * @param deviceOn Whether the light or laser is on. Affects bones named like a part, with "_on" or "_off" added.
     */
    public @Nullable Boolean isVisible(@NotNull String bone, @NotNull List<String> choices, boolean deviceOn) {
        if (hidden.contains(bone))
            return false;

        Boolean isVisible = null;
        for (Part part : parts) {
            if (bone.equals(part.bone + "_on"))
                return deviceOn;
            if (bone.equals(part.bone + "_off"))
                return !deviceOn;
            // More than 1 choice can use the same bone
            if (bone.equals(part.bone))
                isVisible = Boolean.TRUE.equals(isVisible) || part.choice.equals(part.slot < choices.size() ? choices.get(part.slot) : "stock");
        }
        return isVisible;
    }

    /**
     * @param slot The index in {@link #SLOTS}.
     */
    public record Part(int slot, @NotNull String choice, @NotNull String bone) {
    }

    public record Vec(float x, float y, float z) {
    }
}

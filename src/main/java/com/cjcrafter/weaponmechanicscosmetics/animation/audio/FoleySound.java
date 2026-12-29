/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.audio;

import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The sound of a moving part, like a magazine. These are optional, and are never used for shots.
 *
 * @param sound          The key of the sound. Clients ignore sounds that they don't have.
 * @param pitchVariation How much the pitch can randomly differ in both directions.
 * @param distance       Players further away than this don't hear it.
 * @param cooldownTicks  The minimum time until the same weapon can make this sound again.
 */
public record FoleySound(@NotNull String cue, @NotNull String sound, float volume, float pitch, float pitchVariation,
                         double distance, int cooldownTicks) {

    /**
     * The cues that can have a sound. The shot has a report instead, and casings have their own sounds.
     */
    public static final List<String> CUES = List.of("mag_out", "mag_seat", "slide_close");

    /**
     * @param data The Cosmetics.Animation section of a weapon.
     * @return The sound for each cue.
     */
    public static @NotNull Map<String, FoleySound> parse(@NotNull SerializeData data) throws SerializerException {
        Map<String, FoleySound> sounds = new HashMap<>();
        ConfigurationSection section = (ConfigurationSection) data.of("Foley").get(ConfigurationSection.class).orElse(null);
        if (section == null)
            return sounds;

        for (String cue : section.getKeys(false)) {
            if (!CUES.contains(cue))
                throw data.exception("Foley." + cue, "Unknown cue: " + cue, "Choose from: " + CUES);

            SerializeData options = data.move("Foley." + cue);
            String sound = options.of("Sound").assertExists().get(String.class).orElseThrow();
            if (NamespacedKey.fromString(sound) == null)
                throw options.exception("Sound", "Expected a sound key like 'minecraft:block.iron_door.close'", "Found value: " + sound);

            sounds.put(cue, new FoleySound(cue, sound,
                (float) options.of("Volume").assertRange(0.0, 4.0).getDouble().orElse(0.5),
                (float) options.of("Pitch").assertRange(0.5, 2.0).getDouble().orElse(1.0),
                (float) options.of("Pitch_Variation").assertRange(0.0, 1.0).getDouble().orElse(0.05),
                options.of("Distance").assertRange(0.0, 64.0).getDouble().orElse(12.0),
                options.of("Cooldown_Ticks").assertRange(0, 200).getInt().orElse(2)));
        }
        return sounds;
    }

    /**
     * @param random A random number from 0 to 1.
     */
    public float variedPitch(double random) {
        return (float) Math.clamp(pitch + (random * 2.0 - 1.0) * pitchVariation, 0.5, 2.0);
    }
}

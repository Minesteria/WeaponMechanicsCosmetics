/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingSounds.Sound;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.AnimationDataException;
import me.deecaad.core.file.PathToSerializerException;
import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import me.deecaad.core.file.serializers.ItemSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The <code>Cosmetics.Animation.Casing</code> section of a weapon. Immutable, so it can be used by any thread.
 */
public final class CasingConfig {

    private static final double TICK = 50.0;

    private final ItemStack item;
    private final CasingMotion motion;
    private final CasingPhysics physics;
    private final CasingSounds sounds;
    private final double viewDistance;

    CasingConfig(@Nullable ItemStack item, @NotNull CasingMotion motion, @NotNull CasingPhysics physics, @NotNull CasingSounds sounds, double viewDistance) {
        this.item = item;
        this.motion = motion;
        this.physics = physics;
        this.sounds = sounds;
        this.viewDistance = viewDistance;
    }

    /**
     * @param data   The Cosmetics.Animation section of a weapon.
     * @param folder The data folder of the plugin.
     * @return null if the weapon has no casings.
     */
    public static @Nullable CasingConfig parse(@NotNull SerializeData data, @NotNull Path folder) throws SerializerException {
        if (!data.has("Casing") || !data.of("Casing.Enabled").getBool().orElse(true))
            return null;
        CasingConfig config = parse(data, folder, null);
        ItemStack item = data.of("Casing.Item").assertExists().serialize(ItemSerializer.class).orElseThrow();
        return new CasingConfig(item, config.motion, config.physics, config.sounds, config.viewDistance);
    }

    /**
     * Like {@link #parse(SerializeData, Path)}, but a mistake only affects the casings and not the other animations of
     * the weapon.
     *
     * @param previous What the weapon used before a reload, or null. It is used until the mistake is fixed.
     * @param logger   Gets the mistake, at most once.
     * @throws PathToSerializerException When the section uses a path to another one, which has to be tried again later.
     */
    public static @Nullable CasingConfig parseOrKeep(@NotNull SerializeData data, @NotNull Path folder, @Nullable CasingConfig previous,
                                                     @NotNull Consumer<SerializerException> logger) throws PathToSerializerException {
        SerializerException mistake;
        try {
            return parse(data, folder);
        } catch (PathToSerializerException ex) {
            throw ex;
        } catch (SerializerException ex) {
            mistake = ex;
        } catch (RuntimeException ex) {
            mistake = data.exception("Casing", "Could not load the casings: " + ex);
            mistake.initCause(ex);
        }

        List<String> messages = new ArrayList<>(mistake.getMessages());
        messages.add(previous == null ? "This weapon has no casings until this is fixed. Its other animations are not affected"
            : "This weapon keeps its previous casings until this is fixed. Its other animations are not affected");
        SerializerException logged = new SerializerException(mistake.getLocation(), messages);
        logged.initCause(mistake);
        logger.accept(logged);
        return previous;
    }

    static @NotNull CasingConfig parse(@NotNull SerializeData data, @NotNull Path folder, @Nullable ItemStack item) throws SerializerException {
        CasingPhysics defaults = CasingPhysics.DEFAULT;
        CasingPhysics physics = new CasingPhysics(
            data.of("Casing.Radius").assertRange(0.005, 0.25).getDouble().orElse(defaults.radius()),
            data.of("Casing.Gravity").assertRange(0.0, 100.0).getDouble().orElse(defaults.gravity()),
            data.of("Casing.Drag").assertRange(0.0, 20.0).getDouble().orElse(defaults.drag()),
            data.of("Casing.Water_Drag").assertRange(0.0, 50.0).getDouble().orElse(defaults.waterDrag()),
            data.of("Casing.Angular_Damping").assertRange(0.0, 20.0).getDouble().orElse(defaults.angularDamping()),
            data.of("Casing.Bounce").assertRange(0.0, 0.95).getDouble().orElse(defaults.bounce()),
            data.of("Casing.Friction").assertRange(0.0, 2.0).getDouble().orElse(defaults.friction()),
            data.of("Casing.Spin_Retention").assertRange(0.0, 1.0).getDouble().orElse(defaults.spinRetention()),
            data.of("Casing.Max_Bounces").assertRange(0, 32).getInt().orElse(defaults.maxBounces()),
            data.of("Casing.Lifetime_Ticks").assertRange(1, 600).getInt().orElse((int) (defaults.lifetimeMillis() / TICK)) * TICK,
            data.of("Casing.Rest_Ticks").assertRange(0, 600).getInt().orElse((int) (defaults.restMillis() / TICK)) * TICK);

        return new CasingConfig(item, parseMotion(data, folder), physics, parseSounds(data),
            data.of("Casing.View_Distance").assertRange(0.0, 64.0).getDouble().orElse(24.0));
    }

    private static CasingMotion parseMotion(SerializeData data, Path dataFolder) throws SerializerException {
        String name = data.of("Casing.Motion").get(String.class).orElse(null);
        if (name == null)
            return CasingMotion.BUILT_IN;

        Path folder = dataFolder.toAbsolutePath().normalize();
        try {
            Path file = folder.resolve(name).normalize();
            if (!file.startsWith(folder))
                throw new IOException("the file must be inside of " + folder);
            return CasingMotion.load(file);
        } catch (NoSuchFileException ex) {
            throw data.exception("Casing.Motion", "The file does not exist: " + ex.getFile(),
                "Expected a '" + CasingMotion.SCHEMA + "' file from gunpack. The path is relative to " + folder,
                "Copy the file there, correct the path, or remove 'Motion' to use the default movement");
        } catch (AnimationDataException ex) {
            // Names the file, the key, and what was expected
            throw data.exception("Casing.Motion", "Invalid file: " + ex.getMessage(),
                "Export the file again with gunpack, or remove 'Motion' to use the default movement");
        } catch (IOException | RuntimeException ex) {
            throw data.exception("Casing.Motion", "Could not read '" + name + "': " + ex,
                "Expected a readable file inside of " + folder, "Correct the path, or remove 'Motion' to use the default movement");
        }
    }

    private static CasingSounds parseSounds(SerializeData data) throws SerializerException {
        if (!data.of("Casing.Sounds.Enabled").getBool().orElse(true))
            return CasingSounds.SILENT;

        Map<Surface, Sound> sounds = new EnumMap<>(Surface.class);
        for (Map.Entry<Surface, Sound> entry : CasingSounds.DEFAULTS.entrySet()) {
            Sound defaults = entry.getValue();
            String key = "Casing.Sounds." + switch (entry.getKey()) {
                case METAL -> "Metal";
                case WOOD -> "Wood";
                default -> "Stone";
            };

            String sound = data.of(key + ".Sound").get(String.class).orElse(defaults.key());
            double volume = data.of(key + ".Volume").assertRange(0.0, 4.0).getDouble().orElse(defaults.volume());
            double pitch = data.of(key + ".Pitch").assertRange(0.5, 2.0).getDouble().orElse(defaults.pitch());
            if (sound.equalsIgnoreCase("none") || volume == 0.0)
                continue;
            if (NamespacedKey.fromString(sound) == null)
                throw data.exception(key + ".Sound", "Expected the key of a sound like 'minecraft:block.chain.hit', or 'none'", "Found value: " + sound);
            sounds.put(entry.getKey(), new Sound(sound, (float) volume, (float) pitch));
        }

        return new CasingSounds(sounds,
            data.of("Casing.Sounds.Min_Speed").assertRange(0.0, 50.0).getDouble().orElse(0.8),
            data.of("Casing.Sounds.Cooldown_Ticks").assertRange(0, 200).getInt().orElse(3) * TICK,
            data.of("Casing.Sounds.Distance").assertRange(0.0, 32.0).getDouble().orElse(10.0),
            data.of("Casing.Sounds.Pitch_Noise").assertRange(0.0, 0.5).getDouble().orElse(0.1));
    }

    @Nullable ItemStack item() {
        return item;
    }

    @NotNull CasingMotion motion() {
        return motion;
    }

    @NotNull CasingPhysics physics() {
        return physics;
    }

    @NotNull CasingSounds sounds() {
        return sounds;
    }

    double viewDistance() {
        return viewDistance;
    }
}

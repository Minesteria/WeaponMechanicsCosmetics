/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics;
import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.CompatConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.MuzzleEffect;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.MuzzleType;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ClipRoutes;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.MuzzleOptions;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.RuntimeMap;
import me.deecaad.core.file.PathToSerializerException;
import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.Serializer;
import me.deecaad.core.file.SerializerException;
import me.deecaad.core.mechanics.MechanicManager;
import me.deecaad.weaponmechanics.WeaponMechanics;
import me.deecaad.weaponmechanics.weapon.trigger.Trigger;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The <code>Cosmetics.Animation</code> section of a weapon. Immutable, so it can be used by any thread.
 */
public final class WeaponAnimation implements Serializer<WeaponAnimation> {

    // What each weapon used before the last reload
    private static final Map<String, WeaponAnimation> LAST_VALID = new ConcurrentHashMap<>();

    private RuntimeMap map;
    private MotionSet motions;
    private ClipRoutes routes;
    private FireProfile profile;
    private Map<String, MuzzleEffect> muzzles;
    private CasingConfig casing;
    private Map<String, FoleySound> foley;
    private double viewDistance;
    private Trigger deviceTrigger;
    private boolean deviceOnByDefault;
    private CompatConfig compat;

    /**
     * Default constructor for serializer
     */
    public WeaponAnimation() {
    }

    public WeaponAnimation(@NotNull RuntimeMap map, @NotNull MotionSet motions, @NotNull ClipRoutes routes, @NotNull FireProfile profile,
                           @NotNull Map<String, MuzzleEffect> muzzles, @Nullable CasingConfig casing, @NotNull Map<String, FoleySound> foley, double viewDistance,
                           @Nullable Trigger deviceTrigger, boolean deviceOnByDefault, @NotNull CompatConfig compat) {
        this.map = map;
        this.motions = motions;
        this.routes = routes;
        this.profile = profile;
        this.muzzles = Map.copyOf(muzzles);
        this.casing = casing;
        this.foley = Map.copyOf(foley);
        this.viewDistance = viewDistance;
        this.deviceTrigger = deviceTrigger;
        this.deviceOnByDefault = deviceOnByDefault;
        this.compat = compat;
    }

    /**
     * Returns the animation of the weapon, or null when it has none or when it is disabled.
     */
    public static @Nullable WeaponAnimation find(@Nullable String weaponTitle) {
        if (weaponTitle == null)
            return null;
        WeaponAnimation animation = WeaponMechanics.getInstance().getWeaponConfigurations().getObject(weaponTitle + ".Cosmetics.Animation", WeaponAnimation.class);
        return animation != null && animation.isEnabled() ? animation : null;
    }

    public boolean isEnabled() {
        return profile != null && profile.enabled();
    }

    public @NotNull RuntimeMap getMap() {
        return map;
    }

    public @NotNull MotionSet getMotions() {
        return motions;
    }

    /**
     * Which clip is used for each action.
     */
    public @NotNull ClipRoutes getRoutes() {
        return routes;
    }

    public @NotNull FireProfile getProfile() {
        return profile;
    }

    /**
     * Returns the effects of the muzzle. Muzzles that are not configured use "stock", but a suppressor never
     * gets a flash or sparks from it.
     */
    public @NotNull MuzzleEffect getMuzzle(@NotNull String muzzle) {
        MuzzleEffect effect = muzzles.get(muzzle);
        if (effect != null)
            return effect;
        MuzzleEffect stock = muzzles.get(WeaponParts.STOCK);
        MuzzleType type = MuzzleType.guess(muzzle);
        return new MuzzleEffect(type, MuzzleEffect.limit(type, profile.muzzle(muzzle)), stock == null ? null : stock.report(),
            stock == null ? List.of() : stock.flashItems());
    }

    /**
     * Returns how casings are ejected, or null when they are not.
     */
    public @Nullable CasingConfig getCasing() {
        return casing;
    }

    /**
     * Returns the sound for the cue of a moving part, or null when it is silent.
     */
    public @Nullable FoleySound getFoley(@NotNull String cue) {
        return foley.get(cue);
    }

    public double getViewDistance() {
        return viewDistance;
    }

    /**
     * Returns the control which turns the light/laser on and off, or null when there is none.
     */
    public @Nullable Trigger getDeviceTrigger() {
        return deviceTrigger;
    }

    public boolean isDeviceOnByDefault() {
        return deviceOnByDefault;
    }

    public @NotNull CompatConfig getCompat() {
        return compat;
    }

    @Override
    public @NotNull List<String> getParentKeywords() {
        return List.of("Cosmetics");
    }

    @Override
    public String getKeyword() {
        return "Animation";
    }

    @Override
    public boolean shouldSerialize(@NotNull SerializeData data) {
        // Only at <Weapon>.Cosmetics.Animation
        return data.getKey() != null && data.getKey().split("\\.").length == 3 && data.getKey().endsWith(".Cosmetics.Animation");
    }

    @Override
    public @NotNull WeaponAnimation serialize(@NotNull SerializeData data) throws SerializerException {
        String title = data.getKey().substring(0, data.getKey().indexOf('.'));
        WeaponAnimation last = LAST_VALID.get(title);
        Consumer<SerializerException> logger = ex -> ex.log(WeaponMechanicsCosmetics.getInstance().getDebugger());
        return keepLastValid(title, () -> serialize(data, WeaponMechanicsCosmetics.getInstance().getDataFolder().toPath(),
            last == null ? null : last.getCasing(), logger), ex -> {
            logger.accept(ex);
            WeaponMechanicsCosmetics.getInstance().getDebugger().warning("Keeping the previous animations of " + title + " until this is fixed");
        });
    }

    interface AnimationSupplier {
        @NotNull WeaponAnimation get() throws SerializerException;
    }

    /**
     * Returns what the weapon used before a reload that failed. Throws the exception when it never worked, or when it
     * was disabled.
     */
    static @NotNull WeaponAnimation keepLastValid(@NotNull String title, @NotNull AnimationSupplier supplier,
                                                  @NotNull Consumer<SerializerException> logger) throws SerializerException {
        try {
            WeaponAnimation animation = supplier.get();
            LAST_VALID.put(title, animation);
            return animation;
        } catch (PathToSerializerException ex) {
            throw ex; // not an error, this is tried again
        } catch (SerializerException ex) {
            WeaponAnimation last = LAST_VALID.get(title);
            if (last == null || !last.isEnabled())
                throw ex;
            logger.accept(ex);
            return last;
        }
    }

    /**
     * Loads the section without a running server. Every mistake is an exception.
     *
     * @param folder The folder of this plugin.
     */
    public static @NotNull WeaponAnimation serialize(@NotNull SerializeData data, @NotNull Path folder) throws SerializerException {
        return serialize(data, folder, CasingConfig::parse);
    }

    /**
     * Mistakes in the options of the casings only affect the casings.
     *
     * @param previousCasing What is used in that case, or null for no casings.
     * @param logger         Receives the mistake.
     */
    static @NotNull WeaponAnimation serialize(@NotNull SerializeData data, @NotNull Path folder, @Nullable CasingConfig previousCasing,
                                              @NotNull Consumer<SerializerException> logger) throws SerializerException {
        return serialize(data, folder, (casingData, casingFolder) -> CasingConfig.parseOrKeep(casingData, casingFolder, previousCasing, logger));
    }

    private interface CasingParser {
        @Nullable CasingConfig parse(@NotNull SerializeData data, @NotNull Path folder) throws SerializerException;
    }

    private static @NotNull WeaponAnimation serialize(SerializeData data, Path folder, CasingParser casingParser) throws SerializerException {
        // Files of disabled weapons may be missing
        if (!data.of("Enabled").getBool().orElse(false))
            return new WeaponAnimation();

        RuntimeMap map = load(data, folder, "Runtime_Map", RuntimeMap::load);
        MotionSet motions = load(data, folder, "Motion", MotionSet::load);

        double viewDistance = data.of("View_Distance").assertRange(1.0, 512.0).getDouble().orElse(48.0);

        ClipRoutes routes = serializeRoutes(data, map, motions);
        CasingConfig casing = casingParser.parse(data, folder);

        Map<String, MuzzleEffect> muzzles = serializeMuzzles(data, map);
        Map<String, MuzzleOptions> muzzleOptions = new HashMap<>();
        muzzles.forEach((muzzle, effect) -> muzzleOptions.put(muzzle, effect.options()));

        FireProfile profile = new FireProfile(true,
            data.of("Aim_In_Ticks").assertRange(0, 100).getInt().orElse(FireProfile.DEFAULT_AIM_IN_TICKS),
            data.of("Aim_Out_Ticks").assertRange(0, 100).getInt().orElse(FireProfile.DEFAULT_AIM_OUT_TICKS),
            data.of("Fire_Ticks").assertRange(0, 100).getInt().orElse(0),
            data.of("Max_Kick").assertRange(0.0, 1.0).getDouble().orElse(1.0),
            data.of("Kick_Per_Shot").assertRange(0.0, 1.0).getDouble().orElse(0.6),
            data.of("Open_On_Empty").getBool().orElse(false),
            serializeRoles(data), muzzleOptions, null);

        Trigger deviceTrigger = data.of("Rail_Device.Trigger").serialize(Trigger.class).orElse(null);
        boolean deviceOnByDefault = data.of("Rail_Device.Default_On").getBool().orElse(false);

        return new WeaponAnimation(map, motions, routes, profile, muzzles, casing, FoleySound.parse(data), viewDistance, deviceTrigger, deviceOnByDefault, CompatConfig.parse(data));
    }

    private static ClipRoutes serializeRoutes(SerializeData data, RuntimeMap map, MotionSet motions) throws SerializerException {
        Map<String, ClipRoutes.Optic> optics = new HashMap<>();
        ConfigurationSection section = (ConfigurationSection) data.of("Clips.Optics").get(ConfigurationSection.class).orElse(null);
        if (section != null) {
            for (String key : section.getKeys(false)) {
                String path = "Clips.Optics." + key;
                String optic = getChoice(map, "optic", key);
                if (optic == null)
                    throw data.exception(path, "The Runtime_Map has no optic named '" + key + "'", "Choose from: " + getChoices(map, "optic"));
                ClipRoutes.Optic clips = new ClipRoutes.Optic(getClip(data, path + ".Enter"), getClip(data, path + ".Exit"),
                    getClip(data, path + ".Shot"), getClip(data, path + ".Last"));
                if (optics.put(optic, clips) != null)
                    throw data.exception(path, "The optic '" + optic + "' is configured twice");
            }
        }

        ClipRoutes routes = new ClipRoutes(optics, new ClipRoutes.Hip(getClip(data, "Clips.Hip.Shot"), getClip(data, "Clips.Hip.Last")),
            new ClipRoutes.Reload(getClip(data, "Clips.Reload.Partial"), getClip(data, "Clips.Reload.Empty")));
        try {
            routes.validate(motions);
        } catch (IllegalArgumentException ex) {
            throw data.exception("Clips", ex.getMessage(), "The clips come from the Motion file");
        }
        return routes;
    }

    private static @Nullable String getClip(SerializeData data, String key) throws SerializerException {
        return data.of(key).get(String.class).orElse(null);
    }

    /**
     * Converts the title of an attachment to the name that the runtime map uses. Returns null when it doesn't
     * belong in the slot.
     */
    private static @Nullable String getChoice(RuntimeMap map, String slotName, String key) {
        RuntimeMap.Slot slot = map.slots().get(slotName);
        if (key.equals(WeaponParts.STOCK) || (slot != null && slot.attachments().containsValue(key)))
            return key;
        return slot == null ? null : slot.attachments().get(key);
    }

    private static Set<String> getChoices(RuntimeMap map, String slotName) {
        Set<String> choices = new TreeSet<>(Set.of(WeaponParts.STOCK));
        RuntimeMap.Slot slot = map.slots().get(slotName);
        if (slot != null)
            slot.attachments().forEach((title, choice) -> choices.addAll(List.of(title, choice)));
        return choices;
    }

    private static Set<Role> serializeRoles(SerializeData data) throws SerializerException {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        List<?> names = data.of("Roles").get(List.class).orElse(List.of());
        for (int i = 0; i < names.size(); i++) {
            try {
                roles.add(Role.valueOf(String.valueOf(names.get(i)).trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw data.listException("Roles", i, "Unknown role: " + names.get(i), "Choose from: " + Arrays.toString(Role.values()));
            }
        }
        return roles;
    }

    private static Map<String, MuzzleEffect> serializeMuzzles(SerializeData data, RuntimeMap map) throws SerializerException {
        Map<String, MuzzleEffect> muzzles = new HashMap<>();
        ConfigurationSection section = (ConfigurationSection) data.of("Muzzles").get(ConfigurationSection.class).orElse(null);
        if (section == null)
            return muzzles;

        for (String key : section.getKeys(false)) {
            String muzzle = map.tips().containsKey(key) ? key : getChoice(map, "muzzle", key);
            if (muzzle == null) {
                Set<String> choices = getChoices(map, "muzzle");
                choices.addAll(map.tips().keySet());
                throw data.exception("Muzzles." + key, "The Runtime_Map has no muzzle named '" + key + "'", "Choose from: " + choices);
            }
            if (muzzles.containsKey(muzzle))
                throw data.exception("Muzzles." + key, "The muzzle '" + muzzle + "' is configured twice");

            SerializeData options = data.move("Muzzles." + key);
            MuzzleType type = options.of("Type").getEnum(MuzzleType.class).orElse(MuzzleType.guess(muzzle));
            muzzles.put(muzzle, new MuzzleEffect(type, MuzzleEffect.limit(type, new MuzzleOptions(
                options.of("Flash").getBool().orElse(true),
                options.of("Flash_Scale").assertRange(0.0, 4.0).getDouble().orElse(1.0),
                options.of("Smoke").assertRange(0, MuzzleEffect.MAX_PARTICLES).getInt().orElse(0),
                options.of("Sparks").assertRange(0, MuzzleEffect.MAX_PARTICLES).getInt().orElse(0))),
                options.of("Report").serialize(MechanicManager.class).orElse(null), serializeFlashItems(options)));
        }
        return muzzles;
    }

    private static List<String> serializeFlashItems(SerializeData data) throws SerializerException {
        List<String> models = new ArrayList<>();
        List<?> names = data.of("Flash_Item_Models").get(List.class).orElse(List.of());
        for (int i = 0; i < names.size(); i++) {
            String name = String.valueOf(names.get(i));
            if (NamespacedKey.fromString(name) == null)
                throw data.listException("Flash_Item_Models", i, "Expected an item model like 'namespace:flash'", "Found value: " + name);
            models.add(name);
        }
        return List.copyOf(models);
    }

    private interface Loader<T> {
        T load(Path file) throws IOException;
    }

    /**
     * An exception from here only skips this section, so the weapon still works without animations.
     */
    private static <T> T load(SerializeData data, Path dataFolder, String key, Loader<T> loader) throws SerializerException {
        String name = data.of(key).assertExists().get(String.class).orElseThrow();
        Path folder = dataFolder.toAbsolutePath().normalize();
        try {
            Path file = folder.resolve(name).normalize();
            if (!file.startsWith(folder))
                throw new IOException("the file must be inside of " + folder);
            return loader.load(file);
        } catch (IOException | RuntimeException ex) {
            throw data.exception(key, "Could not load '" + name + "': " + ex.getClass().getSimpleName() + ": " + ex.getMessage(),
                "The path is relative to " + folder,
                "The previous animations of this weapon stay active until this is fixed. If there are none, only the animations are disabled.");
        }
    }
}

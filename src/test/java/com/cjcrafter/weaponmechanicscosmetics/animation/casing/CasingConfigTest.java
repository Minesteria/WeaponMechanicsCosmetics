/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import me.deecaad.core.file.BukkitConfig;
import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CasingConfigTest {

    private static final String KEY = "Test_Gun.Cosmetics.Animation";

    @TempDir
    Path folder;

    private static SerializeData data(Object... entries) {
        YamlConfiguration config = new YamlConfiguration();
        for (int i = 0; i < entries.length; i += 2)
            config.set(KEY + "." + entries[i], entries[i + 1]);
        return new SerializeData(new File("test.yml"), KEY, new BukkitConfig(config));
    }

    private CasingConfig parse(Object... entries) throws SerializerException {
        return CasingConfig.parse(data(entries), folder, null);
    }

    @Test
    void hasDefaults() throws SerializerException {
        CasingConfig config = parse();
        assertEquals(CasingPhysics.DEFAULT, config.physics());
        assertSame(CasingMotion.BUILT_IN, config.motion());
        assertEquals(CasingSounds.DEFAULTS, config.sounds().sounds());
        assertEquals(24.0, config.viewDistance());
        assertEquals(150.0, config.sounds().cooldownMillis());
    }

    @Test
    void isOptional() throws SerializerException {
        assertNull(CasingConfig.parse(data(), folder));
        assertNull(CasingConfig.parse(data("Casing", Map.of(), "Casing.Enabled", false), folder));
        assertThrows(SerializerException.class, () -> CasingConfig.parse(data("Casing", Map.of()), folder), "the item is required");
    }

    @Test
    void readsValues() throws SerializerException {
        CasingConfig config = parse("Casing.Lifetime_Ticks", 120, "Casing.Rest_Ticks", 10, "Casing.Radius", 0.1, "Casing.Max_Bounces", 3,
            "Casing.Sounds.Metal.Sound", "none", "Casing.Sounds.Wood.Pitch", 0.75, "Casing.Sounds.Stone.Sound", "g19_audio:casing.stone");
        assertEquals(6000.0, config.physics().lifetimeMillis());
        assertEquals(500.0, config.physics().restMillis());
        assertEquals(0.1, config.physics().radius());
        assertEquals(3, config.physics().maxBounces());
        assertNull(config.sounds().get(Surface.METAL));
        assertEquals(0.75f, config.sounds().get(Surface.WOOD).pitch());
        assertEquals("g19_audio:casing.stone", config.sounds().get(Surface.STONE).key());
    }

    @ParameterizedTest
    @CsvSource({"Lifetime_Ticks,0", "Rest_Ticks,601", "Radius,0", "Radius,1", "Gravity,-1", "Bounce,1", "Friction,-0.1", "Spin_Retention,1.5",
        "Max_Bounces,33", "View_Distance,65", "Drag,21", "Water_Drag,51", "Angular_Damping,-1", "Sounds.Min_Speed,-1", "Sounds.Cooldown_Ticks,-1",
        "Sounds.Distance,33", "Sounds.Pitch_Noise,1", "Sounds.Metal.Volume,5", "Sounds.Wood.Pitch,3"})
    void rejectsValuesOutOfRange(String key, double value) {
        Object number = value == Math.rint(value) ? (Object) (int) value : (Object) value;
        assertThrows(SerializerException.class, () -> parse("Casing." + key, number));
    }

    @Test
    void rejectsBrokenSoundsAndFiles() throws Exception {
        assertThrows(SerializerException.class, () -> parse("Casing.Sounds.Metal.Sound", "Not A Key"));
        assertThrows(SerializerException.class, () -> parse("Casing.Motion", "missing.json"));
        Files.writeString(folder.resolve("broken.json"), "{}");
        assertThrows(SerializerException.class, () -> parse("Casing.Motion", "broken.json"));
        assertThrows(SerializerException.class, () -> parse("Casing.Motion", "../outside.json"));
    }

    private CasingConfig parseOrKeep(CasingConfig previous, List<SerializerException> mistakes, Object... entries) throws SerializerException {
        return CasingConfig.parseOrKeep(data(entries), folder, previous, mistakes::add);
    }

    private static void assertMentions(SerializerException mistake, String... parts) {
        String text = mistake.getMessages() + " " + mistake.getLocation();
        for (String part : parts)
            assertTrue(text.contains(part), "'" + part + "' in " + text);
    }

    @Test
    void missingFileOnlyDisablesTheCasings() throws SerializerException {
        List<SerializerException> mistakes = new ArrayList<>();
        assertNull(parseOrKeep(null, mistakes, "Casing", Map.of(), "Casing.Motion", "gunpack/missing.json"));
        assertEquals(1, mistakes.size());
        assertMentions(mistakes.getFirst(), KEY + ".Casing.Motion", folder.resolve("gunpack").resolve("missing.json").toString(), "gun-casing-v1",
            "remove 'Motion'", "no casings until this is fixed");
    }

    @Test
    void invalidFileNamesTheKey() throws Exception {
        Path file = Files.writeString(folder.resolve("broken.json"), "{\"schema\":\"gun-casing-v1\",\"scale\":-1}");
        List<SerializerException> mistakes = new ArrayList<>();
        assertNull(parseOrKeep(null, mistakes, "Casing", Map.of(), "Casing.Motion", "broken.json"));
        assertEquals(1, mistakes.size());
        assertMentions(mistakes.getFirst(), "Casing.Motion", file.toString(), "scale", "must be above 0", "Export the file again");
    }

    @Test
    void failedReloadKeepsThePreviousCasings() throws SerializerException {
        CasingConfig previous = parse();
        List<SerializerException> mistakes = new ArrayList<>();
        assertSame(previous, parseOrKeep(previous, mistakes, "Casing", Map.of(), "Casing.Motion", "missing.json"));
        assertSame(previous, parseOrKeep(previous, mistakes, "Casing", Map.of(), "Casing.Radius", 5));
        assertEquals(2, mistakes.size(), "1 for each reload");
        assertMentions(mistakes.getFirst(), "keeps its previous casings");
        assertMentions(mistakes.getLast(), KEY + ".Casing.Radius");
    }

    @Test
    void removedCasingsDontComeBack() throws SerializerException {
        CasingConfig previous = parse();
        List<SerializerException> mistakes = new ArrayList<>();
        assertNull(parseOrKeep(previous, mistakes));
        assertNull(parseOrKeep(previous, mistakes, "Casing", Map.of(), "Casing.Enabled", false, "Casing.Motion", "missing.json"));
        assertEquals(List.of(), mistakes);
    }

    @Test
    void limitsAreClamped() {
        assertEquals(new CasingLimits(0, 512, 4096), new CasingLimits(-5, 9999, 99999));
        assertTrue(new CasingLimits(1, 1, 0).isDisabled());
        assertFalse(CasingLimits.DEFAULT.isDisabled());
    }

    @ParameterizedTest
    @CsvSource({"block.stone.step,STONE", "block.metal.step,METAL", "block.copper.step,METAL", "block.wood.step,WOOD", "block.cherry_wood.step,WOOD",
        "block.wool.step,SOFT", "block.grass.step,SOFT", "block.sand.step,SOFT", "block.gravel.step,SOFT", "block.snow.step,SOFT",
        "block.mud_bricks.step,STONE", "block.mud.step,SOFT", "block.deepslate.step,STONE", "block.glass.step,STONE", "block.nether_bricks.step,STONE",
        "block.soul_sand.step,SOFT", "block.netherite_block.step,METAL", "block.powder_snow.step,SOFT", "block.nether_wood.step,WOOD"})
    void knowsSurfaces(String sound, Surface surface) {
        assertEquals(surface, Surface.of(sound));
    }

    @Test
    void softSurfacesAreSilent() {
        CasingSounds sounds = new CasingSounds(CasingSounds.DEFAULTS, 0.8, 150, 10, 0);
        assertNull(sounds.get(Surface.SOFT));
        assertFalse(sounds.isAudible(0.7, 1000));
        assertFalse(sounds.isAudible(2, 149));
        assertTrue(sounds.isAudible(2, 150));
        assertFalse(CasingSounds.SILENT.isAudible(100, 1000));
    }
}

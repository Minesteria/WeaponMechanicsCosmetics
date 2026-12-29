/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.MuzzleType;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ClipRoutes;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import me.deecaad.core.file.BukkitConfig;
import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class WeaponAnimationTest {

    private static final String KEY = "Test_Pistol.Cosmetics.Animation";

    @TempDir
    private Path folder;

    private WeaponAnimation load(String options) throws Exception {
        Files.copy(TestWeapons.resource("pistol-map.json"), folder.resolve("map.json"));
        Files.copy(TestWeapons.resource("pistol-motion.json"), folder.resolve("motion.json"));
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("Test_Pistol:\n  Cosmetics:\n    Animation:\n" + options.indent(6));
        return WeaponAnimation.serialize(new SerializeData(new File("test.yml"), KEY, new BukkitConfig(config)), folder);
    }

    @Test
    void loadsOptions() throws Exception {
        WeaponAnimation animation = load("""
            Enabled: true
            Runtime_Map: map.json
            Motion: motion.json
            Aim_In_Ticks: 7
            Roles: [SLIDE, casing]
            Muzzles:
              stock:
                Flash: true
                Smoke: 4
                Sparks: 5
              suppressor:
                Flash: true
                Smoke: 9
                Sparks: 5
            """);
        assertTrue(animation.isEnabled());
        assertEquals(7, animation.getProfile().aimInTicks());
        assertEquals(Set.of(Role.SLIDE, Role.CASING), animation.getProfile().roles());
        assertEquals(5, animation.getMuzzle("stock").options().sparks());

        // A suppressor never has a flash or sparks, whatever the config says
        assertFalse(animation.getMuzzle("suppressor").options().flash());
        assertEquals(0, animation.getMuzzle("suppressor").options().sparks());
        assertEquals(1, animation.getMuzzle("suppressor").options().smoke());
    }

    private WeaponAnimation loadG19(String options) throws Exception {
        return WeaponAnimation.serialize(createG19(options), folder);
    }

    private SerializeData createG19(String options) throws Exception {
        for (String name : List.of("runtime-map.json", "motion.json"))
            Files.copy(TestWeapons.g19(name), folder.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("Test_Pistol:\n  Cosmetics:\n    Animation:\n" + ("Enabled: true\nRuntime_Map: runtime-map.json\nMotion: motion.json\n" + options).indent(6));
        return new SerializeData(new File("test.yml"), KEY, new BukkitConfig(config));
    }

    @Test
    void brokenCasingsOnlyDisableCasings() throws Exception {
        String options = """
            Casing:
              Motion: missing.json
            """;
        List<SerializerException> logged = new ArrayList<>();
        WeaponAnimation animation = WeaponAnimation.serialize(createG19(options), folder, null, logged::add);
        assertTrue(animation.isEnabled());
        assertNull(animation.getCasing());
        assertEquals(1, logged.size());

        // A reload keeps the previous casings, also when it stays broken. The rest is updated
        CasingConfig valid = mock(CasingConfig.class);
        WeaponAnimation reloaded = WeaponAnimation.serialize(createG19(options + "Aim_In_Ticks: 9"), folder, valid, logged::add);
        assertSame(valid, reloaded.getCasing());
        assertEquals(9, reloaded.getProfile().aimInTicks());
        assertSame(valid, WeaponAnimation.serialize(createG19(options), folder, reloaded.getCasing(), logged::add).getCasing());
        assertEquals(3, logged.size());

        // Tools which check a config want to know about it
        assertThrows(SerializerException.class, () -> loadG19(options));
        assertNull(WeaponAnimation.serialize(createG19(""), folder, null, logged::add).getCasing());
        assertEquals(3, logged.size(), "no casings is not a mistake");
    }

    @Test
    void routesAllClips() throws Exception {
        StringBuilder options = new StringBuilder("Clips:\n  Optics:\n");
        Map<String, String> suffixes = Map.of("stock", "", "G19_Red_Dot", "__red_dot", "G19_Ring_Sight", "__ring_sight");
        suffixes.forEach((optic, suffix) -> options.append("""
                %1$s:
                  Enter: ads_in%2$s
                  Exit: ads_out%2$s
                  Shot: fire_ads%2$s
                  Last: fire_ads_empty_hold%2$s
            """.formatted(optic, suffix)));
        options.append("""
              Hip:
                Shot: fire_hip
                Last: fire_hip_empty_hold
              Reload:
                Partial: reload_partial
                Empty: reload_empty
            """);

        ClipRoutes routes = loadG19(options.toString()).getRoutes();
        Set<String> clips = new HashSet<>(List.of(routes.hipShot(false), routes.hipShot(true), routes.reload(false), routes.reload(true)));
        suffixes.forEach((optic, suffix) -> {
            assertEquals("ads_in" + suffix, routes.enter(optic));
            clips.addAll(List.of(routes.enter(optic), routes.exit(optic), routes.aimedShot(optic, false), routes.aimedShot(optic, true)));
        });
        assertEquals(16, clips.size());
        assertEquals("ads_in", loadG19("").getRoutes().enter("G19_Red_Dot"), "the default");
    }

    @Test
    void unknownClipsAndOpticsAreDenied() {
        SerializerException clip = assertThrows(SerializerException.class, () -> loadG19("Clips:\n  Hip:\n    Shot: fire_hop"));
        assertTrue(clip.getMessages().stream().anyMatch(message -> message.contains("fire_hop") && message.contains("fire_hip")), clip.getMessages().toString());
        assertThrows(SerializerException.class, () -> loadG19("Clips:\n  Optics:\n    G19_Suppressor:\n      Shot: fire_ads"));
    }

    @Test
    void muzzlesUseAttachmentTitles() throws Exception {
        WeaponAnimation animation = loadG19("""
            Muzzles:
              stock:
                Sparks: 3
                Smoke: 3
              G19_Suppressor:
                Smoke: 9
                Sparks: 9
              G19_Flash_Hider:
                Sparks: 9
            """);
        assertEquals(MuzzleType.SUPPRESSOR, animation.getMuzzle("G19_Suppressor").type());
        assertFalse(animation.getMuzzle("G19_Suppressor").options().flash());
        assertTrue(animation.getMuzzle("G19_Flash_Hider").options().flash());
        assertEquals(0, animation.getMuzzle("G19_Flash_Hider").options().sparks());

        // Forgetting to configure the suppressor must not make it bright
        assertFalse(loadG19("Muzzles:\n  stock:\n    Sparks: 3").getMuzzle("G19_Suppressor").options().flash());
        assertEquals(MuzzleType.SUPPRESSOR, loadG19("Muzzles:\n  G19_Flash_Hider:\n    Type: SUPPRESSOR").getMuzzle("G19_Flash_Hider").type());
    }

    @Test
    void foleyIsOptional() throws Exception {
        assertNull(loadG19("").getFoley("mag_out"));
        FoleySound sound = loadG19("Foley:\n  mag_out:\n    Sound: minecraft:block.chain.place\n    Volume: 0.25").getFoley("mag_out");
        assertEquals(new FoleySound("mag_out", "minecraft:block.chain.place", 0.25f, 1f, 0.05f, 12.0, 2), sound);
        assertEquals(0.95f, sound.variedPitch(0.0), 1.0e-6f);
        assertThrows(SerializerException.class, () -> loadG19("Foley:\n  shot:\n    Sound: minecraft:block.chain.place"));
        assertThrows(SerializerException.class, () -> loadG19("Foley:\n  mag_out:\n    Sound: Not A Key"));
    }

    @Test
    void failedReloadKeepsTheLastProfile() throws Exception {
        WeaponAnimation first = loadG19("Aim_In_Ticks: 7");
        SerializerException broken = new SerializerException("test", new ArrayList<>(List.of("broken")));
        assertThrows(SerializerException.class, () -> WeaponAnimation.keepLastValid("Never_Worked", () -> {
            throw broken;
        }, ignore -> {
        }));

        List<SerializerException> logged = new ArrayList<>();
        assertSame(first, WeaponAnimation.keepLastValid("Kept", () -> first, logged::add));
        assertSame(first, WeaponAnimation.keepLastValid("Kept", () -> {
            throw broken;
        }, logged::add));
        assertEquals(List.of(broken), logged);

        // Disabling it on purpose is not a failure
        assertFalse(WeaponAnimation.keepLastValid("Kept", WeaponAnimation::new, logged::add).isEnabled());
        assertThrows(SerializerException.class, () -> WeaponAnimation.keepLastValid("Kept", () -> {
            throw broken;
        }, logged::add));
    }

    @Test
    void disabledByDefaultWithoutReadingFiles() throws Exception {
        assertFalse(load("Runtime_Map: missing.json").isEnabled());
    }

    @Test
    void badFilesHaveAClearMessage() throws Exception {
        SerializerException missing = assertThrows(SerializerException.class, () -> load("Enabled: true\nRuntime_Map: missing.json\nMotion: motion.json"));
        assertTrue(missing.getMessages().stream().anyMatch(message -> message.contains("missing.json")), missing.getMessages().toString());
    }

    @Test
    void filesOutsideOfTheFolderAreDenied() {
        assertThrows(SerializerException.class, () -> load("Enabled: true\nRuntime_Map: ../map.json\nMotion: motion.json"));
    }

    @Test
    void unknownRolesAndMuzzlesAreDenied() throws Exception {
        assertThrows(SerializerException.class, () -> load("Enabled: true\nRuntime_Map: map.json\nMotion: motion.json\nRoles: [WHEEL]"));
        Files.delete(folder.resolve("map.json"));
        Files.delete(folder.resolve("motion.json"));
        assertThrows(SerializerException.class, () -> load("Enabled: true\nRuntime_Map: map.json\nMotion: motion.json\nMuzzles:\n  laser:\n    Flash: true"));
    }
}

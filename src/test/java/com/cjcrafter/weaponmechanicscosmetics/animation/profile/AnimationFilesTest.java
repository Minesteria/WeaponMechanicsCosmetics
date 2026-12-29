/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.PoseSample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AnimationFilesTest {

    @TempDir
    Path folder;

    private static Path resource(String name) throws URISyntaxException {
        return Path.of(AnimationFilesTest.class.getResource("/animation/" + name).toURI());
    }

    private static int body(RuntimeMap map, String anchor, double aim, double kick, String clip, double reload) {
        return map.quantize(new PoseSample(anchor, aim, kick, 0, 0, 0, clip, reload, 0)).body();
    }

    @Test
    void loadsRuntimeMap() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertTrue(map.fixture());
        assertEquals("test:pistol", map.itemModel());
        assertEquals(new RuntimeMap.Channel("minecraft:custom_model_data", "floats", 1), map.channels().get("body"));
        assertEquals(new RuntimeMap.Steps(4, 2, 1, 2, 2, 4), map.steps());
        assertEquals(14, map.body().size());
        assertEquals(new RuntimeMap.Vec(0.3, -0.2, 0.8), map.point("tip_stock").ownerHip());
        assertEquals(new RuntimeMap.Vec(0, -0.1, 0.9), map.point("tip_stock").ownerAds().get("ads_stock"));
        assertNull(map.point("other"));
        assertThrows(UnsupportedOperationException.class, () -> map.points().clear());
    }

    @Test
    void resolvesAttachments() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertEquals("red_dot", map.choice("optic", List.of("Unknown", "Test_Suppressor", "Test_Red_Dot")));
        assertEquals("suppressor", map.choice("muzzle", List.of("Test_Red_Dot", "Test_Suppressor")));
        assertEquals("stock", map.choice("optic", List.of("Unknown")));
        assertEquals("stock", map.choice("unknown_slot", List.of("Test_Red_Dot")));
        assertEquals("ads_red_dot", map.opticAnchor("red_dot"));
        assertEquals("ads_stock", map.opticAnchor("unknown"));
        assertEquals("tip_suppressed", map.tip("suppressor"));
        assertEquals("tip_stock", map.tip("unknown"));
    }

    @Test
    void quantizesBody() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertEquals(0, body(map, "ads_stock", 0, 0, null, 0));
        assertEquals(2, body(map, "ads_stock", 0.1, 1, null, 0)); // hip poses have no anchor
        assertEquals(3, body(map, "ads_stock", 0.5, 0, null, 0));
        assertEquals(5, body(map, "ads_stock", 1, 0.5, null, 0));
        assertEquals(7, body(map, "ads_red_dot", 1, 0, null, 0));
        assertEquals(9, body(map, null, 0, 0, "reload_partial", 0.5));
        assertEquals(12, body(map, null, 0, 0, "reload_empty", 0.5));
    }

    @Test
    void quantizeDropsWhatThePackDoesNotHave() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertEquals(4, body(map, "ads_stock", 1, 1, null, 0)); // no kick 2 while aiming
        assertEquals(7, body(map, "ads_red_dot", 1, 0.5, null, 0));
        assertEquals(3, body(map, "ads_stock", 0.5, 0, "reload_partial", 0.5)); // still aiming
        assertEquals(9, body(map, "ads_stock", 0, 1, "reload_partial", 0.5)); // reload wins from kick
        assertEquals(0, body(map, null, 0, 0, "reload_partial", 1)); // the end is the hip pose
        assertEquals(1, body(map, null, 0, 0.5, "unknown", 0.5));
        assertEquals(0, body(map, "unknown", 1, 0, null, 0));
        assertEquals(0, body(map, null, 1, 0, null, 0));
    }

    @Test
    void quantizesParts() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertEquals(new ChannelFrame(0, 3, 1, 1, 3), map.quantize(new PoseSample(null, 0, 0, 0.75, 0.5, 0.5, null, 0, 3)));
        assertEquals(new ChannelFrame(0, 4, 0, 0, 3), map.quantize(new PoseSample(null, 0, 0, 7, -1, Double.NaN, null, 0, 9)));
        assertEquals(ChannelFrame.IDLE, map.quantize(new PoseSample(null, 0, 0, 0, 0, 0, null, 0, 0)));

        RuntimeMap rifle = RuntimeMap.load(resource("rifle-map.json"));
        assertEquals(new ChannelFrame(2, 2, 1, 0, 0), rifle.quantize(new PoseSample("ads_stock", 1, 1, 1, 1, 1, null, 0, 0)));
    }

    @Test
    void loadsMotionSet() throws Exception {
        MotionSet motions = MotionSet.load(resource("pistol-motion.json"));
        MotionSet.Clip fire = motions.clip("fire_hip");
        assertEquals(4, fire.ticks());
        assertEquals(0.5, fire.channel("kick").at(0.125), 1e-9);
        assertNull(fire.channel("mag"));
        assertNull(motions.clip("inspect"));
        assertTrue(motions.clipNames().contains("reload_empty"));
    }

    @Test
    void evaluatesCurves() {
        Curve curve = new Curve(List.of(new double[]{0.2, 0.5}, new double[]{0.4, 1}, new double[]{0.6, 1}, new double[]{0.6, 0}, new double[]{0.8, 0.2}));
        assertEquals(0.5, curve.at(0.0));
        assertEquals(0.75, curve.at(0.3), 1e-9);
        assertEquals(0.0, curve.at(0.6)); // step
        assertEquals(0.2, curve.at(1.0));
        assertEquals(0.75, curve.maxUntil(0.3), 1e-9);
        assertEquals(1.0, curve.maxUntil(0.7));
        assertEquals(0.6, curve.lastPeak());
    }

    private void assertInvalid(String fixture, String find, String replace, String key, String problem) throws Exception {
        String json = Files.readString(resource(fixture));
        assertTrue(json.contains(find), "The fixture doesn't contain " + find);
        Path file = Files.writeString(folder.resolve("broken.json"), json.replace(find, replace));

        AnimationDataException ex = assertThrows(AnimationDataException.class, () -> {
            if (fixture.endsWith("-map.json"))
                RuntimeMap.load(file);
            else
                MotionSet.load(file);
        });
        assertEquals(key, ex.getKey(), ex.getMessage());
        assertTrue(ex.getMessage().startsWith(file + ": " + key + ": "), ex.getMessage());
        assertTrue(ex.getMessage().contains(problem), ex.getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "gun-runtime-v1 | gun-runtime-v9 | schema | expected \"gun-runtime-v1\"",
        "\"fixture\": true | \"fixture\": \"yes\" | fixture | expected true or false",
        "\"itemModel\": \"test:pistol\", | `` | itemModel | missing",
        "\"itemModel\" | \"fixture\" | fixture | duplicate key",
        "\"slide\": 4, | \"slide\": 1.5, | steps.slide | whole number",
        "\"slide\": 4, | \"slide\": -1, | steps.slide | must be 0..",
        "\"type\": \"floats\", \"index\": 5 | \"type\": \"doubles\", \"index\": 5 | channels.flash.type | expected floats, strings or flags",
        "\"type\": \"floats\", \"index\": 5 | \"type\": \"strings\", \"index\": 5 | channels.flash.type | expected floats",
        "\"type\": \"floats\", \"index\": 5 | \"type\": \"floats\", \"index\": 4 | channels.flash | same slot as trigger",
        "\"type\": \"floats\", \"index\": 5 | \"type\": \"floats\", \"index\": 0 | channels.flash.index | reserved for skins",
        "\"flash\": { | \"flush\": { | channels.flush | unknown channel",
        "\"body\": { | \"legacy\": { | channels.body | missing channel",
        "\"i\": 2, | \"i\": 7, | body[2].i | expected 2, got 7",
        "\"ads_stock\", \"aim\": 1 | \"ads_other\", \"aim\": 1 | body[3].anchor | unknown anchor",
        "\"ads_stock\", \"aim\": 1 | null, \"aim\": 1 | body[3].anchor | must be set when aim",
        "\"ads_stock\", \"aim\": 1 | \"ads_stock\", \"aim\": 3 | body[3].aim | must be 0..2",
        "\"ads_stock\", \"aim\": 1 | \"ads_stock\", \"aim\": 2 | body[4] | same pose as body[3]",
        "\"kick\": 2, \"reloadClip\": null, \"reload\": 0 | \"kick\": 2, \"reloadClip\": null, \"reload\": 1 | body[2].reload | must be 0",
        "\"kick\": 2, \"reloadClip\": null | \"kick\": 2, \"reloadClip\": \"reload_empty\" | body[2].reloadClip | must have aim 0 and kick 0",
        "\"reload_partial\", \"reload\": 3 | \"reload_partial\", \"reload\": 4 | body | missing pose",
        "\"index\": 1, \"attachments\" | \"index\": 0, \"attachments\" | slots.muzzle.index | already used",
        "\"Test_Red_Dot\": \"red_dot\" | \"Test_Red_Dot\": 4 | slots.optic.attachments.Test_Red_Dot | expected a string",
        "\"red_dot\": \"ads_red_dot\" | \"red_dot\": \"ads_blue\" | opticAnchors.red_dot | not in anchors",
        "\"stock\": \"tip_stock\" | \"stock\": \"tip_other\" | tips.stock | not in points",
        "[8, 9, 0] | [8, 9] | points.tip_stock.model | expected [x, y, z]",
        "[8, 9, 0] | [8, 9, null] | points.tip_stock.model[2] | expected a number",
        "{\"ads_stock\": [0 | {\"ads_other\": [0 | points.tip_stock.ownerAds.ads_other | unknown anchor",
    })
    void rejectsInvalidRuntimeMap(String find, String replace, String key, String problem) throws Exception {
        assertInvalid("pistol-map.json", find, replace, key, problem);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "gun-motion-v1 | gun-runtime-v1 | schema | expected \"gun-motion-v1\"",
        "\"ticks\": 5 | \"ticks\": 0 | clips.ads_in.ticks | must be 1..",
        "\"ticks\": 5, | `` | clips.ads_in.ticks | missing",
        "\"ticks\": 5, \"channels\": {} | \"ticks\": 5, \"channels\": {\"slyde\": [[0, 0]]} | clips.ads_in.channels.slyde | unknown channel",
        "\"ticks\": 5, \"channels\": {} | \"ticks\": 5, \"channels\": {\"aim\": []} | clips.ads_in.channels.aim | at least 1 point",
        "\"ticks\": 5, \"channels\": {} | \"ticks\": 5, \"channels\": {\"aim\": [[0, 0, 1]]} | clips.ads_in.channels.aim[0] | expected [time, value]",
        "\"ticks\": 5, \"channels\": {} | \"ticks\": 5, \"channels\": {\"aim\": [[0, 1.5]]} | clips.ads_in.channels.aim[0][1] | must be 0..1",
        "\"ticks\": 5, \"channels\": {} | \"ticks\": 5, \"channels\": {\"aim\": [[0.5, 0], [0.4, 1]]} | clips.ads_in.channels.aim[1][0] | must not decrease",
        "\"ticks\": 5, | \"ticks\": 5, \"phases\": {}, | clips.ads_in.phases | only reload clips",
        "{\"t\": 0.9, \"name\": \"slide_release\"} | {\"t\": 0.9} | clips.reload_empty.cues[4].name | missing",
        "\"open\": [0, 0.1] | \"open\": [0.1, 0] | clips.reload_partial.phases.open | after its end",
        "\"body\": [0.1, 0.8] | \"body\": [0.05, 0.8] | clips.reload_partial.phases.body | before the previous phase ends",
        "\"body\": [0.1, 0.8] | \"body\": [0.5, 0.8] | clips.reload_partial.cues[0].t | no phase contains 0.3",
    })
    void rejectsInvalidMotions(String find, String replace, String key, String problem) throws Exception {
        assertInvalid("pistol-motion.json", find, replace, key, problem);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "`{\"schema\": \"gun-motion-v1\", \"clips\": {` | invalid JSON",
        "`{\"schema\": \"gun-motion-v1\", \"clips\": {},}` | invalid JSON",
        "`{schema: 'gun-motion-v1'}` | invalid JSON",
        "`{\"schema\": \"gun-motion-v1\"} {}` | $",
        "`{\"schema\": \"gun-motion-v1\", \"clips\": {}}` | at least 1 clip",
        "`{\"schema\": \"gun-motion-v1\", \"clips\": NaN}` | invalid JSON",
        "`[]` | expected an object",
        "`null` | expected an object",
        "`` | invalid JSON",
    })
    void rejectsMalformedJson(String json, String problem) throws IOException {
        Path file = Files.writeString(folder.resolve("broken.json"), json);
        AnimationDataException ex = assertThrows(AnimationDataException.class, () -> MotionSet.load(file));
        assertTrue(ex.getMessage().contains("broken.json") && ex.getMessage().contains(problem), ex.getMessage());
    }

    @Test
    void mirrorsPointsForLeftHand() throws Exception {
        RuntimeMap.Point point = RuntimeMap.load(resource("pistol-map.json")).point("tip_stock");
        assertEquals(new RuntimeMap.HandPoint(point.ownerHip(), point.ownerAds(), point.observer()), point.hand(false));

        RuntimeMap.HandPoint left = point.hand(true);
        assertEquals(new RuntimeMap.Vec(-0.3, -0.2, 0.8), left.ownerHip());
        assertEquals(Map.of("ads_stock", new RuntimeMap.Vec(0, -0.1, 0.9)), left.ownerAds());
        assertEquals(new RuntimeMap.Vec(-0.4, -0.4, 0.9), left.observer());
        assertEquals(point, new RuntimeMap.Point(point.model(), point.ownerHip(), point.ownerAds(), point.observer()));
    }

    @Test
    void usesExplicitLeftHand() throws Exception {
        String json = Files.readString(resource("pistol-map.json")).replace("\"model\": [8, 9, 0]", "\"model\": [8, 9, 0], "
            + "\"left\": {\"ownerHip\": [-0.5, 1, 2], \"ownerAds\": {\"ads_stock\": [0.1, 3, 4]}, \"observer\": [-0.6, 5, 6]}");
        RuntimeMap map = RuntimeMap.load(Files.writeString(folder.resolve("left.json"), json));

        assertEquals(new RuntimeMap.HandPoint(new RuntimeMap.Vec(-0.5, 1, 2), Map.of("ads_stock", new RuntimeMap.Vec(0.1, 3, 4)),
            new RuntimeMap.Vec(-0.6, 5, 6)), map.point("tip_stock").hand(true));
        assertEquals(new RuntimeMap.Vec(0.3, -0.2, 0.8), map.point("tip_stock").hand(false).ownerHip());
        assertEquals(new RuntimeMap.Vec(-0.3, -0.2, 1), map.point("tip_suppressed").hand(true).ownerHip()); // still mirrored
    }

    private RuntimeMap.Point loadTip(String extraKeys) throws Exception {
        String json = Files.readString(resource("pistol-map.json")).replace("\"model\": [8, 9, 0]", "\"model\": [8, 9, 0]" + extraKeys);
        return RuntimeMap.load(Files.writeString(folder.resolve("aimed.json"), json)).point("tip_stock");
    }

    private RuntimeMap loadWithPose(String pose) throws Exception {
        String json = Files.readString(resource("pistol-map.json")).replace("\"slots\": {", "\"observerAimedPose\": " + pose + ", \"slots\": {");
        return RuntimeMap.load(Files.writeString(folder.resolve("pose.json"), json));
    }

    @Test
    void readsAimedPivot() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertNull(map.observerAimedPivot(false));
        assertNull(map.observerAimedPivot(true));

        map = loadWithPose("{\"pose\": \"BOW\", \"headPitch\": 0, \"pivot\": {\"right\": [0.3, -0.25, 0]}}");
        assertEquals(new RuntimeMap.Vec(0.3, -0.25, 0), map.observerAimedPivot(false));
        assertEquals(new RuntimeMap.Vec(-0.3, -0.25, 0), map.observerAimedPivot(true));

        map = loadWithPose("{\"pose\": \"BOW\", \"headPitch\": 0, \"pivot\": {\"right\": [0.3, -0.25, 0], \"left\": [-0.4, -0.2, 0.1]}}");
        assertEquals(new RuntimeMap.Vec(-0.4, -0.2, 0.1), map.observerAimedPivot(true));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "null | observerAimedPose | expected an object",
        "{\"pose\": \"SPEAR\", \"headPitch\": 0} | observerAimedPose.pose | only \"BOW\"",
        "{\"pose\": \"BOW\", \"headPitch\": 10} | observerAimedPose.headPitch | must be 0",
        "{\"pose\": \"BOW\", \"headPitch\": 0, \"pivot\": {}} | observerAimedPose.pivot.right | missing",
        "{\"pose\": \"BOW\", \"headPitch\": 0, \"pivot\": {\"right\": [0, 0, 0], \"left\": [0, 0]}} | observerAimedPose.pivot.left | expected [x, y, z]",
    })
    void rejectsInvalidAimedPose(String pose, String key, String problem) throws Exception {
        assertInvalid("pistol-map.json", "\"slots\": {", "\"observerAimedPose\": " + pose + ", \"slots\": {", key, problem);
    }

    /**
     * The flash and the casing of a finished weapon can be separate entities, and only stand-ins are fixtures.
     */
    @Test
    void acceptsMapWithoutFlashCasingAndFixture() throws Exception {
        String json = Files.readString(resource("routed-map.json"));
        for (String key : List.of("\"fixture\": true,", "\"flash\":{\"component\":\"minecraft:custom_model_data\",\"type\":\"floats\",\"index\":5},",
            "\"casing\":{\"component\":\"minecraft:custom_model_data\",\"type\":\"floats\",\"index\":6},", ",\"casing\":4")) {
            assertTrue(json.contains(key), key);
            json = json.replace(key, "");
        }
        RuntimeMap map = RuntimeMap.load(Files.writeString(folder.resolve("finished.json"), json));
        assertFalse(map.fixture());
        assertEquals(new ChannelFrame(0, 6, 0, 0, 0), map.quantize(new PoseSample(null, 0, 0, 1, 0, 0, null, 0, 2, 0.5)));
    }

    @Test
    void readsAimedObserver() throws Exception {
        RuntimeMap.Vec observer = new RuntimeMap.Vec(0.4, -0.4, 0.9);
        RuntimeMap.Vec aimed = new RuntimeMap.Vec(0.1, 0.2, 1.3);

        RuntimeMap.Point point = loadTip("");
        assertEquals(observer, point.hand(false).observerAimed());
        assertEquals(new RuntimeMap.Vec(-0.4, -0.4, 0.9), point.hand(true).observerAimed());

        point = loadTip(", \"observerAimed\": [0.1, 0.2, 1.3]");
        assertEquals(observer, point.hand(false).observer());
        assertEquals(aimed, point.hand(false).observerAimed());
        assertEquals(new RuntimeMap.Vec(-0.1, 0.2, 1.3), point.hand(true).observerAimed());

        String left = "\"left\": {\"ownerHip\": [-0.5, 1, 2], \"ownerAds\": {\"ads_stock\": [0, 3, 4]}, \"observer\": [-0.6, 5, 6]";
        point = loadTip(", \"observerAimed\": [0.1, 0.2, 1.3], " + left + ", \"observerAimed\": [-0.7, 8, 9]}");
        assertEquals(aimed, point.hand(false).observerAimed());
        assertEquals(new RuntimeMap.Vec(-0.7, 8, 9), point.hand(true).observerAimed());

        point = loadTip(", \"observerAimed\": [0.1, 0.2, 1.3], " + left + "}");
        assertEquals(new RuntimeMap.Vec(-0.6, 5, 6), point.hand(true).observerAimed()); // the observer of the same hand
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "\"observerAimed\": [0, 0] | observerAimed | expected [x, y, z]",
        "\"observerAimed\": null | observerAimed | expected a list",
        "\"observerAimed\": [0, \"1\", 0] | observerAimed[1] | expected a number",
        "\"left\": {\"ownerHip\": [0, 0, 0], \"ownerAds\": {\"ads_stock\": [0, 0, 0]}, \"observer\": [0, 0, 0], \"observerAimed\": 1} | left.observerAimed | expected a list",
    })
    void rejectsInvalidAimedObserver(String keys, String key, String problem) throws Exception {
        assertInvalid("pistol-map.json", "\"model\": [8, 9, 0]", "\"model\": [8, 9, 0], " + keys, "points.tip_stock." + key, problem);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "null | left | expected an object",
        "{\"ownerAds\": {\"ads_stock\": [0, 0, 0]}, \"observer\": [0, 0, 0]} | left.ownerHip | missing",
        "{\"ownerHip\": [0, 0, 0], \"observer\": [0, 0, 0]} | left.ownerAds | missing",
        "{\"ownerHip\": [0, 0, 0], \"ownerAds\": {\"ads_stock\": [0, 0, 0]}} | left.observer | missing",
        "{\"ownerHip\": [0, 0], \"ownerAds\": {\"ads_stock\": [0, 0, 0]}, \"observer\": [0, 0, 0]} | left.ownerHip | expected [x, y, z]",
        "{\"ownerHip\": [0, 0, 0], \"ownerAds\": {\"ads_other\": [0, 0, 0]}, \"observer\": [0, 0, 0]} | left.ownerAds.ads_other | unknown anchor",
        "{\"ownerHip\": [0, 0, 0], \"ownerAds\": {}, \"observer\": [0, 0, 0]} | left.ownerAds.ads_stock | right hand has this anchor",
    })
    void rejectsInvalidLeftHand(String left, String key, String problem) throws Exception {
        assertInvalid("pistol-map.json", "\"model\": [8, 9, 0]", "\"model\": [8, 9, 0], \"left\": " + left, "points.tip_stock." + key, problem);
    }

    @ParameterizedTest
    @ValueSource(strings = {"G19_Gen6", "Example_SMG"})
    void loadsGeneratedFiles(String weapon) throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("generated/" + weapon + "/runtime-map.json"));
        MotionSet motions = MotionSet.load(resource("generated/" + weapon + "/motion.json"));
        assertTrue(motions.clipNames().containsAll(map.reloadClips()));
        assertEquals(ChannelFrame.IDLE, map.quantize(new PoseSample(null, 0, 0, 0, 0, 0, null, 0, 0)));

        // Only this weapon has positions for the raised arm
        assertEquals(weapon.equals("G19_Gen6") ? new RuntimeMap.Vec(0.292969, -0.33, 0) : null, map.observerAimedPivot(false));
        assertEquals(weapon.equals("G19_Gen6") ? new RuntimeMap.Vec(-0.292969, -0.33, 0) : null, map.observerAimedPivot(true));
        for (RuntimeMap.Point point : map.points().values()) {
            for (boolean leftHand : new boolean[]{false, true})
                assertEquals(weapon.equals("G19_Gen6"), !point.hand(leftHand).observerAimed().equals(point.hand(leftHand).observer()));
        }

        // These casing positions are not mirrored, since the ejection port stays on the right side
        RuntimeMap.Point eject = map.point("fx_eject");
        double right = eject.hand(false).ownerAds().get("ads_stock").x();
        assertTrue(right > 0.0);
        assertEquals(right, eject.hand(true).ownerAds().get("ads_stock").x());
        assertTrue(eject.hand(true).ownerHip().x() < 0.0);
    }

    @Test
    void loadsLayoutOfFinishedWeapon() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("routed-map.json"));
        assertEquals(new RuntimeMap.Steps(6, 0, 2, 8, 5, 40, 4), map.steps());
        assertFalse(map.channels().containsKey(RuntimeMap.MAG));
        assertTrue(map.channels().containsKey(RuntimeMap.HIDE_SUPPORT_HAND));

        // pose = 6 + anchor * 48 + (aimStep - 1) * 6 + kick, and 150 + frame while reloading
        assertEquals(6 + 48 + 7 * 6 + 4, body(map, "ads_red_dot", 1, 1, null, 0));
        assertEquals(6 + 2 * 48 + 3 * 6, body(map, "ads_ring_sight", 0.5, 0, null, 0));
        assertEquals(170, body(map, null, 0, 0, "reload_partial", 0.5));
        assertEquals(170, body(map, null, 0, 0, "reload_empty", 0.5)); // same poses
        assertEquals(new ChannelFrame(4, 6, 0, 2, 1, 4, 2), map.quantize(new PoseSample(null, 0, 1, 1, 1, 1, null, 0, 1, 0.5)));
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0.1, 0", "0.2, 1", "0.6, 2", "0.9, 4", "1, 4", "-0.05, 0", "-0.1, 5", "-1, 5"})
    void choosesNearestKick(double kick, int step) throws Exception {
        ChannelFrame frame = RuntimeMap.load(resource("routed-map.json")).quantize(new PoseSample(null, 0, kick, 0, 0, 0, null, 0, 0));
        assertEquals(step, frame.kick());
        assertEquals(step, frame.body());
    }

    @Test
    void oldLayoutHasNoNewChannels() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("pistol-map.json"));
        assertEquals(List.of(0.0, 0.5, 1.0), map.kickValues());
        assertEquals(new ChannelFrame(2, 0, 0, 0, 0), map.quantize(new PoseSample(null, 0, 1, 0, 0, 0, null, 0, 0, 1)));
        assertEquals(new ChannelFrame(0, 0, 0, 0, 0), map.quantize(new PoseSample(null, 0, -1, 0, 0, 0, null, 0, 0)));
        assertEquals("red_dot", map.value("optic", "red_dot"));
    }

    @Test
    void resolvesStringValues() throws Exception {
        RuntimeMap map = RuntimeMap.load(resource("routed-map.json"));
        assertEquals("Red_Dot", map.choice("optic", List.of("Red_Dot")));
        assertEquals("Red_Dot", map.value("optic", "Red_Dot"));
        assertEquals("stock", map.value("optic", "stock"));
        assertEquals("stock", map.value("optic", "Unknown"));
        assertEquals("long_tube", map.value("muzzle", map.choice("muzzle", List.of("Test_Suppressor"))));
        assertEquals("none", map.value("muzzle", "stock"));
        assertEquals("stock", map.value("unknown_slot", "Red_Dot"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "[0,0.25,0.5,0.75,1,-0.15] | [0,0.25] | kickValues | expected 6 values",
        "[0,0.25,0.5,0.75,1,-0.15] | [0,0.25,0.5,0.75,1,-1.5] | kickValues[5] | must be -1..1",
        "[0,0.25,0.5,0.75,1,-0.15] | [0,0.25,0.5,0.75,1,1] | kickValues[5] | duplicate",
        "[0,0.25,0.5,0.75,1,-0.15] | [1,0.25,0.5,0.75,0,-0.15] | kickValues | first value must be 0",
        "{\"reload_empty\":\"reload_partial\"} | {\"reload_empty\":\"other\"} | reloadAliases.reload_empty | not in reloadClips",
        "\"suppressor\":\"long_tube\" | \"other\":\"long_tube\" | slots.muzzle.values.other | no attachment uses this choice",
        "\"type\":\"flags\",\"index\":2 | \"type\":\"floats\",\"index\":9 | channels.hide_support_hand.type | expected flags",
        "\"casing\":4 | \"casing\":-4 | steps.casing | must be 0..",
    })
    void rejectsInvalidNewKeys(String find, String replace, String key, String problem) throws Exception {
        assertInvalid("routed-map.json", find, replace, key, problem);
    }

    @Test
    void loadsAllClips() throws Exception {
        MotionSet motions = MotionSet.load(resource("routed-motion.json"));
        assertEquals(Set.of("ads_in", "ads_in__red_dot", "ads_in__ring_sight", "ads_out", "ads_out__red_dot", "ads_out__ring_sight",
            "fire_ads", "fire_ads__red_dot", "fire_ads__ring_sight", "fire_ads_empty_hold", "fire_ads_empty_hold__red_dot",
            "fire_ads_empty_hold__ring_sight", "fire_hip", "fire_hip_empty_hold", "reload_partial", "reload_empty"), motions.clipNames());

        MotionSet.Clip partial = motions.clip("reload_partial");
        assertEquals(new MotionSet.Range(0, 0), partial.phases().get(ActionPhase.OPEN));
        assertEquals(new MotionSet.Range(1, 1), partial.phases().get(ActionPhase.CLOSE));
        assertEquals(-0.15, motions.clip("fire_hip").channel("kick").at(0.75), 1e-9);
        assertInvalid("routed-motion.json", "\"casing\":[[0,0],[0.2,0],[1,1]]", "\"casing\":[[0,-0.1]]", "clips.fire_hip.channels.casing[0][1]", "must be 0..1");
    }

    @Test
    void routesClipsByOptic() throws Exception {
        ClipRoutes routes = new ClipRoutes(Map.of("Red_Dot", new ClipRoutes.Optic("ads_in__red_dot", null, "fire_ads__red_dot", "fire_ads_empty_hold__red_dot")),
            new ClipRoutes.Hip(null, null), new ClipRoutes.Reload(null, "reload_partial"));
        routes.validate(MotionSet.load(resource("routed-motion.json")));
        assertEquals("ads_in__red_dot", routes.enter("Red_Dot"));
        assertEquals("ads_out", routes.exit("Red_Dot")); // not configured
        assertEquals("fire_ads__red_dot", routes.aimedShot("Red_Dot", false));
        assertEquals("fire_ads_empty_hold__red_dot", routes.aimedShot("Red_Dot", true));
        assertEquals("ads_in", routes.enter("stock"));
        assertEquals("fire_ads_empty_hold", routes.aimedShot(null, true));
        assertEquals("fire_hip", routes.hipShot(false));
        assertEquals("fire_hip_empty_hold", routes.hipShot(true));
        assertEquals("reload_partial", routes.reload(true));
        assertEquals("reload_partial", routes.reload(false));
    }

    @Test
    void rejectsUnknownRoutes() throws Exception {
        MotionSet motions = MotionSet.load(resource("rifle-motion.json"));
        ClipRoutes.DEFAULT.validate(motions); // default clips may be missing

        ClipRoutes optic = new ClipRoutes(Map.of("Red_Dot", new ClipRoutes.Optic(null, null, "fire_ads_red_dot", null)), new ClipRoutes.Hip(null, null), new ClipRoutes.Reload(null, null));
        assertEquals("Optics.Red_Dot.Shot: unknown clip 'fire_ads_red_dot', choose from [fire_hip, reload_empty]",
            assertThrows(IllegalArgumentException.class, () -> optic.validate(motions)).getMessage());

        ClipRoutes reload = new ClipRoutes(Map.of(), new ClipRoutes.Hip(null, null), new ClipRoutes.Reload("fire_hip", null));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> reload.validate(motions)).getMessage().startsWith("Reload.Partial: 'fire_hip' is not a reload clip"));
    }

    @Test
    void reportsMissingFile() {
        assertThrows(NoSuchFileException.class, () -> RuntimeMap.load(folder.resolve("missing.json")));
    }

    @Test
    void validatesFireProfile() {
        assertThrows(IllegalArgumentException.class, () -> new FireProfile(true, -1, 4, 4, 1, 1, true, Set.of(), Map.of(), null));
        assertThrows(IllegalArgumentException.class, () -> new FireProfile(true, 5, 4, 4, Double.NaN, 1, true, Set.of(), Map.of(), null));

        FireProfile.MuzzleOptions stock = new FireProfile.MuzzleOptions(true, 2, 1, 1);
        FireProfile profile = new FireProfile(true, 5, 4, 4, 1, 1, true, Set.of(), Map.of("stock", stock), null);
        assertSame(stock, profile.muzzle(null));
        assertSame(stock, profile.muzzle("unknown"));
    }
}

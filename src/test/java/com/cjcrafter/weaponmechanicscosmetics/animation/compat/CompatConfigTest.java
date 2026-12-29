/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat;

import me.deecaad.core.file.MapConfigLike;
import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CompatConfigTest {

    private static CompatConfig parse(Object... entries) throws SerializerException {
        Map<String, MapConfigLike.Holder> config = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2)
            config.put((String) entries[i], new MapConfigLike.Holder(entries[i + 1], 0));
        File file = new File("test.yml");
        return CompatConfig.parse(new SerializeData(file, null, new MapConfigLike(config).setDebugInfo(file, "", "")));
    }

    @Test
    void everythingIsOffByDefault() throws SerializerException {
        assertSame(CompatConfig.NONE, parse());
        assertFalse(CompatConfig.NONE.hasTemplate());
        assertNull(CompatConfig.NONE.rig());
    }

    @Test
    void readsTheTemplate() throws SerializerException {
        CompatConfig config = parse("Items_Adder_Template", "guns:g19");
        assertTrue(config.hasTemplate());
        assertEquals("guns:g19", config.itemsAdderTemplate());
    }

    @Test
    void templateNeedsANamespace() {
        assertThrows(SerializerException.class, () -> parse("Items_Adder_Template", "g19"));
    }

    @Test
    void modelEngineHasToBeEnabled() throws SerializerException {
        assertNull(parse("Model_Engine", Map.of(), "Model_Engine.Model", "g19").rig());
        assertNull(parse("Model_Engine", Map.of(), "Model_Engine.Enabled", false, "Model_Engine.Model", "g19").rig());
        assertEquals("g19", parse("Model_Engine", Map.of(), "Model_Engine.Enabled", true, "Model_Engine.Model", "g19").rig().model());
    }

    @Test
    void enabledModelEngineNeedsAModel() {
        assertThrows(SerializerException.class, () -> parse("Model_Engine", Map.of(), "Model_Engine.Enabled", true));
    }

    @Test
    void readsTheRig() throws SerializerException {
        RigOptions rig = parse("Model_Engine", Map.of(), "Model_Engine.Enabled", true, "Model_Engine.Model", "g19", "Model_Engine.Scale", 0.25,
            "Model_Engine.Origin", "0 18 0", "Model_Engine.Parts", List.of("optic red_dot optic_red_dot", "magazine stock mag_stock"),
            "Model_Engine.Action", List.of("slide 0 0 8"), "Model_Engine.Hidden", List.of("support_hand")).rig();
        assertEquals(0.25, rig.scale());
        assertEquals(new RigOptions.Vec(0, 18, 0), rig.origin());
        assertEquals(new RigOptions.Vec(0, 0, 0), rig.translation());
        assertEquals(new RigOptions.Vec(0, 0, 8), rig.action().get("slide"));
        assertEquals(new RigOptions.Part(3, "stock", "mag_stock"), rig.parts().get(1));
    }

    @Test
    void mistakesInTheRigAreReported() {
        for (Object[] wrong : new Object[][]{{"Origin", "0 18"}, {"Origin", "a b c"}, {"Parts", List.of("optic red_dot")},
            {"Parts", List.of("scope red_dot optic_red_dot")}, {"Action", List.of("slide 0 0 x")}, {"Scale", 0.0}})
            assertThrows(SerializerException.class, () -> parse("Model_Engine", Map.of(), "Model_Engine.Enabled", true, "Model_Engine.Model", "g19",
                "Model_Engine." + wrong[0], wrong[1]), String.valueOf(wrong[0]));
    }

    @Test
    void onlyFittedPartsAreVisible() {
        RigOptions rig = new RigOptions("g19", 1, new RigOptions.Vec(0, 0, 0), new RigOptions.Vec(0, 0, 0),
            List.of(new RigOptions.Part(0, "red_dot", "optic_red_dot"), new RigOptions.Part(2, "light", "rail_light"), new RigOptions.Part(3, "stock", "mag_stock")),
            Map.of(), java.util.Set.of("fx_library"));
        List<String> fitted = List.of("red_dot", "stock", "light", "stock", "stock");
        List<String> stock = List.of("stock", "stock", "stock", "stock", "stock");
        assertEquals(true, rig.isVisible("optic_red_dot", fitted, false));
        assertEquals(false, rig.isVisible("optic_red_dot", stock, false));
        assertEquals(true, rig.isVisible("mag_stock", stock, false));
        assertEquals(false, rig.isVisible("mag_stock", List.of("stock", "stock", "stock", "fast_mag"), false));
        assertEquals(true, rig.isVisible("mag_stock", List.of(), false));
        assertEquals(false, rig.isVisible("fx_library", fitted, false));
        assertNull(rig.isVisible("frame", fitted, false));
        assertEquals(false, rig.isVisible("rail_light_on", fitted, false));
        assertEquals(true, rig.isVisible("rail_light_off", fitted, false));
        assertEquals(true, rig.isVisible("rail_light_on", fitted, true));
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat;

import me.deecaad.core.file.SerializeData;
import me.deecaad.core.file.SerializerException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The optional ItemsAdder and ModelEngine options of 1 weapon. Both plugins may be missing, in which
 * case the options are ignored.
 *
 * @param itemsAdderTemplate The namespaced id of an ItemsAdder item, or null.
 * @param rig                The ModelEngine model for observers, or null when it is not enabled.
 */
public record CompatConfig(@Nullable String itemsAdderTemplate, @Nullable RigOptions rig) {

    public static final CompatConfig NONE = new CompatConfig(null, null);

    private static final Pattern NAMESPACED_ID = Pattern.compile("[0-9a-z_.-]+:[0-9a-zA-Z_./-]+");

    /**
     * @param data The Cosmetics.Animation section of a weapon.
     */
    public static @NotNull CompatConfig parse(@NotNull SerializeData data) throws SerializerException {
        String template = data.of("Items_Adder_Template").get(String.class).orElse(null);
        if (template != null && !NAMESPACED_ID.matcher(template).matches())
            throw data.exception("Items_Adder_Template", "Expected a namespaced id like 'namespace:id'", "Found value: " + template);

        RigOptions rig = null;
        if (data.has("Model_Engine") && data.of("Model_Engine.Enabled").getBool().orElse(false))
            rig = RigOptions.parse(data);

        return template == null && rig == null ? NONE : new CompatConfig(template, rig);
    }

    public boolean hasTemplate() {
        return itemsAdderTemplate != null;
    }
}

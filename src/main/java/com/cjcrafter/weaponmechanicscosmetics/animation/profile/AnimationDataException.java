/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Thrown when an animation file has invalid content. The message names the file and the key.
 */
public final class AnimationDataException extends IOException {

    private final String key;

    public AnimationDataException(@NotNull Path file, @NotNull String key, @NotNull String problem) {
        super(file + ": " + key + ": " + problem);
        this.key = key;
    }

    /**
     * Returns the path to the invalid value, like "clips.fire_hip.channels.kick[2]", or "$" for the
     * whole file.
     */
    public @NotNull String getKey() {
        return key;
    }
}

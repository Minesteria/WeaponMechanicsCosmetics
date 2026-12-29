/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import org.jetbrains.annotations.NotNull;

/**
 * Which authored clip is playing, for renderers that play whole clips instead of a {@link PoseSample}.
 *
 * @param clip       The id of the clip, after {@link com.cjcrafter.weaponmechanicscosmetics.animation.profile.ClipRoutes}.
 * @param time       The position in the clip, 0..1. This can move backwards.
 * @param generation Changes when a clip starts again.
 */
public record ClipPlayback(@NotNull String clip, double time, long generation) {
}

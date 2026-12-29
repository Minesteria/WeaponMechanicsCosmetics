/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Chooses which clip is played for each action. Every clip that is null, and every optic that is not
 * listed, uses the default clip name.
 *
 * @param optics The clips for each optic key, including "stock".
 */
public record ClipRoutes(@NotNull Map<String, Optic> optics, @NotNull Hip hip, @NotNull Reload reload) {

    public static final ClipRoutes DEFAULT = new ClipRoutes(Map.of(), new Hip(null, null), new Reload(null, null));

    public ClipRoutes {
        optics = Map.copyOf(optics);
    }

    public @NotNull String enter(@Nullable String optic) {
        return or(optic(optic).enter(), MotionSet.ADS_IN);
    }

    public @NotNull String exit(@Nullable String optic) {
        return or(optic(optic).exit(), MotionSet.ADS_OUT);
    }

    /**
     * Returns the clip of an aimed shot.
     *
     * @param last Whether the last round holds the action open.
     */
    public @NotNull String aimedShot(@Nullable String optic, boolean last) {
        return last ? or(optic(optic).last(), MotionSet.FIRE_ADS + MotionSet.EMPTY_HOLD_SUFFIX)
            : or(optic(optic).shot(), MotionSet.FIRE_ADS);
    }

    public @NotNull String hipShot(boolean last) {
        return last ? or(hip.last(), MotionSet.FIRE_HIP + MotionSet.EMPTY_HOLD_SUFFIX) : or(hip.shot(), MotionSet.FIRE_HIP);
    }

    public @NotNull String reload(boolean empty) {
        return empty ? or(reload.empty(), MotionSet.RELOAD_EMPTY) : or(reload.partial(), MotionSet.RELOAD_PARTIAL);
    }

    /**
     * Checks that every configured clip exists. Defaults may be missing.
     *
     * @throws IllegalArgumentException Names the key, the clip, and the clips to choose from.
     */
    public void validate(@NotNull MotionSet motions) {
        optics.forEach((name, optic) -> {
            require(motions, "Optics." + name + ".Enter", optic.enter());
            require(motions, "Optics." + name + ".Exit", optic.exit());
            require(motions, "Optics." + name + ".Shot", optic.shot());
            require(motions, "Optics." + name + ".Last", optic.last());
        });
        require(motions, "Hip.Shot", hip.shot());
        require(motions, "Hip.Last", hip.last());
        requireReload(motions, "Reload.Partial", reload.partial());
        requireReload(motions, "Reload.Empty", reload.empty());
    }

    private static void require(MotionSet motions, String key, @Nullable String clip) {
        if (clip != null && motions.clip(clip) == null)
            throw new IllegalArgumentException(key + ": unknown clip '" + clip + "', choose from " + motions.clipNames().stream().sorted().toList());
    }

    private static void requireReload(MotionSet motions, String key, @Nullable String clip) {
        require(motions, key, clip);
        if (clip != null && motions.clip(clip).phases().isEmpty())
            throw new IllegalArgumentException(key + ": '" + clip + "' is not a reload clip, since it has no phases");
    }

    private Optic optic(@Nullable String key) {
        return key == null ? Optic.DEFAULT : optics.getOrDefault(key, Optic.DEFAULT);
    }

    private static String or(@Nullable String clip, String defaultClip) {
        return clip != null ? clip : defaultClip;
    }

    /**
     * @param shot A normal aimed shot.
     * @param last The aimed shot of the last round.
     */
    public record Optic(@Nullable String enter, @Nullable String exit, @Nullable String shot, @Nullable String last) {

        private static final Optic DEFAULT = new Optic(null, null, null, null);
    }

    public record Hip(@Nullable String shot, @Nullable String last) {
    }

    public record Reload(@Nullable String partial, @Nullable String empty) {
    }
}

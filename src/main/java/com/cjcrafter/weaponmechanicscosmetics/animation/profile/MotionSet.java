/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The motion clips of a weapon, loaded from a motion.json file. Every clip is optional.
 * Immutable, so any thread can read it.
 */
public final class MotionSet {

    public static final String SCHEMA = "gun-motion-v1";

    public static final String ADS_IN = "ads_in";
    public static final String ADS_OUT = "ads_out";
    public static final String RELOAD_PARTIAL = "reload_partial";
    public static final String RELOAD_EMPTY = "reload_empty";
    public static final String FIRE_HIP = "fire_hip";
    public static final String FIRE_ADS = "fire_ads";
    public static final String EMPTY_HOLD_SUFFIX = "_empty_hold";

    private static final String RELOAD_PREFIX = "reload_";
    private static final List<String> CHANNELS = List.of("aim", "casing", "kick", "mag", "reload", "slide", "trigger");
    private static final int MAX_TICKS = 72000;

    private final Map<String, Clip> clips;

    private MotionSet(Map<String, Clip> clips) {
        this.clips = Map.copyOf(clips);
    }

    public static @NotNull MotionSet load(@NotNull Path file) throws IOException {
        JsonData clipData = JsonData.read(file, SCHEMA).get("clips");
        Map<String, Clip> clips = new LinkedHashMap<>();
        for (Map.Entry<String, JsonData> entry : clipData.entries().entrySet())
            clips.put(entry.getKey(), readClip(entry.getKey(), entry.getValue()));
        if (clips.isEmpty())
            throw clipData.error("must contain at least 1 clip");
        return new MotionSet(clips);
    }

    /**
     * Returns the clip, or null when the weapon doesn't have it.
     */
    public @Nullable Clip clip(@NotNull String name) {
        return clips.get(name);
    }

    public @NotNull Set<String> clipNames() {
        return clips.keySet();
    }

    private static Clip readClip(String name, JsonData data) throws AnimationDataException {
        int ticks = data.get("ticks").integer(1, MAX_TICKS);

        Map<String, Curve> channels = new LinkedHashMap<>();
        for (Map.Entry<String, JsonData> entry : data.get("channels").entries().entrySet()) {
            if (!CHANNELS.contains(entry.getKey()))
                throw entry.getValue().error("unknown channel, expected one of " + CHANNELS);
            // A weapon can swing past its rest pose
            channels.put(entry.getKey(), readCurve(entry.getValue(), entry.getKey().equals("kick") ? -1 : 0));
        }

        Map<ActionPhase, Range> phases = Map.of();
        if (name.startsWith(RELOAD_PREFIX))
            phases = readPhases(data.get("phases"));
        else if (!data.get("phases").isMissing())
            throw data.get("phases").error("only reload clips can have phases");

        List<ClipCue> cues = new ArrayList<>();
        Clip clip = new Clip(name, ticks, Map.copyOf(channels), cues, phases);
        if (!data.get("cues").isMissing()) {
            for (JsonData cue : data.get("cues").list()) {
                ClipCue clipCue = new ClipCue(cue.get("t").unit(), cue.get("name").string());
                if (!phases.isEmpty() && clip.phaseOf(clipCue.time()) == null)
                    throw cue.get("t").error("no phase contains " + clipCue.time() + ", so the cue would never play");
                cues.add(clipCue);
            }
        }
        return new Clip(name, ticks, clip.channels(), List.copyOf(cues), phases);
    }

    private static Curve readCurve(JsonData data, int min) throws AnimationDataException {
        List<double[]> points = new ArrayList<>();
        double previous = 0.0;
        for (JsonData pointData : data.list()) {
            List<JsonData> point = pointData.tuple("time", "value");
            double time = point.get(0).unit();
            if (time < previous)
                throw point.get(0).error("times must not decrease, got " + time + " after " + previous);
            previous = time;
            points.add(new double[]{time, point.get(1).number(min, 1)});
        }
        if (points.isEmpty())
            throw data.error("must contain at least 1 point");
        return new Curve(points);
    }

    private static Map<ActionPhase, Range> readPhases(JsonData data) throws AnimationDataException {
        Map<ActionPhase, Range> phases = new EnumMap<>(ActionPhase.class);
        double previous = 0.0;
        for (ActionPhase phase : ActionPhase.values()) {
            JsonData rangeData = data.get(phase.name().toLowerCase(Locale.ROOT));
            if (phase != ActionPhase.BODY && rangeData.isMissing()) {
                phases.put(phase, new Range(previous, previous));
                continue;
            }
            List<JsonData> range = rangeData.tuple("from", "to");
            double from = range.get(0).unit();
            double to = range.get(1).unit();
            if (from > to)
                throw rangeData.error("starts at " + from + ", after its end at " + to);
            if (from < previous)
                throw rangeData.error("starts at " + from + ", before the previous phase ends at " + previous);
            previous = to;
            phases.put(phase, new Range(from, to));
        }
        return Map.copyOf(phases);
    }

    /**
     * @param ticks    The default length.
     * @param channels The curve of each channel which moves.
     * @param phases   The time range of each phase, which can have no length. Empty when this is not a
     *                 reload clip.
     */
    public record Clip(@NotNull String name, int ticks, @NotNull Map<String, Curve> channels,
                       @NotNull List<ClipCue> cues, @NotNull Map<ActionPhase, Range> phases) {

        public @Nullable Curve channel(@NotNull String channel) {
            return channels.get(channel);
        }

        /**
         * Returns the only phase which plays a cue at the given time. A cue between 2 phases belongs to
         * the later one.
         */
        public @Nullable ActionPhase phaseOf(double time) {
            ActionPhase endsAt = null;
            for (ActionPhase phase : ActionPhase.values()) {
                Range range = phases.get(phase);
                if (range == null || range.from() == range.to())
                    continue;
                if (time >= range.from() && time < range.to())
                    return phase;
                if (time == range.to())
                    endsAt = phase;
            }
            return endsAt;
        }
    }

    public record ClipCue(double time, @NotNull String name) {
    }

    public record Range(double from, double to) {
    }
}

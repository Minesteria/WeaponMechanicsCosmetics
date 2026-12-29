/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.AnimationDataException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The authored movement of a casing right after the shot, relative to the ejection port.
 *
 * <p>
 * The axes are those of the art: x right, y up, z backward. Positions are in blocks, rotations are Rz * Ry * Rx
 * in degrees. Between the samples is a smooth curve through all of them, so the casing can continue with the
 * exact velocity of the last sample. Times are in milliseconds since the first sample.
 */
final class CasingMotion {

    static final String SCHEMA = "gun-casing-v1";

    private static final int CHANNELS = 6;
    private static final int MAX_SAMPLES = 64;
    private static final double MAX_MILLIS = 2000.0;
    private static final double MAX_DISTANCE = 4.0;
    private static final double MAX_SCALE = 16.0;

    /**
     * Used by weapons without their own file.
     */
    static final CasingMotion BUILT_IN = createBuiltIn();

    private final double[] times;
    private final double[][] values; // [sample][x, y, z, rotation x, y, z]
    private final double[][] slopes; // per millisecond
    private final double scale;
    private final double ownerScale;

    /**
     * @param times  In milliseconds, increasing. The first one is the release.
     * @param values The position and the rotation of each sample. Rotations may wrap around.
     */
    CasingMotion(double[] times, double[][] values, double scale, double ownerScale) {
        int count = times.length;
        this.times = new double[count];
        this.values = new double[count][];
        for (int i = 0; i < count; i++) {
            this.times[i] = times[i] - times[0];
            this.values[i] = values[i].clone();
            for (int channel = 3; i > 0 && channel < CHANNELS; channel++) {
                double turn = this.values[i][channel] - this.values[i - 1][channel];
                if (Math.abs(turn) > 180.0)
                    this.values[i][channel] -= 360.0 * Math.rint(turn / 360.0);
            }
        }
        this.slopes = createSlopes();
        this.scale = scale;
        this.ownerScale = ownerScale;
    }

    private static CasingMotion createBuiltIn() {
        double[] times = new double[9];
        double[][] values = new double[times.length][];
        for (int i = 0; i < times.length; i++) {
            times[i] = 40.0 + i * 20.0;
            double t = i * 0.02;
            values[i] = new double[]{0.03 + 2.2 * t, 0.02 + 1.1 * t - 8.0 * t * t, 0.8 * t, 440.0 * t, 1190.0 * t, 1875.0 * t};
        }
        return new CasingMotion(times, values, 0.47, 0.47);
    }

    /**
     * Each slope is the one of the parabola through the 3 closest samples.
     */
    private double[][] createSlopes() {
        int count = times.length;
        double[][] slopes = new double[count][CHANNELS];
        for (int i = 0; i < count; i++) {
            for (int channel = 0; channel < CHANNELS; channel++) {
                if (count == 2) {
                    slopes[i][channel] = secant(0, channel);
                    continue;
                }
                int middle = Math.clamp(i, 1, count - 2);
                double first = secant(middle - 1, channel);
                double second = secant(middle, channel);
                double curve = (second - first) / (times[middle + 1] - times[middle - 1]); // half of the second derivative
                slopes[i][channel] = first + curve * (2.0 * times[i] - times[middle - 1] - times[middle]);
            }
        }
        return slopes;
    }

    private double secant(int index, int channel) {
        return (values[index + 1][channel] - values[index][channel]) / (times[index + 1] - times[index]);
    }

    double durationMillis() {
        return times[times.length - 1];
    }

    /**
     * The scale of the item in the world.
     */
    double scale() {
        return scale;
    }

    /**
     * The scale at which the shooter sees the casing leave the weapon in first person.
     */
    double ownerScale() {
        return ownerScale;
    }

    private double evaluate(double millis, int channel, boolean isSlope) {
        double time = Math.clamp(millis, 0.0, durationMillis());
        int index = 0;
        while (index < times.length - 2 && time >= times[index + 1])
            index++;

        double length = times[index + 1] - times[index];
        double t = (time - times[index]) / length;
        double t2 = t * t;
        double from = values[index][channel];
        double to = values[index + 1][channel];
        double fromSlope = slopes[index][channel] * length;
        double toSlope = slopes[index + 1][channel] * length;
        if (isSlope) {
            return (6.0 * (t2 - t) * (from - to) + (3.0 * t2 - 4.0 * t + 1.0) * fromSlope + (3.0 * t2 - 2.0 * t) * toSlope) / length;
        }

        double t3 = t2 * t;
        return (2.0 * t3 - 3.0 * t2 + 1.0) * from + (t3 - 2.0 * t2 + t) * fromSlope + (3.0 * t2 - 2.0 * t3) * to + (t3 - t2) * toSlope;
    }

    @NotNull Vector3d position(double millis) {
        return new Vector3d(evaluate(millis, 0, false), evaluate(millis, 1, false), evaluate(millis, 2, false));
    }

    /**
     * Returns the velocity in blocks/s.
     */
    @NotNull Vector3d velocity(double millis) {
        return new Vector3d(evaluate(millis, 0, true), evaluate(millis, 1, true), evaluate(millis, 2, true)).mul(1000.0);
    }

    @NotNull Quaterniond rotation(double millis) {
        return new Quaterniond().rotationZYX(Math.toRadians(evaluate(millis, 5, false)), Math.toRadians(evaluate(millis, 4, false)),
            Math.toRadians(evaluate(millis, 3, false)));
    }

    /**
     * Returns the spin as an axis with a length in radians/s.
     */
    @NotNull Vector3d angularVelocity(double millis) {
        double y = Math.toRadians(evaluate(millis, 4, false));
        double z = Math.toRadians(evaluate(millis, 5, false));
        Vector3d speed = new Vector3d(evaluate(millis, 3, true), evaluate(millis, 4, true), evaluate(millis, 5, true)).mul(Math.toRadians(1000.0));

        // Each angle turns around an axis that the later rotations have moved
        Vector3d spin = new Vector3d(speed.x, 0.0, 0.0).rotateY(y);
        return spin.add(0.0, speed.y, 0.0).rotateZ(z).add(0.0, 0.0, speed.z);
    }

    /**
     * @throws AnimationDataException If the content is invalid. The message names the file and the key.
     */
    static @NotNull CasingMotion load(@NotNull Path file) throws IOException {
        JsonElement root;
        try (Reader reader = Files.newBufferedReader(file)) {
            root = JsonParser.parseReader(reader);
        } catch (JsonParseException ex) {
            AnimationDataException exception = new AnimationDataException(file, "$", "invalid JSON: " + ex.getMessage());
            exception.initCause(ex);
            throw exception;
        }
        if (!root.isJsonObject())
            throw new AnimationDataException(file, "$", "expected an object");

        JsonObject json = root.getAsJsonObject();
        JsonElement schema = json.get("schema");
        if (schema == null || !schema.isJsonPrimitive() || !schema.getAsString().equals(SCHEMA))
            throw new AnimationDataException(file, "schema", "expected \"" + SCHEMA + "\", got " + schema);

        double scale = scale(file, "scale", json.get("scale"));
        double ownerScale = json.has("ownerScale") ? scale(file, "ownerScale", json.get("ownerScale")) : scale;

        JsonElement list = json.get("samples");
        if (list == null || !list.isJsonArray())
            throw new AnimationDataException(file, "samples", "expected a list");
        JsonArray samples = list.getAsJsonArray();
        if (samples.size() < 2 || samples.size() > MAX_SAMPLES)
            throw new AnimationDataException(file, "samples", "expected 2.." + MAX_SAMPLES + " samples, got " + samples.size());

        double[] times = new double[samples.size()];
        double[][] values = new double[samples.size()][CHANNELS];
        for (int i = 0; i < samples.size(); i++) {
            String key = "samples[" + i + "]";
            if (!samples.get(i).isJsonObject())
                throw new AnimationDataException(file, key, "expected an object");
            JsonObject sample = samples.get(i).getAsJsonObject();

            times[i] = number(file, key + ".ms", sample.get("ms"));
            if (times[i] < 0.0 || times[i] > MAX_MILLIS)
                throw new AnimationDataException(file, key + ".ms", "must be 0.." + MAX_MILLIS + ", got " + times[i]);
            if (i > 0 && times[i] <= times[i - 1])
                throw new AnimationDataException(file, key + ".ms", "must be later than the previous sample");

            read(file, key + ".position", sample.get("position"), values[i], 0);
            read(file, key + ".rotation", sample.get("rotation"), values[i], 3);
            for (int channel = 0; channel < 3; channel++) {
                if (Math.abs(values[i][channel]) > MAX_DISTANCE)
                    throw new AnimationDataException(file, key + ".position", "must be in blocks and within " + MAX_DISTANCE + " of the ejection port, got " + values[i][channel]);
            }
        }
        return new CasingMotion(times, values, scale, ownerScale);
    }

    private static double scale(Path file, String key, JsonElement element) throws AnimationDataException {
        double scale = number(file, key, element);
        if (scale <= 0.0 || scale > MAX_SCALE)
            throw new AnimationDataException(file, key, "must be above 0 and at most " + MAX_SCALE + ", got " + scale);
        return scale;
    }

    private static void read(Path file, String key, JsonElement element, double[] values, int offset) throws AnimationDataException {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3)
            throw new AnimationDataException(file, key, "expected [x, y, z]");
        for (int i = 0; i < 3; i++)
            values[offset + i] = number(file, key + "[" + i + "]", element.getAsJsonArray().get(i));
    }

    private static double number(Path file, String key, JsonElement element) throws AnimationDataException {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber() || !Double.isFinite(element.getAsDouble()))
            throw new AnimationDataException(file, key, "expected a number, got " + element);
        return element.getAsDouble();
    }
}

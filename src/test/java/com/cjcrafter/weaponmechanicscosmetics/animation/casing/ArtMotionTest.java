/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.AnimationDataException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compares the motion with the final art of the G19. The art also has quaternions and velocities, which our own
 * format doesn't use, so they show whether the axes and the order of the rotations are understood correctly.
 */
class ArtMotionTest {

    private static final double UNIT = 0.0146484375;

    @TempDir
    Path folder;

    private Path file;
    private JsonObject art;
    private CasingMotion motion;

    @BeforeEach
    void setup() throws Exception {
        file = Path.of(ArtMotionTest.class.getResource("art-casing-motion.json").toURI());
        art = JsonParser.parseString(Files.readString(file)).getAsJsonObject();

        // The same conversion as in gunpack
        JsonObject json = new JsonObject();
        json.addProperty("schema", CasingMotion.SCHEMA);
        json.addProperty("scale", UNIT / 0.03125);
        JsonArray samples = new JsonArray();
        for (JsonElement element : art.getAsJsonArray("samples")) {
            JsonObject sample = new JsonObject();
            sample.add("ms", element.getAsJsonObject().get("tMs"));
            Vector3d position = vector(element.getAsJsonObject(), "translation").mul(UNIT);
            JsonArray array = new JsonArray();
            array.add(position.x);
            array.add(position.y);
            array.add(position.z);
            sample.add("position", array);
            sample.add("rotation", element.getAsJsonObject().get("eulerDegreesZYX"));
            samples.add(sample);
        }
        json.add("samples", samples);
        motion = CasingMotion.load(Files.writeString(folder.resolve("casing-motion.json"), json.toString()));
    }

    private static Vector3d vector(JsonObject object, String key) {
        JsonArray array = object.getAsJsonArray(key);
        return new Vector3d(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    private Vector3d spinBetween(double start, double end) {
        Quaterniond turn = motion.rotation(end).mul(motion.rotation(start).conjugate());
        double sin = Math.sqrt(turn.x * turn.x + turn.y * turn.y + turn.z * turn.z);
        double angle = 2 * Math.atan2(sin, Math.abs(turn.w));
        return new Vector3d(turn.x, turn.y, turn.z).mul(Math.signum(turn.w) * angle / sin / ((end - start) / 1000));
    }

    @Test
    void theArtItselfHasToBeConverted() {
        AnimationDataException ex = assertThrows(AnimationDataException.class, () -> CasingMotion.load(file));
        assertEquals("schema", ex.getKey());
    }

    @Test
    void samplesHaveTheRotationsOfTheArt() {
        assertEquals(9, art.getAsJsonArray("samples").size());
        assertEquals(160.0, motion.durationMillis());
        for (JsonElement element : art.getAsJsonArray("samples")) {
            JsonObject sample = element.getAsJsonObject();
            double millis = sample.get("sinceReleaseMs").getAsDouble();
            JsonArray q = sample.getAsJsonArray("quaternion");
            Quaterniond expected = new Quaterniond(q.get(0).getAsDouble(), q.get(1).getAsDouble(), q.get(2).getAsDouble(), q.get(3).getAsDouble());
            assertEquals(1.0, Math.abs(expected.dot(motion.rotation(millis))), 1e-4, millis + "ms");
            assertEquals(0.0, vector(sample, "translation").mul(UNIT).distance(motion.position(millis)), 1e-9, millis + "ms");
        }
    }

    @Test
    void theConvertedFileIsTheSame() throws Exception {
        CasingMotion converted = CasingMotion.load(Path.of(ArtMotionTest.class.getResource("g19-casing-motion.json").toURI()));
        assertEquals(motion.scale(), converted.scale(), 1e-9);
        assertEquals(0.64, converted.ownerScale(), 1e-9);
        assertEquals(motion.durationMillis(), converted.durationMillis());
        for (int millis = 0; millis <= 160; millis += 5) {
            assertEquals(0.0, motion.position(millis).distance(converted.position(millis)), 1e-5);
            assertEquals(0.0, motion.velocity(millis).distance(converted.velocity(millis)), 1e-3);
            assertEquals(1.0, Math.abs(motion.rotation(millis).dot(converted.rotation(millis))), 1e-9);
        }
    }

    /**
     * The art has the average velocities of the first and the last step.
     */
    @Test
    void velocitiesAreThoseOfTheArt() {
        for (String key : new String[]{"release", "continuation"}) {
            double start = key.equals("release") ? 0 : 140;
            JsonObject expected = art.getAsJsonObject(key);
            Vector3d velocity = motion.position(start + 20).sub(motion.position(start)).mul(1000 / 20.0 / UNIT);
            assertEquals(0.0, vector(expected, "linearVelocity").distance(velocity), 0.02, key);
            assertEquals(0.0, vector(expected, "angularVelocity").distance(spinBetween(start, start + 20)), 0.01, key);
        }
    }

    /**
     * The casing continues with the velocity at the last sample, which is the average plus half a step of acceleration.
     */
    @Test
    void continuesWithTheAccelerationOfTheArt() {
        Vector3d acceleration = vector(art.getAsJsonObject("authoredArc"), "constantAccelerationSource");
        Vector3d expected = vector(art.getAsJsonObject("continuation"), "linearVelocity").fma(0.01, acceleration);
        assertEquals(0.0, expected.distance(motion.velocity(160).div(UNIT)), 0.1);
    }
}

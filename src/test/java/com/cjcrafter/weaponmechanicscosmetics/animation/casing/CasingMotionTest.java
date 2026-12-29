/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.AnimationDataException;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class CasingMotionTest {

    // The keyframes of the G19 in blocks at a scale of 0.46875
    private static final double UNIT = 0.0146484375;
    static final double[][] SAMPLES = {
        {2.2, 1.2, 0.0, 0, 0, 0}, {5.2, 2.3094, 0.4688, 8.75, 23.75, 37.5}, {8.2, 2.8875, 1.125, 17.5, 47.5, 75},
        {11.2, 2.9344, 1.9688, 26.25, 71.25, 112.5}, {14.2, 2.45, 3.0, 35, 95, 150}, {17.2, 1.4344, 4.2188, 43.75, 118.75, 187.5},
        {20.2, -0.1125, 5.625, 52.5, 142.5, 225}, {23.2, -2.1906, 7.2188, 61.25, 166.25, 262.5}, {26.2, -4.8, 9.0, 70, 190, 300}
    };

    @TempDir
    Path folder;

    static CasingMotion createG19() {
        double[] times = new double[SAMPLES.length];
        double[][] values = new double[SAMPLES.length][];
        for (int i = 0; i < SAMPLES.length; i++) {
            times[i] = 40 + 20 * i;
            values[i] = SAMPLES[i].clone();
            for (int j = 0; j < 3; j++)
                values[i][j] *= UNIT;
        }
        return new CasingMotion(times, values, 0.46875, 0.64);
    }

    static void assertRotation(Quaterniond expected, Quaterniond actual, double error) {
        assertEquals(1.0, Math.abs(expected.dot(actual)), error);
    }

    @Test
    void everySampleIsExact() {
        CasingMotion motion = createG19();
        assertEquals(160.0, motion.durationMillis());
        for (int i = 0; i < SAMPLES.length; i++) {
            Vector3d position = motion.position(i * 20);
            assertEquals(0.0, position.distance(SAMPLES[i][0] * UNIT, SAMPLES[i][1] * UNIT, SAMPLES[i][2] * UNIT), 1e-12, "sample " + i);

            Quaterniond expected = new Quaterniond().rotateZ(Math.toRadians(SAMPLES[i][5])).rotateY(Math.toRadians(SAMPLES[i][4])).rotateX(Math.toRadians(SAMPLES[i][3]));
            assertRotation(expected, motion.rotation(i * 20), 1e-12);
        }
    }

    @Test
    void wrappedAnglesSpinTheSameWay() {
        CasingMotion turn = new CasingMotion(new double[]{0, 20, 40}, new double[][]{{0, 0, 0, 0, 0, 330}, {0, 0, 0, 0, 0, 10}, {0, 0, 0, 0, 0, 50}}, 1, 1);
        assertEquals(Math.toRadians(2000), turn.angularVelocity(20).z, 1e-6);
        assertRotation(new Quaterniond().rotateZ(Math.toRadians(350)), turn.rotation(10), 1e-12);

        // -170 to 170 is a small step backwards
        CasingMotion back = new CasingMotion(new double[]{0, 20}, new double[][]{{0, 0, 0, 0, -170, 0}, {0, 0, 0, 0, 170, 0}}, 1, 1);
        assertEquals(Math.toRadians(-1000), back.angularVelocity(10).y, 1e-6);
    }

    @Test
    void spinNeverReverses() {
        CasingMotion motion = createG19();
        double previous = 0.0;
        for (double millis = 1; millis <= 160; millis++) {
            double speed = motion.angularVelocity(millis).length();
            assertTrue(speed > 25 && speed < 50, millis + "ms: " + speed);
            if (previous > 0)
                assertEquals(previous, speed, 1.0);
            previous = speed;
        }
    }

    @Test
    void velocityIsTheOneOfTheCurve() {
        CasingMotion motion = createG19();
        for (double millis : new double[]{5, 47, 100, 155}) {
            Vector3d expected = motion.position(millis + 0.001).sub(motion.position(millis - 0.001)).mul(1000 / 0.002);
            assertEquals(0.0, expected.distance(motion.velocity(millis)), 1e-5);
        }
        assertEquals(3.0 * UNIT * 50, motion.velocity(160).x, 1e-9);
    }

    @Test
    void spinIsTheOneOfTheCurve() {
        CasingMotion motion = createG19();
        for (double millis : new double[]{5, 47, 100, 155}) {
            Quaterniond turn = motion.rotation(millis + 0.05).mul(motion.rotation(millis - 0.05).conjugate());
            Vector3d expected = new Vector3d(turn.x, turn.y, turn.z).mul(2 * Math.signum(turn.w) / 0.0001);
            assertEquals(0.0, expected.distance(motion.angularVelocity(millis)), 1e-3);
        }
        // Measured separately from the same art, in degrees/s
        assertEquals(0.0, motion.angularVelocity(160).mul(180 / Math.PI).distance(812.978, 966.880, 1950.971), 0.01);
    }

    @Test
    void loadsAFile() throws IOException {
        Path file = write("{\"schema\":\"gun-casing-v1\",\"fixture\":true,\"scale\":0.5,\"unknown\":1,\"samples\":["
            + "{\"ms\":40,\"position\":[0.1,0.2,0.3],\"rotation\":[0,0,0]},{\"ms\":60,\"position\":[0.2,0.2,0.3],\"rotation\":[0,90,0]}]}");
        CasingMotion motion = CasingMotion.load(file);
        assertEquals(20.0, motion.durationMillis());
        assertEquals(0.5, motion.scale());
        assertEquals(0.5, motion.ownerScale());
        assertEquals(0.0, motion.position(0).distance(0.1, 0.2, 0.3), 1e-12);
        assertEquals(5.0, motion.velocity(10).x, 1e-9);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "schema | {\"schema\":\"other\"}",
        "scale | {\"schema\":\"gun-casing-v1\",\"scale\":0,\"samples\":[]}",
        "samples | {\"schema\":\"gun-casing-v1\",\"scale\":1,\"samples\":[]}",
        "samples[0].ms | {\"schema\":\"gun-casing-v1\",\"scale\":1,\"samples\":[{},{}]}",
        "samples[1].ms | {\"schema\":\"gun-casing-v1\",\"scale\":1,\"samples\":[{\"ms\":4,\"position\":[0,0,0],\"rotation\":[0,0,0]},{\"ms\":4}]}",
        "samples[0].position | {\"schema\":\"gun-casing-v1\",\"scale\":1,\"samples\":[{\"ms\":4,\"position\":[26,0,0],\"rotation\":[0,0,0]},{\"ms\":5}]}",
        "samples[0].rotation | {\"schema\":\"gun-casing-v1\",\"scale\":1,\"samples\":[{\"ms\":4,\"position\":[0,0,0],\"rotation\":[0,0]},{\"ms\":5}]}",
        "$ | {broken"
    })
    void invalidFilesNameTheKey(String key, String json) throws IOException {
        Path file = write(json);
        AnimationDataException ex = assertThrows(AnimationDataException.class, () -> CasingMotion.load(file));
        assertEquals(key, ex.getKey(), ex.getMessage());
    }

    private Path write(String json) throws IOException {
        return Files.writeString(folder.resolve("casing-motion.json"), json);
    }
}

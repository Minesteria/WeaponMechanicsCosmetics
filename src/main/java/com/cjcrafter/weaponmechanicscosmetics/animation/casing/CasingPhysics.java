/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.casing;

/**
 * How casings move once they leave the authored arc. Distances are in blocks (= metres).
 *
 * @param radius         The size of the casing for collisions, in blocks.
 * @param gravity        In blocks/s^2.
 * @param drag           The part of the velocity that air takes away, in 1/s.
 * @param waterDrag      Added to the drag inside of fluids, in 1/s.
 * @param angularDamping The part of the spin that air takes away, in 1/s.
 * @param bounce         The part of the speed towards a surface that is kept, 0..1.
 * @param friction       The Coulomb coefficient for the speed along a surface.
 * @param spinRetention  The part of the spin that is kept by a contact, 0..1.
 * @param maxBounces     Contacts after these don't bounce anymore.
 * @param lifetimeMillis When the casing disappears, even if it still moves.
 * @param restMillis     How long the casing stays visible after it stopped.
 */
record CasingPhysics(double radius, double gravity, double drag, double waterDrag, double angularDamping, double bounce,
                     double friction, double spinRetention, int maxBounces, double lifetimeMillis, double restMillis) {

    static final CasingPhysics DEFAULT = new CasingPhysics(0.02, 16.0, 0.4, 6.0, 0.6, 0.35, 0.4, 0.6, 6, 5000.0, 2000.0);
}

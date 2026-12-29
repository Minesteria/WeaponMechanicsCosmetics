/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.CompatConfig;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ClipPlayback;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.PoseSample;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shows animated weapons to observers with something other than the held item,
 * like a model engine. The owner's own view never goes through a backend.
 *
 * <p>
 * Every method is called on the scheduler of the shooter. Exceptions are logged,
 * and make the plugin fall back to the held item.
 */
public interface ObserverBackend {

    /**
     * Called when an animated weapon is held, and before its first frame.
     *
     * @return The view for this weapon, or null to use the held item.
     */
    @Nullable View open(@NotNull Context context);

    /**
     * Called when the plugin reloads or is disabled. On Folia, views of shooters in other regions are closed
     * later, on the scheduler of each shooter.
     */
    default void shutdown() {
    }

    /**
     * @param mainHand   Whether the weapon is in the main hand (not the same as the right arm).
     * @param leftArm    Whether the weapon is held with the left arm.
     * @param heldItem   Hides the held item from the viewers that see the model instead.
     * @param compat     The options of the weapon for other plugins.
     */
    record Context(@NotNull LivingEntity shooter, @NotNull String weaponTitle, boolean mainHand, boolean leftArm,
                   @NotNull HeldItem heldItem, @NotNull CompatConfig compat) {
    }

    /**
     * @param parts    The choice for each slot: optic, muzzle, rail, magazine, grip. "stock" when empty.
     * @param deviceOn Whether the light/laser is on.
     * @param resting  Whether nothing moves until the next frame.
     * @param clips    The clips that are playing now.
     * @param armPose  How viewers see the arm which holds the weapon, or NONE.
     */
    record Frame(@NotNull PoseSample pose, @NotNull ChannelFrame channels, @NotNull List<String> parts, boolean deviceOn, boolean resting,
                 @NotNull List<ClipPlayback> clips, @NotNull ItemConsumable.Animation armPose) {
    }

    interface View {

        /**
         * Called right after opening, and in every tick where the frame is different. This can be more often than
         * for the held item, since the pose has smaller steps than the channels.
         */
        void show(@NotNull Frame frame);

        /**
         * Called exactly once. Every hidden item is restored afterwards.
         */
        void close();
    }

    /**
     * Thread safe. Hidden viewers see an invisible item (with the pose of
     * the arm) until they are restored.
     * This lasts until the view is closed, even when a viewer leaves the
     * tracking range and comes back.
     */
    interface HeldItem {

        void hide(@NotNull Player viewer);

        void restore(@NotNull Player viewer);
    }
}

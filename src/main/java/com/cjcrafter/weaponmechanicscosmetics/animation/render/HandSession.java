/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.EffectSink;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.Shot;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.Cue;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.HandTimeline;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.PoseSample;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ReloadKind;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import org.bukkit.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The animation of 1 weapon while it stays in 1 hand. A new session is made whenever another weapon is held,
 * even when it has the same title. Only used by the scheduler of the entity.
 */
final class HandSession {

    /**
     * The shortest time that a flash stays visible. Shots happen between ticks, so the next tick can be much sooner.
     */
    static final long MIN_FLASH_NANOS = 40_000_000L;

    private static final double MAX_SOUND_AGE = 2.0;
    private static final int MAX_PREVIOUS_IDENTITIES = 8;

    private record PendingShot(Shot shot, long tick) {
    }

    final String title;
    final WeaponAnimation animation;
    final int slot;
    final Set<UUID> hiddenTo = ConcurrentHashMap.newKeySet();
    private final HandTimeline timeline;
    private final boolean isCasingSeparate;

    private Object identity;
    private final Deque<Object> previousIdentities = new ArrayDeque<>();

    private WeaponParts parts;
    private boolean isSupportHandHidden;
    private boolean isDeviceSwitchedOn;
    private boolean isActionStale;
    private volatile boolean isClosed;

    private long lastDischarge = Long.MIN_VALUE;
    private long lastShotNanos;
    private boolean hasShot;
    private boolean isFlashHeld;
    private long lastReload = Long.MIN_VALUE;
    private boolean isReloadLooping;
    private boolean isCompletionPending;

    // Shots whose casing is still in the weapon
    private final Map<Long, PendingShot> pendingShots = new LinkedHashMap<>();
    private final Map<String, Long> foleyTicks = new HashMap<>();

    private PoseSample pose;
    private HandView view;

    /**
     * @param identity         What {@link WeaponIdentity} returned for the weapon.
     * @param isCasingSeparate Whether casings are separate from the model of the weapon.
     */
    HandSession(@NotNull Object identity, @NotNull String title, @NotNull WeaponAnimation animation, int slot,
                @NotNull WeaponParts parts, boolean isActionOpen, boolean isCasingSeparate, long tick) {
        this.identity = identity;
        this.title = title;
        this.animation = animation;
        this.slot = slot;
        this.isCasingSeparate = isCasingSeparate;
        this.timeline = new HandTimeline(animation.getProfile(), animation.getMotions(), animation.getRoutes());
        this.isDeviceSwitchedOn = animation.isDeviceOnByDefault();
        this.view = new HandView(title, animation, slot, ChannelFrame.IDLE, false, false, hiddenTo);
        setParts(parts, tick);
        timeline.setActionOpen(isActionOpen);
    }

    /**
     * Returns true if this is the weapon which is in the hand.
     */
    boolean owns(@Nullable Object identity) {
        return !isClosed && WeaponIdentity.isSame(this.identity, identity);
    }

    /**
     * Returns true if an event is about this weapon. Callbacks of a previous weapon in the same hand must be
     * ignored, but tasks of this weapon may still use an item object from before {@link #rebind}.
     */
    boolean accepts(@Nullable Object identity) {
        return owns(identity) || (!isClosed && previousIdentities.stream().anyMatch(previous -> WeaponIdentity.isSame(previous, identity)));
    }

    /**
     * Continues with another item object, which is still the same weapon.
     */
    void rebind(@NotNull Object identity) {
        previousIdentities.addLast(this.identity);
        if (previousIdentities.size() > MAX_PREVIOUS_IDENTITIES)
            previousIdentities.removeFirst();
        this.identity = identity;
    }

    void setParts(@NotNull WeaponParts parts, long tick) {
        this.parts = parts;
        timeline.setSight(parts.optic(), parts.anchor(animation.getMap()), tick);
    }

    @NotNull WeaponParts getParts() {
        return parts;
    }

    void setSupportHandHidden(boolean isHidden) {
        isSupportHandHidden = isHidden;
    }

    void toggleDevice() {
        isDeviceSwitchedOn = !isDeviceSwitchedOn;
    }

    boolean isDeviceOn() {
        return isDeviceSwitchedOn && parts.hasDevice();
    }

    void setAiming(boolean isAiming, long tick) {
        timeline.setAiming(isAiming, tick);
    }

    /**
     * Returns how far the weapon is aimed, 0..1.
     */
    double getAim(long tick) {
        return timeline.sample(tick).aim();
    }

    /**
     * Changes whether the action is held open. If the weapon is moving, then this has to be called again with
     * the state at the end of the motion, see {@link #needsActionState}.
     */
    void setActionOpen(boolean isOpen, long tick) {
        isActionStale = !timeline.isIdle(tick);
        if (!isActionStale)
            timeline.setActionOpen(isOpen);
    }

    boolean needsActionState(long tick) {
        return isActionStale && timeline.isIdle(tick);
    }

    /**
     * @return false if this shot was already handled.
     */
    boolean fire(@NotNull Shot shot, long tick) {
        long id = shot.snapshot().dischargeId();
        if (isClosed || id <= lastDischarge)
            return false;

        lastDischarge = id;
        lastShotNanos = shot.nanoTime();
        hasShot = true;
        pendingShots.put(id, new PendingShot(shot, tick));
        timeline.fire(shot.snapshot(), tick);
        return true;
    }

    /**
     * Whether the flash is only still visible since the next tick came too soon after the shot.
     */
    boolean isFlashHeld() {
        return isFlashHeld;
    }

    /**
     * @param isLooping Whether the reload adds only a part of the ammo, and may start again.
     */
    void actionPhase(@NotNull ActionPhase phase, @NotNull ReloadKind kind, int ticks, long sequenceId, boolean isFromShot, boolean isLooping, long tick) {
        isCompletionPending = false;
        if (!isFromShot) {
            lastReload = sequenceId;
            isReloadLooping = isLooping;
        }
        timeline.actionPhase(phase, kind, ticks, sequenceId, isFromShot, tick);
    }

    void cancelReload(boolean isActionOpen, long tick) {
        // WeaponMechanics has no state for a weapon without a magazine
        isCompletionPending = false;
        timeline.cancelReload(isActionOpen, true, tick);
    }

    /**
     * The next loop starts right after the previous one was completed. The weapon must not be closed in between,
     * so wait for the next tick, see {@link #needsCompletion}.
     */
    void onReloadComplete(boolean isActionOpen, long tick) {
        if (isReloadLooping)
            isCompletionPending = true;
        else
            completeReload(isActionOpen, tick);
    }

    boolean needsCompletion() {
        return isCompletionPending;
    }

    void completeReload(boolean isActionOpen, long tick) {
        isCompletionPending = false;
        timeline.completeReload(isActionOpen, tick);
    }

    /**
     * Passes on the effects that are due.
     */
    void playEffects(@NotNull EffectSink sink, @NotNull LivingEntity shooter, long tick, long nanoTime) {
        List<Cue> cues = timeline.drainCues(tick);
        for (Cue cue : cues) {
            switch (cue.name()) {
                case Cue.SHOT -> {
                    // Always played, since this is at most 1 report per shot
                    PendingShot pending = pendingShots.get(cue.sourceId());
                    if (pending != null)
                        sink.shot(pending.shot());
                }
                case Cue.CASE_EJECT -> {
                    PendingShot pending = pendingShots.remove(cue.sourceId());
                    if (pending != null)
                        sink.casing(pending.shot(), Math.max(0.0, pending.shot().ageMillis(nanoTime) - (cue.time() - pending.tick()) * 50.0));
                }
                default -> playFoley(sink, shooter, cue, tick);
            }
        }

        // Mechanics of the shot may have closed this session
        if (!isClosed && timeline.isIdle(tick))
            pendingShots.clear();
    }

    private void playFoley(EffectSink sink, LivingEntity shooter, Cue cue, long tick) {
        FoleySound sound = isClosed ? null : animation.getFoley(cue.name());
        if (sound == null || cue.age(tick) >= MAX_SOUND_AGE)
            return;

        // The report already contains the mechanical sounds of a shot
        if (cue.sourceId() != lastReload)
            return;

        Long last = foleyTicks.get(cue.name());
        if (last != null && tick - last < sound.cooldownTicks())
            return;
        foleyTicks.put(cue.name(), tick);
        sink.foley(shooter, sound);
    }

    /**
     * Calculates the current frame. Only the flash can last longer than its tick, since everything else has to
     * keep moving.
     *
     * @return true if it looks different than before.
     */
    boolean updateView(long tick, long nanoTime) {
        pose = timeline.sample(tick);
        ChannelFrame frame = animation.getMap().quantize(pose);
        if (isCasingSeparate)
            frame = frame.withoutCasing();
        isFlashHeld = hasShot && frame.flash() == 0 && view.frame().flash() != 0 && nanoTime - lastShotNanos < MIN_FLASH_NANOS;
        if (isFlashHeld)
            frame = new ChannelFrame(frame.body(), frame.slide(), frame.mag(), frame.trigger(), view.frame().flash(), frame.kick(), frame.casing());
        boolean isOn = isDeviceOn();
        if (view.frame().equals(frame) && view.deviceOn() == isOn && view.hideSupportHand() == isSupportHandHidden)
            return false;
        view = new HandView(title, animation, slot, frame, isOn, isSupportHandHidden, hiddenTo);
        return true;
    }

    @NotNull HandView getView() {
        return view;
    }

    /**
     * Call {@link #updateView} first.
     */
    @NotNull ObserverBackend.Frame createFrame(@NotNull ItemConsumable.Animation armPose, long tick) {
        return new ObserverBackend.Frame(pose, view.frame(), parts.list(), view.deviceOn(), timeline.isIdle(tick), timeline.playbacks(tick), armPose);
    }

    boolean isIdle(long tick) {
        return !isActionStale && !isCompletionPending && timeline.isIdle(tick);
    }

    boolean isClosed() {
        return isClosed;
    }

    /**
     * @return The shots whose casings still have to be ejected. They belong to the shot, not to the hand.
     */
    @NotNull List<Shot> close() {
        List<Shot> unreleased = !animation.getProfile().roles().contains(Role.CASING) ? List.of()
            : pendingShots.values().stream().map(PendingShot::shot).toList();
        isClosed = true;
        pendingShots.clear();
        timeline.reset();
        return unreleased;
    }
}

/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.timeline;

import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ClipRoutes;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.Curve;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.Clip;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.ClipCue;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet.Range;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Combines aiming, shots and reloads of the weapon in 1 hand into 1 pose and a list of cues.
 *
 * <p>
 * Every pose is calculated from the tick, and never from the previous pose, so ticks may be skipped.
 * Ticks must not decrease between calls. When something new starts, it starts from the pose at that
 * tick.
 *
 * <p>
 * A cue is played once for each shot, and once for each phase of a reload that contains it, at the first
 * tick at or after its time. The cues of a shot always play, whatever happens after the shot. The later
 * cues of a reload are dropped when it is cancelled or interrupted.
 *
 * <p>
 * This is not thread safe. Use it only from the scheduler of the shooter.
 */
public final class HandTimeline {

    /**
     * How long parts take to reach their real state after a reload has ended.
     */
    private static final int SETTLE_TICKS = 3;
    /**
     * When the optic is changed while aiming, the weapon is lowered this far to change to the new sight.
     */
    private static final double SIGHT_CHANGE_AIM = 0.5;
    private static final int SIGHT_CHANGE_TICKS = 2;
    private static final double CUE_TOLERANCE = 1.0E-3;
    private static final Set<String> OPEN_CUES = Set.of("slide_open", "slide_back", "bolt_open", "bolt_back", "action_open");

    private final FireProfile profile;
    private final MotionSet motions;
    private final ClipRoutes routes;
    private final List<PendingCue> pendingCues = new ArrayList<>();

    // What is on the weapon
    private String optic;
    private String anchor;

    // What is used to aim, until the weapon is back at the hip
    private String sightOptic;
    private String sightAnchor;
    private boolean aiming;
    private boolean changingSight;
    private Ramp aim;
    private Curve aimCurve;
    private long aimGeneration;

    private ShotTrack shot;
    private boolean shotMovesSlide;
    private long shotId;

    private ReloadTrack reload;
    private boolean closingAfterCompletion;
    private String releaseClip;
    private Ramp release;
    private Ramp releaseTime;
    private long releaseSequence;

    // Where the action and the magazine are while no shot or reload moves them
    private Ramp slideRest;
    private Ramp magRest;

    // Sequence ids only increase. Phases of retired sequences are ignored
    private long sequence = Long.MIN_VALUE;
    private long sequenceTick;
    private boolean sequenceFromShot;
    private long retiredSequence = Long.MIN_VALUE;

    public HandTimeline(@NotNull FireProfile profile, @NotNull MotionSet motions) {
        this(profile, motions, ClipRoutes.DEFAULT);
    }

    public HandTimeline(@NotNull FireProfile profile, @NotNull MotionSet motions, @NotNull ClipRoutes routes) {
        this.profile = profile;
        this.motions = motions;
        this.routes = routes;
        reset();
    }

    /**
     * Sets the ADS anchor without any motion, and without changing the optic.
     *
     * @see #setSight(String, String, long)
     */
    public void setAnchor(@Nullable String anchor) {
        this.anchor = anchor;
        this.sightAnchor = anchor;
    }

    /**
     * Sets the optic on the weapon. When this changes while aiming, the weapon is lowered halfway, and then
     * aims with the new sight. When this changes while the weapon is going back to the hip, it finishes that
     * with the old sight.
     *
     * @param optic  The optic key for the {@link ClipRoutes}, like "stock".
     * @param anchor The ADS anchor of the optic.
     */
    public void setSight(@Nullable String optic, @Nullable String anchor, long tick) {
        advance(tick);
        this.optic = optic;
        this.anchor = anchor;
        if (aimAt(tick) == 0.0)
            captureSight();
        else if (aiming && !changingSight && !isSightCaptured())
            changeSight(tick);
    }

    private boolean isSightCaptured() {
        return Objects.equals(optic, sightOptic) && Objects.equals(anchor, sightAnchor);
    }

    private void captureSight() {
        sightOptic = optic;
        sightAnchor = anchor;
    }

    private void changeSight(long tick) {
        double current = aimAt(tick);
        changingSight = current > SIGHT_CHANGE_AIM;
        if (changingSight) {
            aim = new Ramp(current, SIGHT_CHANGE_AIM, tick, SIGHT_CHANGE_TICKS);
            aimCurve = null;
        } else {
            captureSight();
            startAim(tick);
        }
    }

    /**
     * Starts or stops aiming. When changed halfway, this turns around at the current pose, and takes
     * only the time needed for the remaining distance.
     */
    public void setAiming(boolean aiming, long tick) {
        advance(tick);
        if (this.aiming == aiming)
            return;

        this.aiming = aiming;
        changingSight = false;
        if (aiming && aimAt(tick) == 0.0)
            captureSight();
        if (aiming && !isSightCaptured())
            changeSight(tick);
        else
            startAim(tick);
    }

    private void startAim(long tick) {
        double target = aiming ? 1.0 : 0.0;
        Clip clip = aimClip();
        int ticks = aiming ? profile.aimInTicks() : profile.aimOutTicks();
        if (ticks == 0 && clip != null)
            ticks = clip.ticks();
        else if (ticks == 0)
            ticks = aiming ? FireProfile.DEFAULT_AIM_IN_TICKS : FireProfile.DEFAULT_AIM_OUT_TICKS;

        double current = aimAt(tick);
        aim = new Ramp(current, target, tick, (int) Math.ceil(ticks * Math.abs(target - current)));
        aimCurve = clip == null ? null : clip.channel("aim");
        aimGeneration++;
    }

    private @Nullable Clip aimClip() {
        return aiming ? firstClip(routes.enter(sightOptic), MotionSet.ADS_IN) : firstClip(routes.exit(sightOptic), MotionSet.ADS_OUT);
    }

    /**
     * Plays an accepted shot. This also ends a reload, since a weapon that shoots isn't reloading.
     */
    public void fire(@NotNull ShotSnapshot snapshot, long tick) {
        advance(tick);
        if (anchor == null)
            setAnchor(snapshot.anchor());

        double kick = kickAt(tick);
        double slide = slideAt(tick);
        double trigger = triggerAt(tick);
        if (reload != null)
            endReload(false, true, false, tick);

        // Only a firearm action which was started during this tick can belong to a shot this new
        boolean keepAction = sequenceFromShot && sequenceTick == tick && sequence > retiredSequence;
        if (!keepAction)
            retiredSequence = sequence;

        boolean holdOpen = snapshot.empty() && profile.openOnEmpty() && profile.hasAction();
        Clip clip = fireClip(snapshot, holdOpen);
        int ticks = profile.fireTicks() > 0 ? profile.fireTicks() : clip == null ? 1 : clip.ticks();

        int flash = profile.muzzle(snapshot.muzzle()).flash() ? snapshot.flashVariant() : 0;
        if (flash == 0 && shot != null)
            flash = shot.flash(tick);

        shot = new ShotTrack(clip, tick, ticks, holdOpen, flash, kick, slide, trigger);
        shotId = snapshot.dischargeId();
        shotMovesSlide = !keepAction;
        if (shotMovesSlide)
            slideRest = Ramp.constant(holdOpen ? 1.0 : 0.0);

        addShotCues(clip, ticks, snapshot.dischargeId(), tick);
    }

    /**
     * Plays a phase of a reload, or of the firearm action after a shot, which was just scheduled. The part of
     * the clip for this phase is stretched to the scheduled duration, which is at least 1 tick.
     *
     * <p>
     * Phases can come in any order, and can be repeated or skipped. A reload may continue with the same
     * sequence id after {@link #completeReload(boolean, long)}, but not after it was cancelled or
     * interrupted by a shot.
     *
     * @param ticks The scheduled duration of this phase.
     */
    public void actionPhase(@NotNull ActionPhase phase, @NotNull ReloadKind kind, int ticks, long sequenceId,
                            boolean fromShot, long tick) {
        advance(tick);
        if (sequenceId <= retiredSequence || sequenceId < sequence)
            return;
        ticks = Math.max(1, ticks);

        if (sequenceId != sequence) {
            if (reload != null)
                endReload(slideAt(tick) > 0.5, magAt(tick) <= 0.5, false, tick);
            retiredSequence = sequence;
            sequence = sequenceId;
            sequenceTick = tick;
        }
        sequenceFromShot = fromShot;

        if (fromShot)
            startShotAction(phase, ticks, tick);
        else
            startReload(phase, kind, ticks, tick);
    }

    private void startShotAction(ActionPhase phase, int ticks, long tick) {
        boolean heldOpen = shot != null && shot.holdOpen() && slideRest.to() == 1.0;
        if (phase == ActionPhase.BODY || (phase == ActionPhase.CLOSE && heldOpen))
            return;

        slideRest = new Ramp(slideAt(tick), phase == ActionPhase.OPEN ? 1.0 : 0.0, tick, ticks);
        shotMovesSlide = false;
    }

    private void startReload(ActionPhase phase, ReloadKind kind, int ticks, long tick) {
        double fromReload = reloadAt(tick);
        double fromSlide = slideAt(tick);
        double fromMag = magAt(tick);

        // Within a reload, a part which was closed by the clip must not be held again
        boolean actionHeld = reload == null ? slideRest.to() == 1.0 : reload.actionHeld && fromSlide >= 1.0;
        boolean magHeld = reload == null ? magRest.to() == 1.0 : reload.magHeld && fromMag >= 1.0;

        Clip clip = reloadClip(kind);
        if (clip == null || !clip.name().equals(shownReloadClip(tick)))
            fromReload = 0.0;

        // The previous phase is over, even if this came slightly early
        rescheduleReloadCues(!closingAfterCompletion, tick);
        closingAfterCompletion = false;
        reload = new ReloadTrack(clip, phase, tick, ticks, actionHeld, magHeld, fromReload, fromSlide, fromMag);
        shotMovesSlide = false;
        release = null;
        releaseTime = null;

        if (clip != null)
            addReloadCues(clip, phase, ticks, actionHeld, tick);
    }

    /**
     * Stops the reload, and moves all parts to their real state. Does not affect a newer shot.
     *
     * @param actionOpen Whether the slide or bolt is open now.
     * @param magSeated  Whether there is a magazine in the weapon now. If not, it is not shown until the
     *                   next reload.
     */
    public void cancelReload(boolean actionOpen, boolean magSeated, long tick) {
        advance(tick);
        if (!sequenceFromShot)
            retiredSequence = sequence;
        reconcile(actionOpen, magSeated, false, tick);
    }

    /**
     * Ends the reload, or 1 repetition of it. When the action is not open anymore, but there was no CLOSE
     * phase, this still plays that part of the clip.
     *
     * @param actionOpen Whether the slide or bolt is still open now.
     */
    public void completeReload(boolean actionOpen, long tick) {
        advance(tick);
        if (closingAfterCompletion && !actionOpen)
            return;
        if (!actionOpen && reload != null && reload.phase != ActionPhase.CLOSE && reload.clip != null && slideAt(tick) > 0.5) {
            Range range = reload.clip.phases().get(ActionPhase.CLOSE);
            if (range.to() > range.from()) {
                closeAfterCompletion(range, tick);
                return;
            }
        }
        reconcile(actionOpen, true, true, tick);
    }

    private void closeAfterCompletion(Range range, long tick) {
        rescheduleReloadCues(true, tick);
        Clip clip = reload.clip;
        int ticks = Math.max(1, (int) Math.round((range.to() - range.from()) * clip.ticks()));
        boolean actionHeld = reload.actionHeld && slideAt(tick) >= 1.0;
        reload = new ReloadTrack(clip, ActionPhase.CLOSE, tick, ticks, actionHeld, false, reload.reload(tick), slideAt(tick), magAt(tick));
        closingAfterCompletion = true;
        addReloadCues(clip, ActionPhase.CLOSE, ticks, actionHeld, tick);
    }

    private void reconcile(boolean actionOpen, boolean magSeated, boolean completed, long tick) {
        if (reload != null) {
            endReload(actionOpen, magSeated, completed, tick);
            return;
        }

        // The reload was already over, so a newer shot may be using the action
        settleMag(magSeated, tick);
        if (!sequenceFromShot && !isShotMovingSlide(tick))
            settleSlide(actionOpen, tick);
    }

    private void endReload(boolean actionOpen, boolean magSeated, boolean completed, long tick) {
        rescheduleReloadCues(completed, tick);
        settleSlide(actionOpen, tick);
        settleMag(magSeated, tick);

        // Both ends of the clip are the idle pose
        if (reload.clip != null) {
            double from = reload.reload(tick);
            double to = completed || from > 0.5 ? 1.0 : 0.0;
            double time = reload.clipTime(tick);
            releaseClip = reload.clip.name();
            release = new Ramp(from, to, tick, SETTLE_TICKS);
            releaseTime = new Ramp(time, completed || time > 0.5 ? 1.0 : 0.0, tick, SETTLE_TICKS);
            releaseSequence = sequence;
        }
        reload = null;
        closingAfterCompletion = false;
    }

    private void settleSlide(boolean open, long tick) {
        double target = open ? 1.0 : 0.0;
        if (reload != null || slideRest.to() != target)
            slideRest = new Ramp(slideAt(tick), target, tick, SETTLE_TICKS);
    }

    private void settleMag(boolean seated, long tick) {
        double target = seated ? 0.0 : 1.0;
        if (reload != null || magRest.to() != target)
            magRest = new Ramp(magAt(tick), target, tick, SETTLE_TICKS);
    }

    /**
     * Sets the real state of the slide or bolt without any motion, like when equipping the weapon. This
     * doesn't interrupt a shot or a reload, but they will end in this state.
     */
    public void setActionOpen(boolean open) {
        if (reload != null)
            reload.openAfterClose = open;
        double target = open ? 1.0 : 0.0;
        if (slideRest.to() != target)
            slideRest = Ramp.constant(target);
    }

    /**
     * Returns the pose at the given tick.
     */
    public @NotNull PoseSample sample(long tick) {
        advance(tick);
        String clip = shownReloadClip(tick);
        double aim = aimAt(tick);
        double casing = shot == null || !profile.roles().contains(Role.CASING) ? 0.0 : shot.casing(tick);
        return new PoseSample(aim == 0.0 ? anchor : sightAnchor, aim, kickAt(tick), slideAt(tick), triggerAt(tick), magAt(tick),
            clip, clip == null ? 0.0 : reloadAt(tick), shot == null ? 0 : shot.flash(tick), casing);
    }

    /**
     * Returns the authored clips that are playing at the given tick. There is at most 1 for aiming, 1 for the
     * newest shot and 1 for the reload, in this order. Blending between clips is only a part of
     * {@link #sample(long)}.
     */
    public @NotNull List<ClipPlayback> playbacks(long tick) {
        advance(tick);
        List<ClipPlayback> playbacks = new ArrayList<>(3);

        double aimed = aimAt(tick);
        Clip aimClip = aiming || aimed > 0.0 ? aimClip() : null;
        if (aimClip != null)
            playbacks.add(new ClipPlayback(aimClip.name(), inverseEase(aimClip.channel("aim"), aiming ? aimed : 1.0 - aimed), aimGeneration));

        if (shot != null && shot.clip() != null && (shot.isActive(tick) || (shot.holdOpen() && slideAt(tick) >= 1.0)))
            playbacks.add(new ClipPlayback(shot.clip().name(), shot.progress(tick), shotId));

        if (reload != null && reload.clip != null)
            playbacks.add(new ClipPlayback(reload.clip.name(), reload.clipTime(tick), sequence));
        else if (reload == null && releaseTime != null && !releaseTime.isDone(tick))
            playbacks.add(new ClipPlayback(releaseClip, releaseTime.at(tick), releaseSequence));
        return playbacks;
    }

    /**
     * Returns every cue until the given tick which was not returned yet, in order.
     */
    public @NotNull List<Cue> drainCues(long tick) {
        advance(tick);
        if (pendingCues.isEmpty())
            return List.of();

        List<Cue> cues = new ArrayList<>();
        pendingCues.removeIf(pending -> {
            if (pending.cue().tick() > tick)
                return false;
            cues.add(pending.cue());
            return true;
        });
        cues.sort(Comparator.comparingLong(Cue::tick));
        return cues;
    }

    /**
     * Returns true when the pose at the given tick won't change anymore, and there are no cues left. This
     * can also be true when fully aimed, or when the action is held open.
     */
    public boolean isIdle(long tick) {
        advance(tick);
        return pendingCues.isEmpty() && reload == null && (shot == null || !shot.isActive(tick))
            && (release == null || release.isDone(tick)) && (releaseTime == null || releaseTime.isDone(tick)) && aim.isDone(tick) && slideRest.isDone(tick) && magRest.isDone(tick);
    }

    /**
     * Returns to the static hip pose, and forgets all cues, including the casings of the last shots. The
     * optic is kept.
     */
    public void reset() {
        aiming = false;
        changingSight = false;
        captureSight();
        aim = Ramp.constant(0.0);
        aimCurve = null;
        shot = null;
        shotMovesSlide = false;
        reload = null;
        closingAfterCompletion = false;
        release = null;
        releaseTime = null;
        releaseClip = null;
        slideRest = Ramp.constant(0.0);
        magRest = Ramp.constant(0.0);
        pendingCues.clear();
        retiredSequence = sequence;
        sequenceFromShot = false;
    }

    /**
     * Continues with what comes after a motion that ended before or at this tick.
     */
    private void advance(long tick) {
        if (changingSight && aim.isDone(tick)) {
            changingSight = false;
            captureSight();
            startAim(aim.start() + aim.ticks());
        }

        // Closing the action ends a reload, even when nothing else reports it
        if (reload != null && reload.phase == ActionPhase.CLOSE && tick >= reload.end())
            endReload(reload.openAfterClose, true, true, reload.end());
    }

    private double aimAt(long tick) {
        return aim.interpolate(ease(aimCurve, aim.progress(tick)));
    }

    /**
     * Returns how much of an aim clip is done, from 0 to 1.
     */
    private static double ease(@Nullable Curve curve, double progress) {
        if (progress >= 1.0)
            return 1.0;
        double start = curve == null ? 0.0 : curve.at(0.0);
        double end = curve == null ? 0.0 : curve.at(1.0);
        if (start == end)
            return progress * progress * (3.0 - 2.0 * progress);
        return Math.clamp((curve.at(progress) - start) / (end - start), 0.0, 1.0);
    }

    private static double inverseEase(@Nullable Curve curve, double eased) {
        if (eased <= 0.0 || eased >= 1.0)
            return Math.clamp(eased, 0.0, 1.0);
        double low = 0.0;
        double high = 1.0;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2.0;
            if (ease(curve, middle) < eased)
                low = middle;
            else
                high = middle;
        }
        return high;
    }

    private double kickAt(long tick) {
        return shot == null ? 0.0 : shot.kick(tick, profile.kickPerShot(), profile.maxKick());
    }

    private double triggerAt(long tick) {
        return shot == null || !profile.roles().contains(Role.TRIGGER) ? 0.0 : shot.trigger(tick);
    }

    private boolean isShotMovingSlide(long tick) {
        return shotMovesSlide && shot.isActive(tick);
    }

    private double slideAt(long tick) {
        if (!profile.hasAction())
            return 0.0;
        if (reload != null)
            return reload.slide(tick);
        return isShotMovingSlide(tick) ? shot.slide(tick) : slideRest.at(tick);
    }

    private double magAt(long tick) {
        if (!profile.roles().contains(Role.MAGAZINE))
            return 0.0;
        return reload != null ? reload.mag(tick) : magRest.at(tick);
    }

    private @Nullable String shownReloadClip(long tick) {
        if (reload != null)
            return reload.clip == null ? null : reload.clip.name();
        return release == null || release.isDone(tick) ? null : releaseClip;
    }

    private double reloadAt(long tick) {
        if (reload != null)
            return reload.reload(tick);
        return release == null ? 0.0 : release.at(tick);
    }

    private @Nullable Clip fireClip(ShotSnapshot snapshot, boolean holdOpen) {
        Clip clip = holdOpen ? fireClipOf(snapshot, true) : null;
        return clip != null ? clip : fireClipOf(snapshot, false);
    }

    private @Nullable Clip fireClipOf(ShotSnapshot snapshot, boolean last) {
        String aimed = routes.aimedShot(snapshot.optic() != null ? snapshot.optic() : sightOptic, last);
        String anyAimed = ClipRoutes.DEFAULT.aimedShot(null, last);
        String hip = routes.hipShot(last);
        return snapshot.ads() ? firstClip(aimed, anyAimed, hip) : firstClip(hip, aimed, anyAimed);
    }

    private @Nullable Clip reloadClip(ReloadKind kind) {
        return firstClip(routes.reload(kind == ReloadKind.EMPTY), routes.reload(kind != ReloadKind.EMPTY));
    }

    private @Nullable Clip firstClip(String... names) {
        for (String name : names) {
            Clip clip = motions.clip(name);
            if (clip != null)
                return clip;
        }
        return null;
    }

    private void addShotCues(@Nullable Clip clip, int ticks, long dischargeId, long tick) {
        addCue(Cue.SHOT, tick, dischargeId, false);

        boolean ejected = !profile.roles().contains(Role.CASING);
        if (clip != null) {
            for (ClipCue cue : clip.cues()) {
                boolean casing = cue.name().equals(Cue.CASE_EJECT);
                if (cue.name().equals(Cue.SHOT) || (casing && ejected) || !hasPartFor(cue.name()))
                    continue;
                ejected |= casing;
                addCue(cue.name(), tick + cue.time() * ticks, dischargeId, false);
            }
        }
        if (!ejected)
            addCue(Cue.CASE_EJECT, tick, dischargeId, false);
    }

    private void addReloadCues(Clip clip, ActionPhase phase, int ticks, boolean actionHeld, long tick) {
        Range range = clip.phases().get(phase);
        for (ClipCue cue : clip.cues()) {
            if (clip.phaseOf(cue.time()) != phase || !hasPartFor(cue.name()))
                continue;
            if (actionHeld && OPEN_CUES.contains(cue.name()))
                continue;
            double progress = (cue.time() - range.from()) / (range.to() - range.from());
            addCue(cue.name(), tick + progress * ticks, sequence, true);
        }
    }

    private void addCue(String name, double time, long sourceId, boolean isReload) {
        // The times in the files are rounded, and that must not delay a cue by 1 tick
        double nearest = Math.rint(time);
        if (Math.abs(time - nearest) < CUE_TOLERANCE)
            time = nearest;
        pendingCues.add(new PendingCue(new Cue(name, (long) Math.ceil(time), sourceId, time), isReload));
    }

    /**
     * Handles the reload cues which are later than the given tick. They are either played now, or never.
     */
    private void rescheduleReloadCues(boolean play, long tick) {
        if (!play) {
            pendingCues.removeIf(pending -> pending.reload() && pending.cue().tick() > tick);
            return;
        }
        pendingCues.replaceAll(pending -> {
            Cue cue = pending.cue();
            if (!pending.reload() || cue.tick() <= tick)
                return pending;
            return new PendingCue(new Cue(cue.name(), tick, cue.sourceId()), true);
        });
    }

    private boolean hasPartFor(String cue) {
        if (cue.startsWith("case_"))
            return profile.roles().contains(Role.CASING);
        if (cue.startsWith("mag_") || cue.startsWith("magazine_"))
            return profile.roles().contains(Role.MAGAZINE);
        if (cue.startsWith("trigger_"))
            return profile.roles().contains(Role.TRIGGER);
        if (cue.startsWith("slide_") || cue.startsWith("bolt_") || cue.startsWith("action_"))
            return profile.hasAction();
        return true;
    }

    private record PendingCue(Cue cue, boolean reload) {
    }
}

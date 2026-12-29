/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.PoseSample;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Describes which poses the resource pack of a weapon has, loaded from a runtime-map.json file.
 * Immutable, so any thread can read it.
 */
public final class RuntimeMap {

    public static final String SCHEMA = "gun-runtime-v1";

    public static final String STOCK = "stock";

    public static final String BODY = "body";
    public static final String SLIDE = "slide";
    public static final String MAG = "mag";
    public static final String TRIGGER = "trigger";
    public static final String FLASH = "flash";
    public static final String KICK = "kick";
    public static final String CASING = "casing";
    public static final String RAIL_ON = "rail_on";
    public static final String RAIL_ACTIVE = "rail_active"; // same as RAIL_ON
    public static final String HIDE_SUPPORT_HAND = "hide_support_hand";

    private static final List<String> FLOAT_CHANNELS = List.of(BODY, SLIDE, MAG, TRIGGER, FLASH, KICK, CASING);
    private static final List<String> FLAG_CHANNELS = List.of(RAIL_ON, RAIL_ACTIVE, HIDE_SUPPORT_HAND);
    private static final int MAX_FLASH = 3;
    private static final int MAX_STEPS = 4096;
    private static final int MAX_INDEX = 255;

    private final boolean fixture;
    private final String itemModel;
    private final Map<String, Channel> channels;
    private final Steps steps;
    private final List<String> anchors;
    private final List<String> reloadClips;
    private final Map<String, String> reloadAliases;
    private final List<Double> kickValues;
    private final List<BodyPose> body;
    private final Map<String, Slot> slots;
    private final Map<String, String> opticAnchors;
    private final Map<String, String> tips;
    private final Map<String, Point> points;
    private final Vec rightAimedPivot;
    private final Vec leftAimedPivot;

    private final Map<PoseKey, Integer> palette = new HashMap<>();

    private RuntimeMap(JsonData root) throws AnimationDataException {
        fixture = !root.get("fixture").isMissing() && root.get("fixture").bool();
        itemModel = root.get("itemModel").string();
        channels = readChannels(root.get("channels"));
        steps = readSteps(root.get("steps"));
        anchors = root.get("anchors").names();
        reloadClips = root.get("reloadClips").names();
        reloadAliases = root.get("reloadAliases").isMissing() ? Map.of()
            : readReferences(root.get("reloadAliases"), reloadClips, "reloadClips");
        kickValues = readKickValues(root.get("kickValues"), steps.kick);
        body = readBody(root.get("body"));
        slots = readSlots(root.get("slots"));
        opticAnchors = readReferences(root.get("opticAnchors"), anchors, "anchors");
        points = readPoints(root.get("points"));
        tips = readReferences(root.get("tips"), points.keySet(), "points");

        JsonData aimedPose = root.get("observerAimedPose");
        if (aimedPose.isMissing()) {
            rightAimedPivot = null;
            leftAimedPivot = null;
            return;
        }
        if (!aimedPose.get("pose").string().equals("BOW"))
            throw aimedPose.get("pose").error("only \"BOW\" is supported");
        if (aimedPose.get("headPitch").number() != 0.0)
            throw aimedPose.get("headPitch").error("must be 0, since observerAimed must be measured while looking straight ahead");
        JsonData pivot = aimedPose.get("pivot");
        rightAimedPivot = readVec(pivot.get("right"));
        leftAimedPivot = pivot.get("left").isMissing() ? rightAimedPivot.mirrored() : readVec(pivot.get("left"));
    }

    public static @NotNull RuntimeMap load(@NotNull Path file) throws IOException {
        return new RuntimeMap(JsonData.read(file, SCHEMA));
    }

    /**
     * Returns the closest frame that the resource pack has.
     *
     * <p>
     * A reload is only shown when aim is 0. When the pack doesn't have the exact mix of poses, kick is
     * dropped first. Unknown anchors and reload clips use the hip pose.
     */
    public @NotNull ChannelFrame quantize(@NotNull PoseSample sample) {
        int kick = nearestKick(sample.kick());
        return new ChannelFrame(quantizeBody(sample, kick), step(sample.slide(), steps.slide), step(sample.mag(), steps.mag),
            step(sample.trigger(), steps.trigger), channels.containsKey(FLASH) ? Math.clamp(sample.flash(), 0, MAX_FLASH) : 0,
            channels.containsKey(KICK) ? kick : 0, step(sample.casing(), steps.casing));
    }

    private int nearestKick(double kick) {
        int nearest = 0;
        for (int i = 1; i < kickValues.size(); i++) {
            if (Math.abs(kickValues.get(i) - kick) <= Math.abs(kickValues.get(nearest) - kick))
                nearest = i;
        }
        return nearest;
    }

    private int quantizeBody(PoseSample sample, int kick) {
        int aim = step(sample.aim(), steps.aim);

        if (aim == 0 && sample.reloadClip() != null) {
            String clip = reloadAliases.getOrDefault(sample.reloadClip(), sample.reloadClip());
            Integer index = palette.get(new PoseKey(null, 0, 0, clip, step(sample.reload(), steps.reload)));
            if (index != null)
                return index;
        }

        String anchor = sample.anchor();
        if (aim == 0 || !anchors.contains(anchor == null ? "" : anchor)) {
            anchor = null;
            aim = 0;
        }
        Integer index = palette.get(new PoseKey(anchor, aim, kick, null, 0));
        return index != null ? index : palette.get(new PoseKey(anchor, aim, 0, null, 0));
    }

    private static int step(double value, int steps) {
        return (int) Math.round(Math.clamp(value, 0.0, 1.0) * steps);
    }

    /**
     * Whether this is placeholder data instead of a finished weapon.
     */
    public boolean fixture() {
        return fixture;
    }

    public @NotNull String itemModel() {
        return itemModel;
    }

    public @NotNull Map<String, Channel> channels() {
        return channels;
    }

    public @NotNull Steps steps() {
        return steps;
    }

    public @NotNull List<String> anchors() {
        return anchors;
    }

    public @NotNull List<String> reloadClips() {
        return reloadClips;
    }

    /**
     * Reload clips which use the poses of another clip.
     */
    public @NotNull Map<String, String> reloadAliases() {
        return reloadAliases;
    }

    /**
     * The amount of kick of each kick step. These may be negative, and are in no particular order.
     */
    public @NotNull List<Double> kickValues() {
        return kickValues;
    }

    public @NotNull List<BodyPose> body() {
        return body;
    }

    public @NotNull Map<String, Slot> slots() {
        return slots;
    }

    /**
     * Optic key to anchor name.
     */
    public @NotNull Map<String, String> opticAnchors() {
        return opticAnchors;
    }

    /**
     * Muzzle key to the name of the point at the tip of the muzzle.
     */
    public @NotNull Map<String, String> tips() {
        return tips;
    }

    public @NotNull Map<String, Point> points() {
        return points;
    }

    /**
     * Returns the choice key of the first attachment that belongs in the slot, or "stock".
     */
    public @NotNull String choice(@NotNull String slotName, @NotNull Collection<String> attachmentTitles) {
        Slot slot = slots.get(slotName);
        if (slot != null) {
            for (String title : attachmentTitles) {
                String choice = slot.attachments().get(title);
                if (choice != null)
                    return choice;
            }
        }
        return STOCK;
    }

    /**
     * Returns the string to write to the item for a choice key. The index is {@link Slot#index()}.
     */
    public @NotNull String value(@NotNull String slotName, @NotNull String choice) {
        Slot slot = slots.get(slotName);
        return slot == null ? STOCK : slot.value(choice);
    }

    /**
     * Returns the ADS anchor of the optic, falling back to the one of "stock".
     */
    public @Nullable String opticAnchor(@NotNull String opticChoice) {
        return opticAnchors.getOrDefault(opticChoice, opticAnchors.get(STOCK));
    }

    /**
     * Returns the name of the point at the tip of the muzzle, falling back to the one of "stock".
     */
    public @Nullable String tip(@NotNull String muzzleChoice) {
        return tips.getOrDefault(muzzleChoice, tips.get(STOCK));
    }

    public @Nullable Point point(@NotNull String name) {
        return points.get(name);
    }

    /**
     * Returns the shoulder that {@link HandPoint#observerAimed()} turns around when the head turns, in metres
     * relative to the eye. This is final for the given hand, so never mirror it again.
     *
     * @return null if the weapon doesn't have it.
     */
    public @Nullable Vec observerAimedPivot(boolean leftHand) {
        return leftHand ? leftAimedPivot : rightAimedPivot;
    }

    private static Steps readSteps(JsonData data) throws AnimationDataException {
        return new Steps(data.get("slide").integer(0, MAX_STEPS), readOptionalSteps(data.get("mag")),
            data.get("trigger").integer(0, MAX_STEPS), data.get("aim").integer(0, MAX_STEPS),
            data.get("kick").integer(0, MAX_STEPS), data.get("reload").integer(0, MAX_STEPS), readOptionalSteps(data.get("casing")));
    }

    private static int readOptionalSteps(JsonData data) throws AnimationDataException {
        return data.isMissing() ? 0 : data.integer(0, MAX_STEPS);
    }

    private static List<Double> readKickValues(JsonData data, int steps) throws AnimationDataException {
        List<Double> values = new ArrayList<>();
        if (data.isMissing()) {
            for (int i = 0; i <= steps; i++)
                values.add(steps == 0 ? 0.0 : (double) i / steps);
            return List.copyOf(values);
        }

        for (JsonData entry : data.list()) {
            double value = entry.number(-1, 1);
            if (values.contains(value))
                throw entry.error("duplicate " + value);
            values.add(value);
        }
        if (values.size() != steps + 1)
            throw data.error("expected " + (steps + 1) + " values, since steps.kick is " + steps + ", got " + values.size());
        if (values.getFirst() != 0.0)
            throw data.error("the first value must be 0");
        return List.copyOf(values);
    }

    private static Map<String, Channel> readChannels(JsonData data) throws AnimationDataException {
        Map<String, Channel> channels = new LinkedHashMap<>();
        Map<Channel, String> used = new HashMap<>();
        for (Map.Entry<String, JsonData> entry : data.entries().entrySet()) {
            JsonData value = entry.getValue();
            String type = value.get("type").string();
            if (!List.of("floats", "strings", "flags").contains(type))
                throw value.get("type").error("expected floats, strings or flags, got \"" + type + "\"");
            Channel channel = new Channel(value.get("component").string(), type, value.get("index").integer(0, MAX_INDEX));
            String other = used.put(channel, entry.getKey());
            if (other != null)
                throw value.error("uses the same slot as " + other);
            channels.put(entry.getKey(), channel);
        }

        if (!channels.containsKey(BODY))
            throw data.get(BODY).error("missing channel");
        for (Map.Entry<String, Channel> entry : channels.entrySet()) {
            Channel channel = entry.getValue();
            JsonData value = data.get(entry.getKey());
            if (FLOAT_CHANNELS.contains(entry.getKey())) {
                if (!channel.type().equals("floats"))
                    throw value.get("type").error("expected floats, got " + channel.type());
                if (channel.index() == 0)
                    throw value.get("index").error("index 0 is reserved for skins");
            } else if (FLAG_CHANNELS.contains(entry.getKey())) {
                if (!channel.type().equals("flags"))
                    throw value.get("type").error("expected flags, got " + channel.type());
            } else if (channel.type().equals("floats") && channel.index() != 0) {
                throw value.error("unknown channel, expected one of " + FLOAT_CHANNELS);
            }
        }
        return Collections.unmodifiableMap(channels);
    }

    private List<BodyPose> readBody(JsonData data) throws AnimationDataException {
        List<BodyPose> poses = new ArrayList<>();
        for (JsonData entry : data.list()) {
            BodyPose pose = readPose(entry);
            if (pose.i() != poses.size())
                throw entry.get("i").error("expected " + poses.size() + ", got " + pose.i());
            Integer other = palette.putIfAbsent(new PoseKey(pose.anchor(), pose.aim(), pose.kick(), pose.reloadClip(), pose.reload()), pose.i());
            if (other != null)
                throw entry.error("same pose as body[" + other + "]");
            poses.add(pose);
        }

        Integer hip = palette.get(new PoseKey(null, 0, 0, null, 0));
        if (hip == null || hip != 0)
            throw data.error("index 0 must be the static hip pose");

        // Kick is optional, but aiming and reloading need every step. Both ends of a reload may use the hip pose
        for (String anchor : anchors) {
            for (int aim = 1; aim <= steps.aim; aim++)
                requirePose(data, new PoseKey(anchor, aim, 0, null, 0));
        }
        for (String clip : reloadClips) {
            for (int reload = 1; reload < steps.reload; reload++)
                requirePose(data, new PoseKey(null, 0, 0, clip, reload));
        }
        return List.copyOf(poses);
    }

    private BodyPose readPose(JsonData data) throws AnimationDataException {
        int i = data.get("i").integer(0, Integer.MAX_VALUE);
        JsonData anchorData = data.get("anchor");
        JsonData clipData = data.get("reloadClip");
        String anchor = anchorData.isNull() ? null : anchorData.string();
        String clip = clipData.isNull() ? null : clipData.string();
        int aim = data.get("aim").integer(0, steps.aim);
        int kick = data.get("kick").integer(0, steps.kick);
        int reload = data.get("reload").integer(0, steps.reload);

        if (anchor != null && !anchors.contains(anchor))
            throw anchorData.error("unknown anchor \"" + anchor + "\"");
        if ((anchor != null) != (aim > 0))
            throw anchorData.error("must be set when aim is above 0, and null otherwise");
        if (clip != null && !reloadClips.contains(clip))
            throw clipData.error("unknown reload clip \"" + clip + "\"");
        if (clip != null && (aim != 0 || kick != 0))
            throw clipData.error("reload poses must have aim 0 and kick 0");
        if (clip == null && reload != 0)
            throw data.get("reload").error("must be 0 without a reloadClip");
        return new BodyPose(i, anchor, aim, kick, clip, reload);
    }

    private void requirePose(JsonData data, PoseKey key) throws AnimationDataException {
        if (!palette.containsKey(key))
            throw data.error("missing pose " + key);
    }

    private static Map<String, Slot> readSlots(JsonData data) throws AnimationDataException {
        Map<String, Slot> slots = new LinkedHashMap<>();
        Set<Integer> used = new HashSet<>();
        for (Map.Entry<String, JsonData> entry : data.entries().entrySet()) {
            JsonData indexData = entry.getValue().get("index");
            int index = indexData.integer(0, MAX_INDEX);
            if (!used.add(index))
                throw indexData.error("already used by another slot");

            JsonData attachmentData = entry.getValue().get("attachments");
            JsonData valueData = entry.getValue().get("values");
            Map<String, String> values = valueData.isMissing() ? Map.of() : valueData.strings();
            Map<String, String> attachments = new LinkedHashMap<>();
            if (!attachmentData.isMissing() || valueData.isMissing()) {
                attachments.putAll(attachmentData.strings());
                for (String choice : values.keySet()) {
                    if (!choice.equals(STOCK) && !attachments.containsValue(choice))
                        throw valueData.get(choice).error("no attachment uses this choice");
                }
            } else {
                for (String title : values.keySet()) {
                    if (!title.equals(STOCK))
                        attachments.put(title, title);
                }
            }
            slots.put(entry.getKey(), new Slot(index, Collections.unmodifiableMap(attachments), Collections.unmodifiableMap(values)));
        }
        return Collections.unmodifiableMap(slots);
    }

    private static Map<String, String> readReferences(JsonData data, Collection<String> targets, String targetKey) throws AnimationDataException {
        Map<String, String> references = data.strings();
        for (Map.Entry<String, String> entry : references.entrySet()) {
            if (!targets.contains(entry.getValue()))
                throw data.get(entry.getKey()).error("\"" + entry.getValue() + "\" is not in " + targetKey);
        }
        return Collections.unmodifiableMap(references);
    }

    private Map<String, Point> readPoints(JsonData data) throws AnimationDataException {
        Map<String, Point> points = new LinkedHashMap<>();
        for (Map.Entry<String, JsonData> entry : data.entries().entrySet()) {
            JsonData value = entry.getValue();
            Vec model = readVec(value.get("model"));
            HandPoint right = readHandPoint(value);

            JsonData leftData = value.get("left");
            HandPoint left = leftData.isMissing() ? right.mirrored() : readHandPoint(leftData);
            for (String anchor : right.ownerAds().keySet()) {
                if (!left.ownerAds().containsKey(anchor))
                    throw leftData.get("ownerAds").get(anchor).error("missing, since the right hand has this anchor");
            }
            points.put(entry.getKey(), new Point(model, right.ownerHip(), right.ownerAds(), right.observer(), right.observerAimed(), left));
        }
        return Collections.unmodifiableMap(points);
    }

    private HandPoint readHandPoint(JsonData data) throws AnimationDataException {
        Map<String, Vec> ownerAds = new LinkedHashMap<>();
        for (Map.Entry<String, JsonData> ads : data.get("ownerAds").entries().entrySet()) {
            if (!anchors.contains(ads.getKey()))
                throw ads.getValue().error("unknown anchor");
            ownerAds.put(ads.getKey(), readVec(ads.getValue()));
        }
        Vec observer = readVec(data.get("observer"));
        JsonData aimedData = data.get("observerAimed");
        return new HandPoint(readVec(data.get("ownerHip")), Collections.unmodifiableMap(ownerAds), observer,
            aimedData.isMissing() ? observer : readVec(aimedData));
    }

    private static Vec readVec(JsonData data) throws AnimationDataException {
        List<JsonData> list = data.tuple("x", "y", "z");
        return new Vec(list.get(0).number(), list.get(1).number(), list.get(2).number());
    }

    /**
     * Where a value is stored on the item.
     *
     * @param type "floats", "strings" or "flags".
     */
    public record Channel(@NotNull String component, @NotNull String type, int index) {
    }

    /**
     * The highest value of each quantized pose value. 0 means that the pack has only the idle pose.
     */
    public record Steps(int slide, int mag, int trigger, int aim, int kick, int reload, int casing) {

        public Steps(int slide, int mag, int trigger, int aim, int kick, int reload) {
            this(slide, mag, trigger, aim, kick, reload, 0);
        }
    }

    public record BodyPose(int i, @Nullable String anchor, int aim, int kick, @Nullable String reloadClip, int reload) {
    }

    /**
     * @param index       The index in the strings of the item.
     * @param attachments Attachment title to choice key.
     * @param values      Choice key to the string on the item, for choices where these are different.
     */
    public record Slot(int index, @NotNull Map<String, String> attachments, @NotNull Map<String, String> values) {

        public Slot(int index, @NotNull Map<String, String> attachments) {
            this(index, attachments, Map.of());
        }

        /**
         * Returns the string on the item. A choice which doesn't belong in this slot is "stock".
         */
        public @NotNull String value(@NotNull String choice) {
            String known = attachments.containsValue(choice) ? choice : STOCK;
            return values.getOrDefault(known, known);
        }
    }

    /**
     * A named point on the weapon. The owner and observer positions are in metres relative to the eye, x
     * right, y up, z forward. Those of this record are for the right hand, so use {@link #hand(boolean)}
     * when the weapon can be in either hand.
     */
    public record Point(@NotNull Vec model, @NotNull Vec ownerHip, @NotNull Map<String, Vec> ownerAds,
                        @NotNull Vec observer, @NotNull Vec observerAimed, @NotNull HandPoint left) {

        public Point(@NotNull Vec model, @NotNull Vec ownerHip, @NotNull Map<String, Vec> ownerAds, @NotNull Vec observer,
                     @NotNull HandPoint left) {
            this(model, ownerHip, ownerAds, observer, observer, left);
        }

        /**
         * Mirrors the right hand for the left hand.
         */
        public Point(@NotNull Vec model, @NotNull Vec ownerHip, @NotNull Map<String, Vec> ownerAds, @NotNull Vec observer) {
            this(model, ownerHip, ownerAds, observer, new HandPoint(ownerHip, ownerAds, observer).mirrored());
        }

        /**
         * Returns the final positions for the given hand. Never mirror these again.
         */
        public @NotNull HandPoint hand(boolean leftHand) {
            return leftHand ? left : new HandPoint(ownerHip, ownerAds, observer, observerAimed);
        }
    }

    /**
     * The positions of a {@link Point} for 1 hand.
     *
     * @param observer      What others see with the normal arm pose.
     * @param observerAimed What others see while the arm is raised like with a bow, looking straight ahead. Same
     *                      as observer when the file doesn't have it.
     */
    public record HandPoint(@NotNull Vec ownerHip, @NotNull Map<String, Vec> ownerAds, @NotNull Vec observer,
                            @NotNull Vec observerAimed) {

        public HandPoint(@NotNull Vec ownerHip, @NotNull Map<String, Vec> ownerAds, @NotNull Vec observer) {
            this(ownerHip, ownerAds, observer, observer);
        }

        private HandPoint mirrored() {
            Map<String, Vec> ads = new LinkedHashMap<>();
            ownerAds.forEach((anchor, position) -> ads.put(anchor, position.mirrored()));
            return new HandPoint(ownerHip.mirrored(), Collections.unmodifiableMap(ads), observer.mirrored(), observerAimed.mirrored());
        }
    }

    public record Vec(double x, double y, double z) {

        private Vec mirrored() {
            return new Vec(0.0 - x, y, z); // avoids -0.0
        }
    }

    private record PoseKey(@Nullable String anchor, int aim, int kick, @Nullable String reloadClip, int reload) {
    }
}

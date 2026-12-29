/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.compat.modelengine;

import com.cjcrafter.weaponmechanicscosmetics.animation.compat.RigOptions;
import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.animation.BlueprintAnimation;
import com.ticxo.modelengine.api.animation.handler.AnimationHandler;
import com.ticxo.modelengine.api.animation.property.IAnimationProperty;
import com.ticxo.modelengine.api.entity.Dummy;
import com.ticxo.modelengine.api.entity.Hitbox;
import com.ticxo.modelengine.api.entity.data.IEntityData;
import com.ticxo.modelengine.api.events.ModelRegistrationEvent;
import com.ticxo.modelengine.api.generator.ModelGenerator;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import com.ticxo.modelengine.api.model.bone.BoneBehaviorTypes;
import com.ticxo.modelengine.api.model.bone.ManualAnimator;
import com.ticxo.modelengine.api.model.bone.ModelBone;
import com.ticxo.modelengine.api.utils.math.Transform;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Has ModelEngine types, so do not load this class before checking that ModelEngine is enabled.
 */
public final class ModelEngineProvider implements ModelProvider, Listener {

    private final Plugin plugin;
    private volatile boolean isReady;
    private volatile Runnable onUnavailable = () -> {
    };

    public ModelEngineProvider(@NotNull Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void start(@NotNull Runnable onUnavailable) {
        this.onUnavailable = onUnavailable;
        isReady = ModelEngineAPI.getAPI().getModelGenerator().isInitialized();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * A reload replaces the blueprints, so the models that use the old ones have to go first.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onRegistration(ModelRegistrationEvent event) {
        if (event.getPhase() == ModelGenerator.Phase.FINISHED)
            isReady = true;
        else if (isReady)
            stop();
    }

    /**
     * This happens before ModelEngine stops. It has its own event for this, but not in every build of R4.2.0.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin().getName().equals("ModelEngine"))
            stop();
    }

    private void stop() {
        isReady = false;
        onUnavailable.run();
    }

    @Override
    public boolean isReady() {
        return isReady;
    }

    @Override
    public boolean hasModel(@NotNull String id) {
        return ModelEngineAPI.getBlueprint(id) != null;
    }

    @Override
    public @NotNull Model spawn(@NotNull RigOptions options, @NotNull Player owner, @NotNull Placement placement, @NotNull ModelState state) {
        return new EngineModel(options, owner, placement, state);
    }

    private static final class EngineModel implements Model {

        private static final int MAX_MISSED_TICKS = 40;

        private record Target(Placement placement, ModelState state) {
        }

        private final RigOptions options;
        private final Dummy<Object> dummy = new Dummy<>();
        private final ModeledEntity entity;
        private final ActiveModel model;

        private final AtomicInteger missedTicks = new AtomicInteger();
        private volatile Target target;
        private volatile Throwable failure;

        // Only used by the ticks of ModelEngine
        private final Set<String> playing = new HashSet<>();
        private Placement shownPlacement;
        private ModelState shownState;

        private EngineModel(RigOptions options, Player owner, Placement placement, ModelState state) {
            this.options = options;
            target = new Target(placement, state);
            dummy.setDetectingPlayers(false); // only show it to the viewers we add
            dummy.setForceHidden(owner, true);
            dummy.setHitbox(new Hitbox(0.0, 0.0, 0.0, 0.0));
            dummy.setBoundingBox(new BoundingBox());
            dummy.syncLocation(placement.location().clone());

            // Viewers of the model have no held item, so it can never be culled
            IEntityData data = dummy.getData();
            data.setBackCull(false);
            data.setBlockedCull(false);
            data.setVerticalCull(false);

            entity = ModelEngineAPI.createModeledEntity(dummy);
            try {
                entity.setSaved(false);
                model = ModelEngineAPI.createActiveModel(options.model());
                disableHitbox();
                model.setShadowVisible(false);
                model.setScale(options.scale() * HandPose.PLAYER_SCALE);
                entity.addModel(model, false);
                if (!entity.getModels().containsValue(model))
                    throw new IllegalStateException("Another plugin prevented the model from being added");
                takeControl();
                updateBones(state); // nobody may see parts that are not attached
                shownState = state;
                entity.registerTickTask(ModeledEntity.Phase.PRE_DATA_SYNC, (Consumer<ModeledEntity>) ignore -> onEngineTick());
            } catch (RuntimeException | LinkageError ex) {
                dummy.setRemoved(true);
                throw ex;
            }
        }

        @Override
        public void setViewer(@NotNull Player viewer, boolean isViewer) {
            dummy.setForceViewing(viewer, isViewer);
        }

        @Override
        public boolean isShownTo(@NotNull Player viewer) {
            return entity.isInitialized() && dummy.getData().getTracking().containsKey(viewer.getUniqueId());
        }

        @Override
        public void update(@NotNull Placement placement, @NotNull ModelState state) {
            if (failure != null)
                throw new IllegalStateException("Failed to update the model", failure);

            target = new Target(placement, state);
            missedTicks.incrementAndGet();
        }

        @Override
        public boolean isAlive() {
            return !dummy.isRemoved() && !entity.isDestroyed() && missedTicks.get() <= MAX_MISSED_TICKS;
        }

        @Override
        public void remove() {
            dummy.getData().getTracked().clearForcedPairing();
            dummy.setRemoved(true); // ModelEngine despawns it
        }

        /**
         * ModelEngine reads models on its own threads, so this is the only place where the model is changed.
         */
        private void onEngineTick() {
            if (failure != null || dummy.isRemoved())
                return;

            missedTicks.set(0);
            try {
                Target current = target;
                if (current.placement != shownPlacement) {
                    shownPlacement = current.placement;
                    dummy.syncLocation(current.placement.location().clone());
                }
                if (!current.state.hasSameBones(shownState))
                    updateBones(current.state);
                shownState = current.state;
                updateClips(current.state);
            } catch (RuntimeException | LinkageError ex) {
                failure = ex;
            }
        }

        /**
         * The model is only for looks. Anything that can be hit would block shots at the shooter.
         */
        private void disableHitbox() {
            // The bones of the model only exist after it was added, which would also spawn their hitboxes
            model.getBlueprint().getFlatMap().forEach((name, bone) -> {
                if (bone.getBehaviors().containsKey(BoneBehaviorTypes.SUB_HITBOX.getId()) || bone.getCachedBehaviorProvider().containsKey(BoneBehaviorTypes.SUB_HITBOX))
                    throw new IllegalStateException("The bone '" + name + "' is a hitbox, which is not allowed for weapons");
            });
            model.setMainHitbox(false);
            model.setHitboxVisible(false);
            model.setHitboxScale(0.0);
            model.setCanHurt(false);
        }

        /**
         * The top bones follow the hand, and the bones of the slide or bolt follow the timeline.
         */
        private void takeControl() {
            for (ModelBone bone : model.getBones().values()) {
                Vector3f rest = new Vector3f(bone.getBlueprintBone().getLocalPosition());
                if (bone.getParent() == null) {
                    bone.setManualAnimator(animator(true, this::moveToHand));
                } else if (options.action().containsKey(bone.getBoneId())) {
                    Vector3f travel = RigSpace.position(options.action().get(bone.getBoneId()));
                    bone.setManualAnimator(animator(false, current -> moveAction(current.getLocalTransform(), rest, travel)));
                }
            }
        }

        private void updateBones(ModelState state) {
            for (ModelBone bone : model.getBones().values()) {
                // A bone is also hidden when one of its parents is
                Boolean isVisible = null;
                for (ModelBone current = bone; current != null; current = current.getParent()) {
                    Boolean own = options.isVisible(current.getBoneId(), state.parts(), state.deviceOn());
                    if (own != null)
                        isVisible = own && !Boolean.FALSE.equals(isVisible);
                }
                if (isVisible != null)
                    bone.setVisible(isVisible);
            }
        }

        /**
         * The clips also move the top bones, like the tilt of a reload. The hand moves the result of that.
         */
        private void moveToHand(ModelBone bone) {
            model.getAnimationHandler().updateBone(bone);
            Transform transform = bone.getLocalTransform();
            Quaternionf hand = RigSpace.rotation(target.placement.rotation());
            // Don't use the "safe" getters here, they still have the values of the last tick
            transform.mutatePosition(clip -> clip.set(RigSpace.position(clip, options.origin(), hand)));
            transform.mutateLeftQuaternion(clip -> clip.premul(hand));
        }

        private void moveAction(Transform transform, Vector3f pivot, Vector3f travel) {
            float open = (float) target.state.action();
            transform.mutatePosition(current -> current.set(travel).mul(open).add(pivot));
        }

        /**
         * ModelEngine calls the animator instead of applying the clips to the bone.
         *
         * <p>
         * This is a proxy since MechanicsCore loads every class of our JAR, which fails for a class that
         * implements a ModelEngine interface when ModelEngine is missing.
         *
         * @param addRest Whether ModelEngine includes the position of the bone in the blueprint.
         */
        private static ManualAnimator animator(boolean addRest, Consumer<ModelBone> animation) {
            return (ManualAnimator) Proxy.newProxyInstance(ManualAnimator.class.getClassLoader(), new Class<?>[]{ManualAnimator.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "applyBoneDefaultLocal" -> addRest;
                    case "animate" -> {
                        animation.accept((ModelBone) args[0]);
                        yield null;
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "WeaponMechanicsCosmetics animator";
                    default -> throw new UnsupportedOperationException(method.toString());
                });
        }

        private void updateClips(ModelState state) {
            AnimationHandler handler = model.getAnimationHandler();
            playing.removeIf(clip -> {
                if (state.clips().containsKey(clip))
                    return false;
                handler.forceStopAnimation(clip);
                return true;
            });

            Map<String, BlueprintAnimation> animations = model.getBlueprint().getAnimations();
            state.clips().forEach((clip, progress) -> {
                BlueprintAnimation animation = animations.get(clip);
                if (animation == null)
                    return; // the model does not have to use every clip

                IAnimationProperty property = handler.getAnimation(clip);
                if (property == null)
                    property = handler.playAnimation(clip, 0.0, 0.0, 0.0, true);
                if (property == null)
                    return; // another plugin prevented it

                playing.add(clip);
                property.setForceLoopMode(BlueprintAnimation.LoopMode.HOLD);
                property.setSpeed(ModelState.speedTo(progress, animation.getLength(), property.getTime()));
            });
        }
    }
}

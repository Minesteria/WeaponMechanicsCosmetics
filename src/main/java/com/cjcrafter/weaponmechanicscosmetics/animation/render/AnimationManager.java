/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.CasingLimits;
import com.cjcrafter.weaponmechanicscosmetics.animation.casing.Casings;
import com.cjcrafter.weaponmechanicscosmetics.animation.compat.CompatFactory;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.DeviceType;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.EffectSink;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.MuzzleEffect;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.Shot;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.ShotEffects;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.ChannelFrame;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ActionPhase;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ReloadKind;
import com.cjcrafter.weaponmechanicscosmetics.animation.timeline.ShotSnapshot;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import me.deecaad.core.file.Configuration;
import me.deecaad.weaponmechanics.WeaponMechanics;
import me.deecaad.weaponmechanics.weapon.trigger.TriggerListener;
import me.deecaad.weaponmechanics.weapon.trigger.TriggerType;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponActionPhaseEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponDischargeEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponEquipEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponReloadCancelEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponReloadCompleteEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponScopeEvent;
import me.deecaad.weaponmechanics.wrappers.EntityWrapper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.MainHand;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Connects the events of WeaponMechanics and the server to the animations of held weapons.
 *
 * <p>
 * Everything about 1 entity happens on the scheduler of that entity. Netty threads only read the immutable
 * {@link HandView}s. An entity only has a task while something moves.
 */
public final class AnimationManager implements Listener, TriggerListener {

    /**
     * Sends items to observers. Implemented by the only listener that changes equipment packets, so that
     * poses and animations are always combined.
     */
    public interface EquipmentSender {

        /**
         * @param item     The item without a third person pose. It is shared by viewers, so it must not be modified.
         * @param isHidden Whether to only show the pose of the arm.
         */
        void sendHand(@NotNull User viewer, int entityId, boolean isMainHand, @NotNull ItemStack item, boolean isHidden);

        /**
         * Returns how viewers see the arm of the entity, or NONE.
         */
        @NotNull ItemConsumable.Animation getArmPose(int entityId, boolean isMainHand, @NotNull String weaponTitle);
    }

    private static final int MAX_TICK_STEP = 20;
    private static final int VR_POLL_TICKS = 4;
    private static final int DEVICE_TICKS = 2;
    private static final double DEFAULT_FOV = 70.0;

    private static final class Animator {
        final LivingEntity entity;
        final Hand mainHand = new Hand(true);
        final Hand offHand = new Hand(false);
        long tick; // only increases, unlike the server tick on Folia
        int serverTick;
        AnimationAccess.Task task;
        AnimationAccess.Task vrTask; // only while a weapon is held in VR

        Animator(LivingEntity entity) {
            this.entity = entity;
        }

        Hand getHand(boolean isMainHand) {
            return isMainHand ? mainHand : offHand;
        }
    }

    private static final class Hand {
        final boolean isMainHand;
        HandSession session;
        ObserverBackend.View observerView;
        ObserverBackend.Frame observerFrame; // the last one that was shown

        ItemConsumable.Animation armPose; // the last one that was sent
        ItemStack item; // the real item, or null when it has to be converted again
        boolean isChanged; // the tags of the item, or the item in the other hand, may be different
        boolean isDropCancelled; // the same weapon gets a new item object
        boolean areObserversStale; // some still see an older frame, which has to be fixed once nothing moves

        Hand(boolean isMainHand) {
            this.isMainHand = isMainHand;
        }
    }

    private final HandViews views;
    private final EquipmentSender sender;
    private final AnimationAccess access;
    private final VisualItems visuals;
    private final Map<UUID, Animator> animators = new ConcurrentHashMap<>();
    private final List<Animator> retiredAnimators = new ArrayList<>(); // main thread
    private final Casings casings = new Casings();
    private volatile EffectSink effects = new ShotEffects(casings, DEFAULT_FOV, false);
    private volatile boolean isActive;
    private volatile boolean isDisabling;
    private ObserverBackend observerBackend;

    public AnimationManager(@NotNull HandViews views, @NotNull EquipmentSender sender) {
        this(views, sender, new ServerAccess());
    }

    AnimationManager(@NotNull HandViews views, @NotNull EquipmentSender sender, @NotNull AnimationAccess access) {
        this.views = views;
        this.sender = sender;
        this.access = access;
        this.visuals = new VisualItems(access::findAnimation);
    }

    /**
     * Whether any weapon is animated. When this is false, packets don't have to be changed.
     */
    public boolean isActive() {
        return isActive;
    }

    /**
     * Call on the main thread, after the configs were loaded and the listeners were registered.
     */
    public void enable() {
        disable();

        boolean hasAnimations = WeaponMechanics.getInstance().getWeaponConfigurations().values().stream()
            .anyMatch(value -> value instanceof WeaponAnimation animation && animation.isEnabled());
        if (hasAnimations && !WeaponIdentity.isSupported()) {
            hasAnimations = false;
            WeaponMechanicsCosmetics.getInstance().getDebugger().severe("Weapon animations are disabled, since this server version is not supported");
        }

        Configuration config = WeaponMechanicsCosmetics.getInstance().getConfiguration();
        ShotEffects effects = new ShotEffects(casings, Math.clamp(config.getDouble("Weapon_Animations.Base_FOV", DEFAULT_FOV), 30.0, 110.0),
            config.getBoolean("Weapon_Animations.Reduced_Effects", false));
        if (hasAnimations) {
            try {
                observerBackend = CompatFactory.create(WeaponMechanicsCosmetics.getInstance());
            } catch (Exception | LinkageError ex) {
                WeaponMechanicsCosmetics.getInstance().getDebugger().warning("Could not use the optional model plugins, using the held items instead", ex);
            }
            casings.enable(CasingLimits.parse(config));
        }
        start(hasAnimations, effects);
    }

    void start(boolean hasAnimations, @NotNull EffectSink effects) {
        boolean wasActive = isActive;
        isActive = hasAnimations;
        this.effects = effects;

        for (Animator animator : retiredAnimators) {
            access.run(animator.entity, () -> {
                closeAll(animator, true);
                refresh(animator.entity, true);
            });
        }
        retiredAnimators.clear();

        // The visible parts of every weapon in the inventory may have changed
        if (wasActive || hasAnimations) {
            for (Player player : access.onlinePlayers()) {
                access.run(player, () -> {
                    player.updateInventory();
                    refresh(player, true);
                });
            }
        }
    }

    /**
     * Stops all animations. Call on the main thread.
     */
    public void disable() {
        isDisabling = true;
        for (Animator animator : animators.values()) {
            // Entities of other Folia threads cannot be accessed now, and tasks are about to be cancelled. If this
            // is a reload, then these are closed on their own scheduler afterwards
            if (!access.isOwnedByCurrentRegion(animator.entity)) {
                retiredAnimators.add(animator);
                continue;
            }
            closeAll(animator, true);
            refreshObservers(animator, animator.mainHand);
            refreshObservers(animator, animator.offHand);
        }
        animators.clear();
        casings.shutdown();

        if (observerBackend != null) {
            try {
                observerBackend.shutdown();
            } catch (Exception | LinkageError ex) {
                logBackendError(ex);
            }
            observerBackend = null;
        }
        isDisabling = false;
    }

    /**
     * Shows the real items to everybody. Call this after the packet listener was removed.
     */
    public void restoreInventories() {
        if (!isActive)
            return;
        isActive = false;
        for (Player player : access.onlinePlayers()) {
            if (access.isOwnedByCurrentRegion(player))
                player.updateInventory();
        }
    }

    // ----- Events -----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDischarge(WeaponDischargeEvent event) {
        WeaponAnimation animation = isActive ? access.findAnimation(event.getWeaponTitle()) : null;
        if (animation == null)
            return;

        LivingEntity shooter = event.getShooter();
        boolean isMainHand = !event.isOffHand();
        Animator animator = getAnimator(shooter);
        Hand hand = animator.getHand(isMainHand);
        update(animator, hand);
        HandSession session = getSession(event, hand);

        org.bukkit.inventory.ItemStack stack = event.getWeaponStack();
        // Other plugins let mobs shoot without telling which item was used
        if (stack == null && shooter instanceof Mob && hand.session != null && hand.session.title.equals(event.getWeaponTitle())) {
            session = hand.session;
            EntityEquipment equipment = shooter.getEquipment();
            stack = equipment == null ? null : isMainHand ? equipment.getItemInMainHand() : equipment.getItemInOffHand();
        }
        WeaponParts parts = getParts(animation, stack);
        MuzzleEffect muzzle = animation.getMuzzle(parts.muzzle());
        ShotSnapshot snapshot = new ShotSnapshot(event.getDischargeId(), event.getHand() != null && access.isZooming(shooter, isMainHand),
            parts.anchor(animation.getMap()), parts.muzzle(), isLastRound(event),
            MuzzleEffect.flashVariant(muzzle.type(), effects.getOptions(muzzle), event.getDischargeId()), parts.optic());

        double aim = 0.0;
        if (session != null) {
            session.setParts(parts, animator.tick);
            session.setAiming(snapshot.ads(), animator.tick);
            aim = session.getAim(animator.tick);
        }
        Shot shot = new Shot(snapshot, shooter, event.getWeaponTitle(), stack, animation, parts, shooter.getEyeLocation(),
            shooter.getBodyYaw(), isLeftArm(shooter, isMainHand), isArmRaised(shooter, isMainHand, event.getWeaponTitle()), aim,
            event.getHand() == null ? 1.0 : access.getZoom(shooter, isMainHand), access.nanoTime());

        // The API can shoot weapons that nobody holds. Those have effects, but there is nothing to animate
        if (session == null) {
            removeUnused(animator);
            effects.shot(shot);
            if (animation.getProfile().roles().contains(Role.CASING))
                ejectLater(shot);
            return;
        }

        // Don't wait for the next tick, so the flash and the report start together with the shot
        hand.item = null;
        if (!session.fire(shot, animator.tick))
            return;
        wake(animator);
        session.playEffects(effects, shooter, animator.tick, access.nanoTime());
        if (!session.isClosed())
            render(animator, hand);
    }

    /**
     * With several shots in the same tick, the ammo of all of them is taken from the item before the first shot.
     */
    private boolean isLastRound(WeaponDischargeEvent event) {
        if (event.getRemainingAmmo() >= 0)
            return event.getRemainingAmmo() == 0;
        return event.getWeaponStack() != null && access.isEmpty(event.getWeaponStack());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPhase(WeaponActionPhaseEvent event) {
        Animator animator = getUpdatedAnimator(event);
        HandSession session = animator == null ? null : getSession(event, animator.getHand(event.isMainHand()));
        if (session == null)
            return;

        ActionPhase phase = switch (event.getPhase()) {
            case OPEN -> ActionPhase.OPEN;
            case RELOAD -> ActionPhase.BODY;
            case CLOSE -> ActionPhase.CLOSE;
        };
        ReloadKind kind = event.getAmmoAtStart() == 0 ? ReloadKind.EMPTY : ReloadKind.PARTIAL;
        session.actionPhase(phase, kind, event.getDurationTicks(), event.getSequenceId(),
            event.getCause() == WeaponActionPhaseEvent.Cause.SHOOT, event.getAmmoPerReload() != -1, animator.tick);
        wake(animator);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onReloadCancel(WeaponReloadCancelEvent event) {
        Animator animator = getUpdatedAnimator(event);
        HandSession session = animator == null ? null : getSession(event, animator.getHand(event.isMainHand()));
        if (session != null) {
            session.cancelReload(isActionOpen(session.title, session.animation, event.getWeaponStack()), animator.tick);
            wake(animator);
        }
    }

    /**
     * With Ammo_Per_Reload this is called after every loop, so it is not always the end of the reload.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onReloadComplete(WeaponReloadCompleteEvent event) {
        Animator animator = getUpdatedAnimator(event);
        HandSession session = animator == null ? null : getSession(event, animator.getHand(event.isMainHand()));
        if (session != null) {
            session.onReloadComplete(isActionOpen(session.title, session.animation, event.getWeaponStack()), animator.tick);
            wake(animator);
        }
    }

    /**
     * Other listeners may still cancel this event, and forced zoom outs cannot be cancelled. The task reads
     * what WeaponMechanics really did.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onScope(WeaponScopeEvent event) {
        Animator animator = animators.get(event.getShooter().getUniqueId());
        if (animator != null)
            wake(animator);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEquip(WeaponEquipEvent event) {
        // The item is not in the hand yet
        if (isActive && event.getShooter() instanceof Player && access.findAnimation(event.getWeaponTitle()) != null)
            refreshLater(event.getShooter());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) {
        Animator animator = animators.get(event.getPlayer().getUniqueId());
        if (animator != null)
            close(animator, animator.mainHand, true);
        if (isActive)
            refreshLater(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        Animator animator = animators.get(event.getPlayer().getUniqueId());
        if (animator != null)
            closeAll(animator, false);
        if (isActive)
            refreshLater(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrop(PlayerDropItemEvent event) {
        Animator animator = animators.get(event.getPlayer().getUniqueId());
        if (animator == null)
            return;

        // The server puts another item object in the slot when this was cancelled, for example by a weapon
        // which reloads with the drop key
        HandSession session = animator.mainHand.session;
        animator.mainHand.isDropCancelled = event.isCancelled() && session != null && session.title.equals(access.getTitle(event.getItemDrop().getItemStack()));
        refreshLater(event.getPlayer());
    }

    /**
     * Called right before the slot is sent to the player, for clicks, attachments, skins, ammo, and
     * everything else that changes an item.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSlotChange(PlayerInventorySlotChangeEvent event) {
        int slot = event.getSlot();
        Player player = event.getPlayer();
        if (isActive && (slot == HandView.OFF_HAND_SLOT || slot == player.getInventory().getHeldItemSlot()))
            onItemChange(player, slot != HandView.OFF_HAND_SLOT);
    }

    /**
     * Called right before the equipment is sent to observers.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEquipmentChange(EntityEquipmentChangedEvent event) {
        if (!isActive)
            return;
        if (event.getEquipmentChanges().containsKey(EquipmentSlot.HAND))
            onItemChange(event.getEntity(), true);
        if (event.getEquipmentChanges().containsKey(EquipmentSlot.OFF_HAND))
            onItemChange(event.getEntity(), false);
    }

    private void onItemChange(LivingEntity entity, boolean isMainHand) {
        Animator animator = animators.get(entity.getUniqueId());
        if (animator == null) {
            // Other entities only need a session once they shoot
            org.bukkit.inventory.ItemStack stack = entity instanceof Player ? getStack(entity, isMainHand) : null;
            if (stack == null || access.findAnimation(access.getTitle(stack)) == null)
                return;
            animator = getAnimator(entity);
        }

        animator.getHand(isMainHand).item = null;

        // The other weapon may have to show or hide its support hand
        animator.mainHand.isChanged = true;
        animator.offHand.isChanged = true;
        update(animator, animator.mainHand);
        update(animator, animator.offHand);
        if (!removeUnused(animator))
            wake(animator);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        remove(event.getEntity(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        remove(event.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(EntityRemoveFromWorldEvent event) {
        remove(event.getEntity(), false);
    }

    /**
     * Called after joining, respawning, and changing worlds.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdd(EntityAddToWorldEvent event) {
        if (isActive && event.getEntity() instanceof Player player)
            refreshLater(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        remove(event.getPlayer(), false);
        if (isActive)
            refreshLater(event.getPlayer());
    }

    // ----- Light and laser control -----

    @Override
    public boolean allowOtherTriggers() {
        return false;
    }

    /**
     * WeaponMechanics asks this listener last, so every existing control comes first.
     */
    @Override
    public boolean tryUse(EntityWrapper wrapper, String weaponTitle, org.bukkit.inventory.ItemStack weaponStack, EquipmentSlot slot,
                          TriggerType triggerType, boolean isDualWield, @Nullable LivingEntity victim) {
        WeaponAnimation animation = isActive ? access.findAnimation(weaponTitle) : null;
        if (animation == null || animation.getDeviceTrigger() == null || !animation.getDeviceTrigger().check(triggerType, slot, wrapper))
            return false;

        Animator animator = getAnimator(wrapper.getEntity());
        Hand hand = animator.getHand(slot == EquipmentSlot.HAND);
        update(animator, hand);
        if (hand.session == null || !hand.session.getParts().hasDevice()) {
            removeUnused(animator);
            return false;
        }

        hand.session.toggleDevice();
        wake(animator);
        return true;
    }

    // ----- Sessions -----

    private Animator getAnimator(LivingEntity entity) {
        // Players may get a new object, for example when an NPC is recreated
        Animator animator = animators.get(entity.getUniqueId());
        if (animator != null && animator.entity != entity)
            remove(animator.entity, false);
        return animators.computeIfAbsent(entity.getUniqueId(), ignore -> new Animator(entity));
    }

    private @Nullable Animator getUpdatedAnimator(WeaponEvent event) {
        if (!isActive || event.getHand() == null || access.findAnimation(event.getWeaponTitle()) == null)
            return null;
        Animator animator = getAnimator(event.getShooter());
        update(animator, animator.getHand(event.isMainHand()));
        removeUnused(animator);
        return animator;
    }

    /**
     * Returns the session of the weapon in the event, or null if the event is about a weapon that is not in
     * the hand (anymore).
     */
    private @Nullable HandSession getSession(WeaponEvent event, Hand hand) {
        if (hand.session == null || event.getHand() == null || event.getWeaponStack() == null)
            return null;
        return hand.session.accepts(access.getIdentity(event.getShooter(), event.getWeaponStack())) ? hand.session : null;
    }

    private void refreshLater(LivingEntity entity) {
        access.run(entity, () -> {
            if (isActive)
                refresh(entity, false);
        });
    }

    /**
     * @param areObserversStale Whether observers may see something that this class doesn't know about.
     */
    private void refresh(LivingEntity entity, boolean areObserversStale) {
        if (!entity.isValid())
            return;
        Animator animator = getAnimator(entity);
        for (Hand hand : List.of(animator.mainHand, animator.offHand)) {
            hand.isChanged = true;
            hand.areObserversStale |= areObserversStale;
            update(animator, hand);
        }
        if (!removeUnused(animator))
            wake(animator);
    }

    /**
     * Makes sure that the session belongs to the weapon that is in the hand right now.
     */
    private void update(Animator animator, Hand hand) {
        updateTick(animator);
        updateSession(animator, hand);
        if (hand.areObserversStale && (hand.session == null || hand.session.isIdle(animator.tick)))
            refreshObservers(animator, hand);
    }

    /**
     * Weapons can shoot before and after the task runs, but a flash has to be visible for a whole server tick.
     */
    private void updateTick(Animator animator) {
        int serverTick = access.currentTick();
        if (serverTick == animator.serverTick)
            return;

        // Folia regions have their own tick counters
        int elapsed = serverTick - animator.serverTick;
        animator.tick += elapsed > 0 && elapsed <= MAX_TICK_STEP ? elapsed : 1;
        animator.serverTick = serverTick;
    }

    private void updateSession(Animator animator, Hand hand) {
        LivingEntity entity = animator.entity;
        org.bukkit.inventory.ItemStack stack = getStack(entity, hand.isMainHand);
        Object identity = stack == null || stack.isEmpty() ? null : access.getIdentity(entity, stack);
        String title = identity == null ? null : access.getTitle(stack);
        int slot = getSlot(entity, hand.isMainHand);
        boolean isDropCancelled = hand.isDropCancelled;
        hand.isDropCancelled = false;

        HandSession session = hand.session;
        if (session != null && session.slot == slot && session.title.equals(title)) {
            if (isDropCancelled && !session.owns(identity)) {
                session.rebind(identity);
                hand.item = null;
                hand.isChanged = true;
            }
            if (session.owns(identity)) {
                if (hand.isChanged) {
                    hand.isChanged = false;
                    session.setParts(getParts(session.animation, stack), animator.tick);
                    session.setSupportHandHidden(isSupportHandHidden(entity, hand.isMainHand));
                    session.setActionOpen(isActionOpen(title, session.animation, stack), animator.tick);
                }
                return;
            }
        }

        close(animator, hand, true);
        WeaponAnimation animation = isActive ? access.findAnimation(title) : null;
        if (animation == null)
            return;

        hand.isChanged = false;
        hand.session = new HandSession(identity, title, animation, slot, getParts(animation, stack), isActionOpen(title, animation, stack),
            casings.isSimulated(animation.getCasing()), animator.tick);
        hand.session.setSupportHandHidden(isSupportHandHidden(entity, hand.isMainHand));
        views.set(entity.getEntityId(), hand.isMainHand, hand.session.getView());
        openObserverView(animator, hand);
        watchVR(animator);
    }

    /**
     * Aiming in VR has no events, so it has to be polled while nothing moves.
     */
    private void watchVR(Animator animator) {
        if (animator.vrTask != null || !(animator.entity instanceof Player player) || !access.isVR(player))
            return;
        animator.vrTask = access.runTimer(player, VR_POLL_TICKS, () -> {
            // The animation task already checks this in every tick
            if (animator.task == null && (isAimingChanged(animator, animator.mainHand) || isAimingChanged(animator, animator.offHand)))
                wake(animator);
        });
    }

    private boolean isAimingChanged(Animator animator, Hand hand) {
        return hand.session != null && access.isZooming(animator.entity, hand.isMainHand) != hand.session.getAim(animator.tick) > 0.5;
    }

    /**
     * Ejects the casing of a shot whose weapon is not in the hand anymore.
     */
    private void ejectLater(Shot shot) {
        access.run(shot.shooter(), () -> effects.casing(shot, Math.max(0.0, shot.ageMillis(access.nanoTime()) - Shot.CASING_DELAY_MILLIS)));
    }

    /**
     * @param isResend Whether to show the weapon without its animation to the owner. Observers see it the
     *                 next time that the hand is updated.
     */
    private void close(Animator animator, Hand hand, boolean isResend) {
        HandSession session = hand.session;
        if (session == null)
            return;

        hand.session = null;
        hand.item = null;
        List<Shot> unreleased = session.close();
        if (!isDisabling) // tasks are not allowed while disabling, and all casings are removed anyway
            unreleased.forEach(this::ejectLater);
        views.remove(animator.entity.getEntityId(), hand.isMainHand, session.getView());

        if (hand.observerView != null) {
            ObserverBackend.View view = hand.observerView;
            hand.observerView = null;
            try {
                view.close();
            } catch (Exception | LinkageError ex) {
                logBackendError(ex);
            }
        }

        HandView lastView = session.getView();
        boolean isPlain = lastView.frame().equals(ChannelFrame.IDLE) && !lastView.deviceOn();
        if (!isPlain || !session.hiddenTo.isEmpty())
            hand.areObserversStale = true;
        session.hiddenTo.clear();

        // The server doesn't send the old slot, since nothing has changed there
        if (isResend && !isPlain && animator.entity instanceof Player player) {
            org.bukkit.inventory.ItemStack stack = player.getInventory().getItem(session.slot);
            if (stack != null && !stack.isEmpty() && session.title.equals(access.getTitle(stack)))
                sendOwner(player, session.slot, access.convert(stack), null);
        }
    }

    private void closeAll(Animator animator, boolean isResend) {
        close(animator, animator.mainHand, isResend);
        close(animator, animator.offHand, isResend);
        cancelTask(animator);
        cancelVRTask(animator);
    }

    private void remove(Entity entity, boolean isResend) {
        Animator animator = animators.get(entity.getUniqueId());
        if (animator == null || animator.entity != entity)
            return;
        closeAll(animator, isResend);
        animators.remove(entity.getUniqueId(), animator);
    }

    private boolean removeUnused(Animator animator) {
        if (animator.mainHand.session != null || animator.offHand.session != null)
            return false;
        cancelTask(animator);
        cancelVRTask(animator);
        animators.remove(animator.entity.getUniqueId(), animator);
        return true;
    }

    private void wake(Animator animator) {
        if (animator.task == null)
            animator.task = access.runTimer(animator.entity, 1L, () -> tick(animator));
    }

    private static void cancelTask(Animator animator) {
        if (animator.task != null) {
            animator.task.cancel();
            animator.task = null;
        }
    }

    private static void cancelVRTask(Animator animator) {
        if (animator.vrTask != null) {
            animator.vrTask.cancel();
            animator.vrTask = null;
        }
    }

    private void tick(Animator animator) {
        if (!animator.entity.isValid()) {
            remove(animator.entity, false);
            return;
        }

        updateTick(animator);
        boolean isIdle = tick(animator, animator.mainHand);
        isIdle &= tick(animator, animator.offHand);
        if (!removeUnused(animator) && isIdle)
            cancelTask(animator);
    }

    /**
     * @return true if nothing will change until the next event.
     */
    private boolean tick(Animator animator, Hand hand) {
        update(animator, hand);
        HandSession session = hand.session;
        if (session == null)
            return true;

        if (session.needsCompletion() || session.needsActionState(animator.tick)) {
            org.bukkit.inventory.ItemStack stack = getStack(animator.entity, hand.isMainHand);
            boolean isOpen = stack != null && isActionOpen(session.title, session.animation, stack);
            if (session.needsCompletion())
                session.completeReload(isOpen, animator.tick);
            else
                session.setActionOpen(isOpen, animator.tick);
        }
        session.setAiming(access.isZooming(animator.entity, hand.isMainHand), animator.tick);
        session.playEffects(effects, animator.entity, animator.tick, access.nanoTime());
        if (session.isClosed())
            return false;
        render(animator, hand);
        if (hand.areObserversStale && session.isIdle(animator.tick))
            refreshObservers(animator, hand);

        DeviceType device = session.isDeviceOn() ? session.getParts().device() : null;
        if (device != null && animator.tick % DEVICE_TICKS == 0)
            effects.device(device, animator.entity, session.animation, isLeftArm(animator.entity, hand.isMainHand),
                isArmRaised(animator.entity, hand.isMainHand, session.title));
        return session.isIdle(animator.tick) && !session.isFlashHeld() && device == null;
    }

    // ----- Rendering -----

    private void render(Animator animator, Hand hand) {
        HandSession session = hand.session;
        if (session.updateView(animator.tick, access.nanoTime()))
            sendFrame(animator, hand);
        showObserverView(animator, hand);
    }

    private void sendFrame(Animator animator, Hand hand) {
        HandSession session = hand.session;

        // Set this first, so anything the server sends from now on looks the same
        HandView view = session.getView();
        views.set(animator.entity.getEntityId(), hand.isMainHand, view);

        if (animator.entity instanceof Player player)
            sendOwner(player, session.slot, getItem(animator, hand), view);
        sendObservers(animator, hand, session.isIdle(animator.tick));
    }

    private ItemStack getItem(Animator animator, Hand hand) {
        if (hand.item == null) {
            org.bukkit.inventory.ItemStack stack = getStack(animator.entity, hand.isMainHand);
            hand.item = stack == null || stack.isEmpty() ? ItemStack.EMPTY : access.convert(stack);
        }
        return hand.item;
    }

    private void sendOwner(Player player, int slot, ItemStack item, @Nullable HandView view) {
        User user = access.getFrameUser(player);
        if (user == null)
            return;

        // This packet has no window or state id, so it is also right while another inventory is open, and
        // it doesn't make the server think that the client is out of sync
        user.sendPacketSilently(new WrapperPlayServerSetPlayerInventory(slot, visuals.decorate(item, view, true)));
    }

    private void refreshObservers(Animator animator, Hand hand) {
        hand.areObserversStale = false;
        hand.item = null;
        sendObservers(animator, hand, true);
    }

    /**
     * @param isLastFrame Whether nothing is sent after this. Observers who are too far away for animations
     *                    still need it, since they may have seen an earlier frame.
     */
    private void sendObservers(Animator animator, Hand hand, boolean isLastFrame) {
        HandView view = hand.session == null ? null : hand.session.getView();
        ItemConsumable.Animation armPose = view == null ? null : sender.getArmPose(animator.entity.getEntityId(), hand.isMainHand, view.title());
        boolean isPoseChanged = armPose != hand.armPose;
        hand.armPose = armPose;

        ItemStack visual = null;
        for (Player viewer : animator.entity.getTrackedBy()) {
            if (viewer == animator.entity)
                continue;
            boolean isHidden = view != null && view.hiddenTo().contains(viewer.getUniqueId());
            if (isHidden && !isLastFrame && !isPoseChanged)
                continue; // only the pose of the arm is visible
            if (!isLastFrame && view != null && !ShotEffects.isInRange(viewer, animator.entity.getLocation(), view.animation().getViewDistance())) {
                hand.areObserversStale = true;
                continue;
            }
            User user = access.getFrameUser(viewer);
            if (user == null)
                continue;
            if (visual == null)
                visual = visuals.decorate(getItem(animator, hand), view, false);
            sender.sendHand(user, animator.entity.getEntityId(), hand.isMainHand, visual, isHidden);
        }
    }

    // ----- Observer backend -----

    private void openObserverView(Animator animator, Hand hand) {
        if (observerBackend == null)
            return;

        HandSession session = hand.session;
        LivingEntity shooter = animator.entity;
        ObserverBackend.HeldItem heldItem = new ObserverBackend.HeldItem() {
            @Override
            public void hide(@NotNull Player viewer) {
                if (session.hiddenTo.add(viewer.getUniqueId()))
                    showHand(viewer);
            }

            @Override
            public void restore(@NotNull Player viewer) {
                if (session.hiddenTo.remove(viewer.getUniqueId()))
                    showHand(viewer);
            }

            private void showHand(Player viewer) {
                if (session.isClosed())
                    return;
                // The item has to be read on the thread of the shooter
                access.run(shooter, () -> {
                    User user = access.getFrameUser(viewer);
                    if (user != null && !session.isClosed())
                        sender.sendHand(user, shooter.getEntityId(), hand.isMainHand, visuals.decorate(getItem(animator, hand), session.getView(), false),
                            session.hiddenTo.contains(viewer.getUniqueId()));
                });
            }
        };

        try {
            hand.observerFrame = null;
            hand.observerView = observerBackend.open(new ObserverBackend.Context(shooter, session.title, hand.isMainHand,
                isLeftArm(shooter, hand.isMainHand), heldItem, session.animation.getCompat()));
        } catch (Exception | LinkageError ex) {
            logBackendError(ex);
        }

        if (hand.observerView != null) {
            if (session.updateView(animator.tick, access.nanoTime()))
                sendFrame(animator, hand);
            showObserverView(animator, hand);
        }
    }

    private void showObserverView(Animator animator, Hand hand) {
        if (hand.observerView == null)
            return;

        // Models can show smaller steps than the held item, so they have more frames
        ObserverBackend.Frame frame = hand.session.createFrame(sender.getArmPose(animator.entity.getEntityId(), hand.isMainHand, hand.session.title), animator.tick);
        if (frame.equals(hand.observerFrame))
            return;
        hand.observerFrame = frame;
        try {
            hand.observerView.show(frame);
        } catch (Exception | LinkageError ex) {
            logBackendError(ex);

            // Use the held item from now on
            ObserverBackend.View view = hand.observerView;
            hand.observerView = null;
            try {
                view.close();
            } catch (Exception | LinkageError ex2) {
                logBackendError(ex2);
            }
            hand.session.hiddenTo.clear();
            sendObservers(animator, hand, true);
        }
    }

    private static void logBackendError(Throwable ex) {
        WeaponMechanicsCosmetics.getInstance().getDebugger().warning("The support for model plugins caused an error", ex);
    }

    // ----- Reading the entity -----

    private static @Nullable org.bukkit.inventory.ItemStack getStack(LivingEntity entity, boolean isMainHand) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null)
            return null;
        return isMainHand ? equipment.getItemInMainHand() : equipment.getItemInOffHand();
    }

    private static int getSlot(LivingEntity entity, boolean isMainHand) {
        if (!(entity instanceof Player player))
            return -1;
        return isMainHand ? player.getInventory().getHeldItemSlot() : HandView.OFF_HAND_SLOT;
    }

    private WeaponParts getParts(WeaponAnimation animation, @Nullable org.bukkit.inventory.ItemStack stack) {
        return WeaponParts.of(animation.getMap(), stack == null ? List.of() : access.getAttachments(stack));
    }

    /**
     * The model can have a second hand which helps to hold the weapon.
     */
    private static boolean isSupportHandHidden(LivingEntity entity, boolean isMainHand) {
        org.bukkit.inventory.ItemStack other = getStack(entity, !isMainHand);
        return !isMainHand || (other != null && !other.isEmpty());
    }

    /**
     * Whether the slide or bolt stays open while nothing else happens.
     */
    private boolean isActionOpen(String title, WeaponAnimation animation, org.bukkit.inventory.ItemStack stack) {
        if (!animation.getProfile().hasAction() || stack.isEmpty())
            return false;
        return (animation.getProfile().openOnEmpty() && access.isEmpty(stack)) || access.isFirearmOpen(title, stack);
    }

    private boolean isArmRaised(LivingEntity entity, boolean isMainHand, String title) {
        return sender.getArmPose(entity.getEntityId(), isMainHand, title) == ItemConsumable.Animation.BOW;
    }

    private static boolean isLeftArm(LivingEntity entity, boolean isMainHand) {
        boolean isLeftHanded = switch (entity) {
            case Player player -> player.getMainHand() == MainHand.LEFT;
            case Mob mob -> mob.isLeftHanded();
            default -> false;
        };
        return isLeftHanded == isMainHand;
    }
}

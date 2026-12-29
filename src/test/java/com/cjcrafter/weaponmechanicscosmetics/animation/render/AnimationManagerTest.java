/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.weaponmechanicscosmetics.animation.audio.FoleySound;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.DeviceType;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.EffectSink;
import com.cjcrafter.weaponmechanicscosmetics.animation.fx.Shot;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.FireProfile.Role;
import com.cjcrafter.weaponmechanicscosmetics.animation.profile.MotionSet;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemConsumable;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import io.netty.channel.embedded.EmbeddedChannel;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import me.deecaad.weaponmechanics.weapon.trigger.Trigger;
import me.deecaad.weaponmechanics.weapon.trigger.TriggerType;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponActionPhaseEvent;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponActionPhaseEvent.Cause;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponActionPhaseEvent.Phase;
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponDischargeEvent;
import me.deecaad.weaponmechanics.wrappers.EntityWrapper;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.MainHand;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Runs the events and tasks of a weapon on a simulated server.
 */
class AnimationManagerTest {

    private static final String PISTOL = "Pistol";
    private static final int SHOOTER = 7;
    private static final long TICK = 50_000_000L;

    private static final class Weapon {
        String title;
        Object handle = new Object();
        int ammo = 17;
        boolean isOpen;
        List<String> attachments = List.of();
    }

    private record HandPacket(ItemStack item, boolean isHidden) {
    }

    private static final class Server implements AnimationAccess, AnimationManager.EquipmentSender {
        final Map<org.bukkit.inventory.ItemStack, Weapon> weapons = new IdentityHashMap<>();
        final List<Runnable> tasks = new ArrayList<>();
        final Map<Task, Runnable> timers = new LinkedHashMap<>();
        final Map<Task, Long> periods = new IdentityHashMap<>();
        final Map<Player, User> users = new IdentityHashMap<>();
        final List<HandPacket> handPackets = new ArrayList<>();
        final Set<Entity> zooming = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        final List<Player> online = new ArrayList<>();
        WeaponAnimation animation;
        boolean isOwned = true;
        boolean isVR;
        boolean isDisabled;
        ItemConsumable.Animation armPose = ItemConsumable.Animation.BOW;
        int tick = 100;
        long nanoTime = 100 * TICK;

        /**
         * Starts the next tick.
         *
         * @param nanos The time since the last tick.
         */
        void tick(long nanos) {
            tick++;
            nanoTime += nanos;
            List<Runnable> now = List.copyOf(tasks);
            tasks.clear();
            now.forEach(Runnable::run);
            for (Map.Entry<Task, Runnable> timer : List.copyOf(timers.entrySet())) {
                if (timers.containsKey(timer.getKey()) && tick % periods.get(timer.getKey()) == 0)
                    timer.getValue().run();
            }
        }

        void ticks(int amount) {
            for (int i = 0; i < amount; i++)
                tick(TICK);
        }

        org.bukkit.inventory.ItemStack stack(Weapon weapon) {
            org.bukkit.inventory.ItemStack stack = mock(org.bukkit.inventory.ItemStack.class);
            when(stack.isEmpty()).thenReturn(weapon == null);
            if (weapon != null)
                weapons.put(stack, weapon);
            return stack;
        }

        @Override
        public int currentTick() {
            return tick;
        }

        @Override
        public long nanoTime() {
            return nanoTime;
        }

        @Override
        public @NotNull Collection<? extends Player> onlinePlayers() {
            return online;
        }

        @Override
        public boolean isOwnedByCurrentRegion(@NotNull Entity entity) {
            return isOwned;
        }

        @Override
        public void run(@NotNull Entity entity, @NotNull Runnable task) {
            if (isDisabled)
                throw new IllegalStateException("Plugin attempted to register task while disabled");
            tasks.add(task);
        }

        @Override
        public @NotNull Task runTimer(@NotNull Entity entity, long period, @NotNull Runnable task) {
            Task[] self = new Task[1];
            self[0] = () -> timers.remove(self[0]);
            timers.put(self[0], task);
            periods.put(self[0], period);
            return self[0];
        }

        @Override
        public @Nullable WeaponAnimation findAnimation(@Nullable String title) {
            return PISTOL.equals(title) ? animation : null;
        }

        @Override
        public @Nullable String getTitle(@NotNull org.bukkit.inventory.ItemStack stack) {
            Weapon weapon = weapons.get(stack);
            return weapon == null ? null : weapon.title;
        }

        @Override
        public @NotNull Collection<String> getAttachments(@NotNull org.bukkit.inventory.ItemStack stack) {
            return weapons.get(stack).attachments;
        }

        @Override
        public boolean isEmpty(@NotNull org.bukkit.inventory.ItemStack stack) {
            return weapons.get(stack).ammo == 0;
        }

        @Override
        public boolean isFirearmOpen(@NotNull String title, @NotNull org.bukkit.inventory.ItemStack stack) {
            return weapons.get(stack).isOpen;
        }

        @Override
        public @Nullable Object getIdentity(@NotNull LivingEntity entity, @NotNull org.bukkit.inventory.ItemStack stack) {
            // There are no real items in tests, but other entities don't need them
            return entity instanceof Player ? weapons.get(stack).handle : WeaponIdentity.of(entity, stack, getTitle(stack));
        }

        @Override
        public boolean isZooming(@NotNull LivingEntity entity, boolean isMainHand) {
            return isMainHand && zooming.contains(entity);
        }

        @Override
        public double getZoom(@NotNull LivingEntity entity, boolean isMainHand) {
            return 1.0;
        }

        @Override
        public boolean isVR(@NotNull Player player) {
            return isVR;
        }

        @Override
        public @NotNull ItemStack convert(@NotNull org.bukkit.inventory.ItemStack stack) {
            Weapon weapon = weapons.get(stack);
            return TestWeapons.createItem(weapon.title, weapon.ammo, weapon.attachments.toArray(String[]::new));
        }

        @Override
        public @Nullable User getFrameUser(@NotNull Player player) {
            return users.get(player);
        }

        @Override
        public void sendHand(@NotNull User viewer, int entityId, boolean isMainHand, @NotNull ItemStack item, boolean isHidden) {
            handPackets.add(new HandPacket(item, isHidden));
        }

        @Override
        public @NotNull ItemConsumable.Animation getArmPose(int entityId, boolean isMainHand, @NotNull String weaponTitle) {
            return armPose;
        }
    }

    private static final class Effects implements EffectSink {
        final List<Shot> shots = new ArrayList<>();
        final List<Long> casings = new ArrayList<>();
        final List<String> sounds = new ArrayList<>();
        int beams;

        @Override
        public void shot(@NotNull Shot shot) {
            shots.add(shot);
        }

        @Override
        public void casing(@NotNull Shot shot, double ageMillis) {
            assertTrue(ageMillis >= 0.0);
            casings.add(shot.snapshot().dischargeId());
        }

        @Override
        public void device(@NotNull DeviceType type, @NotNull LivingEntity shooter, @NotNull WeaponAnimation animation, boolean leftArm, boolean armRaised) {
            assertEquals(DeviceType.LASER, type);
            beams++;
        }

        @Override
        public void foley(@NotNull LivingEntity shooter, @NotNull FoleySound sound) {
            sounds.add(sound.cue());
        }
    }

    private final Server server = new Server();
    private final HandViews views = new HandViews();
    private final Effects effects = new Effects();
    private final AnimationManager manager = new AnimationManager(views, server, server);
    private final List<ItemStack> ownerItems = new ArrayList<>();
    private final Trigger deviceTrigger = mock(Trigger.class);
    private final World world = mock(World.class);

    private Player player;
    private PlayerInventory inventory;
    private Weapon weapon;
    private org.bukkit.inventory.ItemStack stack;

    @BeforeAll
    static void setupPackets() {
        TestWeapons.setupPacketEvents();
    }

    @AfterAll
    static void cleanup() {
        PacketEvents.setAPI(null);
    }

    @BeforeEach
    void setup() throws Exception {
        FireProfile profile = new FireProfile(true, 5, 4, 0, 1.0, 1.0, true, EnumSet.of(Role.SLIDE, Role.TRIGGER, Role.CASING, Role.MAGAZINE), Map.of(), null);
        when(deviceTrigger.check(any(), any(), any())).thenReturn(true);
        server.animation = TestWeapons.createAnimation(TestWeapons.loadMap(), MotionSet.load(TestWeapons.resource("pistol-motion.json")), profile,
            Map.of("mag_out", new FoleySound("mag_out", "test:mag_out", 1f, 1f, 0f, 12.0, 0)), deviceTrigger);

        player = createEntity(Player.class, SHOOTER);
        inventory = mock(PlayerInventory.class, withSettings().extraInterfaces(EntityEquipment.class)); // like CraftInventoryPlayer
        when(player.getInventory()).thenReturn(inventory);
        when(player.getEquipment()).thenReturn((EntityEquipment) inventory);
        when(player.getMainHand()).thenReturn(MainHand.RIGHT);
        when(inventory.getHeldItemSlot()).thenReturn(3);
        server.online.add(player);
        server.users.put(player, createUser(true));

        Player viewer = createEntity(Player.class, 8);
        when(viewer.getLocation()).thenReturn(new Location(world, 5, 64, 0));
        when(player.getTrackedBy()).thenReturn(Set.of(viewer));
        server.users.put(viewer, createUser(false));

        org.bukkit.inventory.ItemStack empty = server.stack(null);
        when(inventory.getItemInOffHand()).thenReturn(empty);
        weapon = new Weapon();
        weapon.title = PISTOL;
        hold(weapon);

        manager.start(true, effects);
        settle();
    }

    private <T extends LivingEntity> T createEntity(Class<T> type, int entityId) {
        T entity = mock(type);
        when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        when(entity.getEntityId()).thenReturn(entityId);
        when(entity.isValid()).thenReturn(true);
        when(entity.getWorld()).thenReturn(world);
        when(entity.getLocation()).thenAnswer(ignore -> new Location(world, 0, 64, 0));
        when(entity.getEyeLocation()).thenAnswer(ignore -> new Location(world, 0, 65.62, 0));
        when(entity.getTrackedBy()).thenReturn(Set.of());
        return entity;
    }

    private User createUser(boolean isOwner) {
        return new User(new EmbeddedChannel(), ConnectionState.PLAY, ClientVersion.V_26_3, new UserProfile(UUID.randomUUID(), "user")) {
            @Override
            public void sendPacketSilently(PacketWrapper<?> wrapper) {
                assertTrue(isOwner);
                ownerItems.add(((WrapperPlayServerSetPlayerInventory) wrapper).getStack());
            }
        };
    }

    private void hold(Weapon weapon) {
        stack = server.stack(weapon);
        when(inventory.getItemInMainHand()).thenReturn(stack);
        when(inventory.getItem(3)).thenReturn(stack);
    }

    /**
     * Waits until nothing moves.
     */
    private void settle() {
        server.ticks(60);
        assertEquals(0, server.timers.values().stream().filter(ignore -> !server.isVR).count(), "an idle weapon must not have a task");
        server.handPackets.clear();
        ownerItems.clear();
    }

    private HandView view() {
        return views.get(SHOOTER, true);
    }

    private long fire() {
        return fire(-1);
    }

    private long fire(int remainingAmmo) {
        WeaponDischargeEvent event = new WeaponDischargeEvent(PISTOL, stack, player, EquipmentSlot.HAND, 1, new Location(world, 0, 65, 0), remainingAmmo);
        manager.onDischarge(event);
        return event.getDischargeId();
    }

    private void phase(org.bukkit.inventory.ItemStack stack, Phase phase, int ticks, long sequence, int ammoPerReload) {
        manager.onPhase(new WeaponActionPhaseEvent(PISTOL, stack, player, EquipmentSlot.HAND, Cause.RELOAD, phase, ticks, sequence, 17, ammoPerReload));
    }

    private void changeSlot(int slot) {
        PlayerInventorySlotChangeEvent event = mock(PlayerInventorySlotChangeEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getSlot()).thenReturn(slot);
        manager.onSlotChange(event);
    }

    private void drop(boolean isCancelled) {
        Item item = mock(Item.class);
        when(item.getItemStack()).thenReturn(stack);
        PlayerDropItemEvent event = new PlayerDropItemEvent(player, item);
        event.setCancelled(isCancelled);
        manager.onDrop(event);
    }

    private void turnLaserOn() {
        weapon.attachments = List.of("Test_Laser");
        changeSlot(3);
        assertTrue(manager.tryUse(createWrapper(), PISTOL, stack, EquipmentSlot.HAND, TriggerType.DOUBLE_SNEAK, false, null));
        server.ticks(1);
        assertTrue(view().deviceOn());
    }

    private EntityWrapper createWrapper() {
        EntityWrapper wrapper = mock(EntityWrapper.class);
        when(wrapper.getEntity()).thenReturn(player);
        return wrapper;
    }

    @Test
    void cancelledDropContinuesTheSession() {
        turnLaserOn();
        org.bukkit.inventory.ItemStack oldStack = stack;
        phase(oldStack, Phase.OPEN, 4, 1, -1);
        server.ticks(4);

        // The server puts a copy back in the slot
        drop(true);
        Weapon before = new Weapon();
        before.title = PISTOL;
        before.handle = weapon.handle;
        server.weapons.put(oldStack, before);
        weapon.handle = new Object();
        hold(weapon);
        Object newHandle = weapon.handle;
        server.ticks(1);
        assertTrue(view().deviceOn(), "the light must stay on");

        // The tasks of the reload still use the old item
        phase(oldStack, Phase.RELOAD, 20, 1, -1);
        server.ticks(10);
        assertTrue(view().frame().body() > 0, "the reload must continue");

        // Dropping again keeps the first item as well
        drop(true);
        weapon.handle = new Object();
        assertNotSame(newHandle, weapon.handle);
        server.ticks(1);
        server.ticks(9);
        phase(oldStack, Phase.CLOSE, 8, 1, -1);
        server.ticks(2);
        assertTrue(view().deviceOn());
        assertFalse(server.timers.isEmpty());
        server.ticks(20);
        assertEquals(0, view().frame().body());
        assertEquals(List.of("mag_out"), effects.sounds, "once per reload");
    }

    @Test
    void replacedWeaponRestartsAfterACancelledDrop() {
        turnLaserOn();
        drop(true);
        server.ticks(1); // nothing was replaced, which uses up the exception

        weapon.handle = new Object();
        server.ticks(1);
        assertFalse(view().deviceOn(), "another weapon with the same title");
    }

    @Test
    void droppedWeaponIsNotContinued() {
        turnLaserOn();
        drop(false);
        weapon.handle = new Object();
        server.ticks(1);
        assertFalse(view().deviceOn());

        // Neither is a weapon in another slot
        manager.tryUse(createWrapper(), PISTOL, stack, EquipmentSlot.HAND, TriggerType.DOUBLE_SNEAK, false, null);
        server.ticks(1);
        assertTrue(view().deviceOn());
        drop(true);
        weapon.handle = new Object();
        when(inventory.getHeldItemSlot()).thenReturn(4);
        server.ticks(1);
        assertFalse(view().deviceOn());
    }

    @Test
    void flashIsVisibleForAtLeast40Millis() {
        // Shots from packets happen between ticks, in this case 5 ms before the next one
        server.nanoTime += 45_000_000L;
        fire();
        assertEquals(1, ownerItems.size(), "must not wait for a tick");
        assertTrue(view().frame().flash() > 0);
        assertEquals(1, effects.shots.size());

        server.tick(5_000_000L);
        assertTrue(view().frame().flash() > 0, "only visible for 5 ms");

        server.tick(TICK);
        assertEquals(0, view().frame().flash());
        settle();
        assertEquals(1, effects.shots.size());
    }

    @Test
    void onlyTheFlashWaits() {
        for (long millis : new long[]{1, 5, 10, 20, 30, 39, 40, 45, 50}) {
            String message = millis + " ms before the tick";
            effects.casings.clear();
            server.zooming.clear();
            settle();

            server.nanoTime += TICK - millis * 1_000_000L;
            long id = fire();
            assertEquals(List.of(), effects.casings, message);
            assertEquals(0, view().frame().slide(), message);
            assertTrue(view().frame().flash() > 0, message);

            server.tick(millis * 1_000_000L);
            assertEquals(List.of(id), effects.casings, message);
            assertTrue(view().frame().slide() > 0, message);
            assertEquals(millis < 40, view().frame().flash() > 0, message);

            server.tick(TICK);
            assertEquals(0, view().frame().flash(), message);
            assertEquals(List.of(id), effects.casings, message);
        }
    }

    @Test
    void foleyDoesNotWaitForTheFlash() {
        server.nanoTime += 45_000_000L;
        fire();
        phase(stack, Phase.RELOAD, 1, 2, -1);
        server.tick(5_000_000L);
        assertEquals(List.of("mag_out"), effects.sounds, "the reload takes 1 tick, so its sound is due now");
    }

    private List<Boolean> lastRounds() {
        return effects.shots.stream().map(shot -> shot.snapshot().empty()).toList();
    }

    @Test
    void onlyTheLastOfSeveralShotsInATickIsTheLastRound() {
        // The ammo of both shots is already gone when the first event is called
        weapon.ammo = 0;
        fire(1);
        fire(0);
        assertEquals(List.of(false, true), lastRounds());
        settle();
        assertTrue(view().frame().slide() > 0, "stays open");
        assertEquals(2, effects.casings.size());
    }

    @Test
    void unknownAmmoUsesTheItem() {
        fire(-1);
        weapon.ammo = 0;
        fire(-1);

        // The event knows it better than the item
        fire(3);
        weapon.ammo = 17;
        fire(0);
        assertEquals(List.of(false, true, false, true), lastRounds());
    }

    @Test
    void automaticFireNeverStalls() {
        // A shot in every tick, always right before the next one
        for (int i = 0; i < 10; i++) {
            server.nanoTime += 45_000_000L;
            fire();
            assertTrue(view().frame().flash() > 0);
            server.tick(5_000_000L);
        }
        settle();
        assertEquals(10, effects.shots.size());
        assertEquals(10, effects.casings.size());
        assertEquals(0, view().frame().body());
    }

    @Test
    void otherEntitiesKeepTheirSession() {
        Zombie zombie = createEntity(Zombie.class, 20);
        EntityEquipment equipment = mock(EntityEquipment.class);
        when(zombie.getEquipment()).thenReturn(equipment);

        // Every call returns another copy, like CraftEntityEquipment
        Weapon held = new Weapon();
        held.title = PISTOL;
        when(equipment.getItemInMainHand()).thenAnswer(ignore -> server.stack(held));
        when(equipment.getItemInOffHand()).thenAnswer(ignore -> server.stack(null));

        manager.onDischarge(new WeaponDischargeEvent(PISTOL, server.stack(held), zombie, EquipmentSlot.HAND, 1, new Location(world, 0, 65, 0)));
        assertTrue(views.get(20, true).frame().flash() > 0, "events must match the held weapon");
        server.ticks(3);
        manager.onPhase(new WeaponActionPhaseEvent(PISTOL, server.stack(held), zombie, EquipmentSlot.HAND, Cause.RELOAD, Phase.RELOAD, 20, 5, 0, -1));
        server.ticks(10);
        assertTrue(views.get(20, true).frame().body() > 0, "updates must not restart the reload");

        held.title = "Other";
        server.ticks(1);
        assertNull(views.get(20, true));
    }

    @Test
    void mobsAreAnimatedWhenAnotherPluginLetsThemShoot() {
        Zombie zombie = createEntity(Zombie.class, 20);
        EntityEquipment equipment = mock(EntityEquipment.class);
        when(zombie.getEquipment()).thenReturn(equipment);
        Weapon held = new Weapon();
        held.title = PISTOL;
        when(equipment.getItemInMainHand()).thenAnswer(ignore -> server.stack(held));
        when(equipment.getItemInOffHand()).thenAnswer(ignore -> server.stack(null));

        // The API has neither an item nor a hand
        manager.onDischarge(new WeaponDischargeEvent(PISTOL, null, zombie, null, 1, new Location(world, 0, 65, 0)));
        assertTrue(views.get(20, true).frame().flash() > 0);
        assertEquals(1, effects.shots.size());
        server.ticks(20);
        assertEquals(1, effects.casings.size());

        // A weapon that the mob doesn't hold
        held.title = "Other";
        server.ticks(2);
        manager.onDischarge(new WeaponDischargeEvent(PISTOL, null, zombie, null, 1, new Location(world, 0, 65, 0)));
        assertNull(views.get(20, true));
        assertEquals(2, effects.shots.size());
    }

    @Test
    void reloadClosesSessionsOnTheirOwnRegion() {
        turnLaserOn();
        phase(stack, Phase.RELOAD, 100, 1, -1);
        server.ticks(20);
        HandView old = view();
        server.handPackets.clear();
        clearInvocations(player, inventory);

        // Another thread owns the player
        server.isOwned = false;
        manager.disable();
        assertSame(old, view());
        verifyNoInteractions(inventory);
        assertEquals(List.of(), server.handPackets);

        manager.start(true, effects);
        verifyNoInteractions(inventory);
        server.ticks(1);
        assertNotSame(old, view());
        assertEquals(0, view().frame().body());
        server.ticks(2);
        assertFalse(server.handPackets.isEmpty(), "observers still saw the old frame");
        assertEquals(floats(visual()), floats(server.handPackets.getLast().item()));
        server.ticks(60);
        assertEquals(0, server.timers.size());
    }

    private ItemStack visual() {
        return new VisualItems(server::findAnimation).decorate(server.convert(stack), view(), false);
    }

    private static List<Float> floats(ItemStack item) {
        return item.getComponent(com.github.retrooper.packetevents.protocol.component.ComponentTypes.CUSTOM_MODEL_DATA_LISTS)
            .map(data -> data.getFloats()).orElse(List.of());
    }

    @Test
    void disablingNeverStartsTasks() {
        server.isVR = true;
        weapon.handle = new Object();
        changeSlot(3);
        fire(); // the casing is still in the weapon
        server.isDisabled = true;
        manager.disable();
        assertEquals(0, server.timers.size());
        assertNull(view());
        assertEquals(List.of(), server.tasks);
    }

    @Test
    void hiddenViewersOnlyGetPoseChanges() {
        Player viewer = player.getTrackedBy().iterator().next();
        UUID id = viewer.getUniqueId();
        view().hiddenTo().add(id);
        phase(stack, Phase.RELOAD, 40, 1, -1);
        server.ticks(5);
        server.handPackets.clear();
        server.ticks(10);
        assertEquals(List.of(), server.handPackets);

        server.armPose = ItemConsumable.Animation.CROSSBOW;
        server.ticks(10);
        assertEquals(1, server.handPackets.size());
        assertTrue(server.handPackets.getFirst().isHidden());
    }

    @Test
    void observersAreRefreshedWhenAnimationsAreTurnedOff() {
        fire();
        server.ticks(1);
        manager.disable();
        assertNull(view());
        server.handPackets.clear();
        manager.start(false, effects);
        server.ticks(1);
        assertFalse(server.handPackets.isEmpty());
        assertEquals(List.of(), floats(server.handPackets.getLast().item()));
        assertEquals(0, server.timers.size());
    }

    @Test
    void actionChangeWaitsForTheEndOfTheMotion() {
        fire();
        server.ticks(1);
        weapon.isOpen = true;
        changeSlot(3);
        server.ticks(10);
        assertTrue(view().frame().slide() > 0, "the change was lost");

        // The state at the end of the motion counts, and not the one when it was changed
        fire();
        server.ticks(1);
        changeSlot(3);
        weapon.isOpen = false;
        settle();
        assertEquals(0, view().frame().slide());
    }

    @Test
    void aimingInVRHasNoEvents() {
        server.zooming.add(player);
        server.ticks(20);
        assertEquals(0, view().frame().body(), "other players don't need to be polled");
        server.zooming.clear();

        server.isVR = true;
        weapon.handle = new Object();
        changeSlot(3);
        server.ticks(40);
        assertEquals(1, server.timers.size());
        server.zooming.add(player);
        server.ticks(20);
        assertTrue(view().frame().body() > 0);
        server.zooming.clear();
        server.ticks(20);
        assertEquals(0, view().frame().body());
        assertEquals(1, server.timers.size(), "only the slow task is left");

        hold(null);
        changeSlot(3);
        assertEquals(0, server.timers.size());
    }

    @Test
    void casingsSurviveWhateverHappensToTheHand() {
        List<Long> ids = new ArrayList<>();

        // Another shot in the same tick
        ids.add(fire());
        ids.add(fire());
        settle();

        // A reload in the same tick
        ids.add(fire());
        phase(stack, Phase.OPEN, 4, 1, -1);
        server.ticks(4);
        phase(stack, Phase.CLOSE, 4, 1, -1);
        settle();

        // Aiming stops
        server.zooming.add(player);
        ids.add(fire());
        server.zooming.clear();
        settle();

        // Another hotbar slot
        ids.add(fire());
        manager.onHeld(new PlayerItemHeldEvent(player, 3, 4));
        assertNull(view());
        server.ticks(5);

        // Another weapon in the same slot
        ids.add(fire());
        Weapon other = new Weapon();
        other.title = "Other";
        hold(other);
        changeSlot(3);
        server.ticks(5);
        assertEquals(ids, effects.casings);
        assertEquals(ids, effects.shots.stream().map(shot -> shot.snapshot().dischargeId()).toList());
    }

    @Test
    void shotsWithoutAnItemOnlyHaveEffects() {
        WeaponDischargeEvent event = new WeaponDischargeEvent(PISTOL, null, player, null, 1, new Location(world, 0, 65, 0));
        manager.onDischarge(event);
        server.ticks(1);
        assertEquals(1, effects.shots.size());
        assertEquals(List.of(event.getDischargeId()), effects.casings);
        assertEquals(0, view().frame().flash());
        assertEquals(List.of(), ownerItems);
    }

    @Test
    void supportHandIsHiddenWhenTheOtherHandIsUsed() {
        assertFalse(view().hideSupportHand());
        Weapon second = new Weapon();
        second.title = PISTOL;
        org.bukkit.inventory.ItemStack offHand = server.stack(second);
        when(inventory.getItemInOffHand()).thenReturn(offHand);
        changeSlot(HandView.OFF_HAND_SLOT);
        server.ticks(2);
        assertTrue(view().hideSupportHand());
        assertTrue(views.get(SHOOTER, false).hideSupportHand());

        org.bukkit.inventory.ItemStack empty = server.stack(null);
        when(inventory.getItemInOffHand()).thenReturn(empty);
        changeSlot(HandView.OFF_HAND_SLOT);
        server.ticks(2);
        assertFalse(view().hideSupportHand());
        assertNull(views.get(SHOOTER, false));
    }

    @Test
    void unknownWeaponsAreIgnored() {
        Weapon legacy = new Weapon();
        legacy.title = "AK_47";
        hold(legacy);
        changeSlot(3);
        server.ticks(1);
        server.handPackets.clear();
        ownerItems.clear();
        manager.onDischarge(new WeaponDischargeEvent("AK_47", stack, player, EquipmentSlot.HAND, 1, new Location(world, 0, 65, 0)));
        manager.onPhase(new WeaponActionPhaseEvent("AK_47", stack, player, EquipmentSlot.HAND, Cause.RELOAD, Phase.RELOAD, 20, 1, 0, -1));
        server.ticks(5);
        assertNull(view());
        assertEquals(List.of(), effects.shots);
        assertEquals(List.of(), server.handPackets);
        assertEquals(List.of(), ownerItems);
        assertEquals(0, server.timers.size());
    }
}

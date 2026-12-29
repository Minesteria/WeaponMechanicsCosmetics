/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.render;

import com.cjcrafter.foliascheduler.TaskImplementation;
import com.cjcrafter.weaponmechanicscosmetics.WeaponMechanicsCosmetics;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import me.deecaad.weaponmechanics.WeaponMechanics;
import me.deecaad.weaponmechanics.utils.CustomTag;
import me.deecaad.weaponmechanics.weapon.firearm.FirearmAction;
import me.deecaad.weaponmechanics.weapon.firearm.FirearmState;
import me.deecaad.weaponmechanics.wrappers.EntityWrapper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Uses the running server.
 */
final class ServerAccess implements AnimationAccess {

    private static final String VIVECRAFT = "Vivecraft_Spigot_Extensions"; // same name as in WeaponMechanics

    private Plugin vivecraft;
    private Method getApi;
    private Method isVRPlayer;

    @Override
    public int currentTick() {
        return Bukkit.getCurrentTick();
    }

    @Override
    public long nanoTime() {
        return System.nanoTime();
    }

    @Override
    public @NotNull Collection<? extends Player> onlinePlayers() {
        return Bukkit.getOnlinePlayers();
    }

    @Override
    public boolean isOwnedByCurrentRegion(@NotNull Entity entity) {
        return WeaponMechanicsCosmetics.getInstance().getFoliaScheduler().isOwnedByCurrentRegion(entity);
    }

    @Override
    public void run(@NotNull Entity entity, @NotNull Runnable task) {
        WeaponMechanicsCosmetics.getInstance().getFoliaScheduler().entity(entity).run(task);
    }

    @Override
    public @NotNull Task runTimer(@NotNull Entity entity, long period, @NotNull Runnable task) {
        TaskImplementation<Void> timer = WeaponMechanicsCosmetics.getInstance().getFoliaScheduler().entity(entity).runAtFixedRate(task, period, period);
        return timer::cancel;
    }

    @Override
    public @Nullable WeaponAnimation findAnimation(@Nullable String title) {
        return WeaponAnimation.find(title);
    }

    @Override
    public @Nullable String getTitle(@NotNull org.bukkit.inventory.ItemStack stack) {
        return stack.isEmpty() ? null : CustomTag.WEAPON_TITLE.getString(stack);
    }

    @Override
    public @NotNull Collection<String> getAttachments(@NotNull org.bukkit.inventory.ItemStack stack) {
        String[] attachments = CustomTag.ATTACHMENTS.hasStringArray(stack) ? CustomTag.ATTACHMENTS.getStringArray(stack) : null;
        return attachments == null ? List.of() : Arrays.asList(attachments);
    }

    @Override
    public boolean isEmpty(@NotNull org.bukkit.inventory.ItemStack stack) {
        return CustomTag.AMMO_LEFT.hasInteger(stack) && CustomTag.AMMO_LEFT.getInteger(stack) == 0;
    }

    @Override
    public boolean isFirearmOpen(@NotNull String title, @NotNull org.bukkit.inventory.ItemStack stack) {
        FirearmAction action = WeaponMechanics.getInstance().getWeaponConfigurations().getObject(title + ".Firearm_Action", FirearmAction.class);
        return action != null && action.getState(stack) == FirearmState.OPEN;
    }

    @Override
    public @Nullable Object getIdentity(@NotNull LivingEntity entity, @NotNull org.bukkit.inventory.ItemStack stack) {
        return WeaponIdentity.of(entity, stack, getTitle(stack));
    }

    @Override
    public boolean isZooming(@NotNull LivingEntity entity, boolean isMainHand) {
        EntityWrapper wrapper = WeaponMechanics.getInstance().getEntityWrapper(entity, true);
        return wrapper != null && wrapper.getHandData(isMainHand).getZoomData().isZooming();
    }

    @Override
    public double getZoom(@NotNull LivingEntity entity, boolean isMainHand) {
        EntityWrapper wrapper = WeaponMechanics.getInstance().getEntityWrapper(entity, true);
        return wrapper == null ? 1.0 : Math.max(1.0, wrapper.getHandData(isMainHand).getZoomData().getZoomAmount());
    }

    /**
     * The API isn't published anywhere, so it is looked up in the plugin.
     */
    @Override
    public synchronized boolean isVR(@NotNull Player player) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(VIVECRAFT);
        if (plugin == null)
            return false;

        try {
            if (plugin != vivecraft) {
                vivecraft = plugin;
                isVRPlayer = null;
                Class<?> api = Class.forName("org.vivecraft.api.VRAPI", true, plugin.getClass().getClassLoader());
                getApi = api.getMethod("instance");
                isVRPlayer = api.getMethod("isVRPlayer", Player.class);
            }
            return isVRPlayer != null && (boolean) isVRPlayer.invoke(getApi.invoke(null), player);
        } catch (ReflectiveOperationException | LinkageError ex) {
            isVRPlayer = null;
            WeaponMechanicsCosmetics.getInstance().getDebugger().warning("Could not use the API of Vivecraft, so aiming in VR is not animated", ex);
            return false;
        }
    }

    @Override
    public @NotNull ItemStack convert(@NotNull org.bukkit.inventory.ItemStack stack) {
        return SpigotConversionUtil.fromBukkitItemStack(stack);
    }

    @Override
    public @Nullable User getFrameUser(@NotNull Player player) {
        // Older clients don't have item models, and would only see their hand bobbing
        User user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        return user != null && user.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_4) ? user : null;
    }
}

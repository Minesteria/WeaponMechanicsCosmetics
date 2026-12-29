/*
 * Copyright (c) 2022-2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics;

import com.cjcrafter.foliascheduler.TaskImplementation;
import com.cjcrafter.foliascheduler.util.ConstructorInvoker;
import com.cjcrafter.foliascheduler.util.ReflectionUtil;
import com.cjcrafter.weaponmechanicscosmetics.listeners.*;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.cjcrafter.weaponmechanicscosmetics.commands.SkinCommand;
import com.cjcrafter.weaponmechanicscosmetics.timer.TimerSpawner;
import me.deecaad.core.MechanicsPlugin;
import me.deecaad.core.file.*;
import me.deecaad.core.mechanics.Conditions;
import me.deecaad.core.mechanics.Mechanics;
import me.deecaad.core.mechanics.Targeters;
import me.deecaad.core.mechanics.conditions.Condition;
import me.deecaad.core.mechanics.defaultmechanics.Mechanic;
import me.deecaad.core.mechanics.targeters.Targeter;
import me.deecaad.core.utils.FileUtil;
import me.deecaad.weaponmechanics.WeaponMechanics;
import me.deecaad.weaponmechanics.weapon.WeaponHandler;
import me.deecaad.weaponmechanics.weapon.projectile.ProjectileSpawner;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.event.HandlerList;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.jar.JarFile;

public class WeaponMechanicsCosmetics extends MechanicsPlugin {

    private static WeaponMechanicsCosmetics INSTANCE;

    private @NotNull ClassLoader langLoader;

    private final WeaponMechanicsSerializerListener serializerListener = new WeaponMechanicsSerializerListener();
    private final CrossbowPacketListener poseListener = new CrossbowPacketListener();
    private PumpkinScopeOverlay pumpkinOverlay;
    private TimerSpawner timerSpawner;
    private PacketListenerCommon packetListener;
    private WeaponSkinListener skinListener;
    private ProjectileSpawner scriptedSpawner; // the spawner that already has our scripts
    private WeaponHandler triggerHandler; // the handler that already has our trigger listener

    public WeaponMechanicsCosmetics() {
        super(Style.style(NamedTextColor.GOLD), Style.style(NamedTextColor.GRAY), 15790);
    }

    @Override
    public void onLoad() {
        INSTANCE = this;

        try {
            JarSearcher searcher = new JarSearcher(new JarFile(getFile()));
            searcher.findAllSubclasses(Mechanic.class, getClassLoader(), SearchMode.ON_DEMAND)
                    .stream()
                    .map(ReflectionUtil::getConstructor)
                    .map(ConstructorInvoker::newInstance)
                    .forEach(Mechanics.REGISTRY::add);
            searcher.findAllSubclasses(Targeter.class, getClassLoader(), SearchMode.ON_DEMAND)
                    .stream()
                    .map(ReflectionUtil::getConstructor)
                    .map(ConstructorInvoker::newInstance)
                    .forEach(Targeters.REGISTRY::add);
            searcher.findAllSubclasses(Condition.class, getClassLoader(), SearchMode.ON_DEMAND)
                    .stream()
                    .map(ReflectionUtil::getConstructor)
                    .map(ConstructorInvoker::newInstance)
                    .forEach(Conditions.REGISTRY::add);

        } catch (IOException ex) {
            debugger.severe("Failed to load mechanics/targeters/conditions", ex);
        }

        super.onLoad();
    }

    @Override
    public void onEnable() {
        super.onEnable();

        File langFolder = new File(getDataFolder(), "lang");
        if (!langFolder.exists() || langFolder.listFiles() == null || langFolder.listFiles().length == 0) {
            FileUtil.copyResourcesTo(getClassLoader().getResource("WeaponMechanicsCosmetics/lang"), langFolder.toPath());
        }
        try {
            langLoader = new URLClassLoader(new URL[]{ langFolder.toURI().toURL() });
        } catch (MalformedURLException e) {
            debugger.severe("Error while loading Lang", e);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> handleCommands() {
        SkinCommand.register();
        return super.handleCommands();
    }

    @Override
    public @NotNull CompletableFuture<Void> handleListeners() {
        // Reloads can overlap, so make sure to never have 2 sets of listeners
        removeVisuals();
        HandlerList.unregisterAll(this);

        pumpkinOverlay = new PumpkinScopeOverlay();
        timerSpawner = new TimerSpawner();
        skinListener = new WeaponSkinListener();

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new DeathMessageListener(), this);
        pm.registerEvents(new ExplosionEffectSpawner(), this);
        pm.registerEvents(new HitMarkerSpawner(), this);
        pm.registerEvents(new MuzzleFlashSpawner(), this);
        pm.registerEvents(pumpkinOverlay, this);
        pm.registerEvents(timerSpawner, this);
        pm.registerEvents(serializerListener, this);
        pm.registerEvents(skinListener, this);
        pm.registerEvents(poseListener, this);
        poseListener.refreshShooters();
        pm.registerEvents(poseListener.getAnimations(), this);
        poseListener.getAnimations().enable();
        return super.handleListeners();
    }

    @Override
    public @NotNull CompletableFuture<Void> handlePacketListeners() {
        debugger.fine("Creating packet listeners");

        EventManager em = PacketEvents.getAPI().getEventManager();
        packetListener = em.registerListener(poseListener, PacketListenerPriority.NORMAL);
        return super.handlePacketListeners();
    }

    /**
     * Called when the plugin is disabled, and also by {@link #reload()}.
     */
    @Override
    public void onDisable() {
        // This has to happen first, since the tasks which would usually remove
        // these visuals are about to be cancelled.
        removeVisuals();
        super.onDisable();

        if (isEnabled()) {
            // WeaponMechanics may load its configs while we are still reloading,
            // in which case our serializers are still needed.
            getServer().getPluginManager().registerEvents(serializerListener, this);
        } else if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
            poseListener.getAnimations().restoreInventories();
        }
    }

    /**
     * Removes everything that clients would otherwise keep seeing.
     */
    private void removeVisuals() {
        if (pumpkinOverlay != null)
            pumpkinOverlay.removeAll();
        if (timerSpawner != null)
            timerSpawner.cancelAll();
        if (skinListener != null)
            skinListener.removeAllHands();
        poseListener.getAnimations().disable();
        TemporaryEntities.removeAll();
    }

    @Override
    public @NotNull CompletableFuture<Void> handlePermissions() {
        debugger.fine("Registering permissions");
        foliaScheduler.global().runDelayed(() -> {
            SkinCommand.registerPermissions("Skin");
            SkinCommand.registerPermissions("Hand");
            Bukkit.getPluginManager().getPermission("weaponmechanicscosmetics.commands.handskin").setDefault(PermissionDefault.TRUE);
            Bukkit.getPluginManager().getPermission("weaponmechanicscosmetics.commands.skin").setDefault(PermissionDefault.TRUE);
        }, 2L);

        return super.handlePermissions();
    }

    @Override
    public @NotNull CompletableFuture<TaskImplementation<Void>> reload() {
        return super.reload().thenCompose((ignore) -> {
            ProjectileSpawner spawner = WeaponMechanics.getInstance().getProjectileSpawner();
            // WeaponMechanics uses a new spawner after each reload. If only the
            // cosmetics were reloaded, then the spawner already has our scripts.
            if (spawner != scriptedSpawner) {
                scriptedSpawner = spawner;
                spawner.addScriptManager(new CosmeticsScriptManager(this));
            }

            WeaponHandler handler = WeaponMechanics.getInstance().getWeaponHandler();
            if (handler != triggerHandler) {
                triggerHandler = handler;
                handler.addTriggerListener(poseListener.getAnimations());
            }
            return CompletableFuture.completedFuture(null);
        });
    }

    public @NotNull String getLang(@NotNull String key) {
        Locale locale = Locale.forLanguageTag(configuration == null ? "en-US" : configuration.getString("Language", "en-US"));
        ResourceBundle lang = ResourceBundle.getBundle("Lang", locale, langLoader);

        try {
            return lang.getString(key);
        } catch (MissingResourceException ex) {
            debugger.fine("Missing key '" + key + "'", ex);
            debugger.warning("Found a missing language key '" + key + "' in 'Lang_" + locale + ".properties'");
            return "missing-lang-key";
        }
    }

    public void sendLang(@NotNull CommandSender sender, @NotNull String key) {
        sendLang(sender, key, Collections.emptyMap());
    }

    public void sendLang(@NotNull CommandSender sender, @NotNull String key, @NotNull Map<String, String> variables) {
        String msg = getLang(key);

        int startIndex = -1;

        StringBuilder temp = new StringBuilder(msg.length());
        for (int i = 0; i < msg.length(); i++) {
            char c = msg.charAt(i);
            if (c != '%') {
                if (startIndex == -1) temp.append(c);
                continue;
            }

            // Start tracking for substring
            if (startIndex == -1) {
                startIndex = i;
                continue;
            }

            // %% counts as escaped character
            if (i - startIndex == 1) {
                temp.append('%');
                continue;
            }

            String substring = msg.substring(startIndex + 1, i);
            temp.append(variables.get(substring));
            startIndex = -1;
        }

        Component component = MiniMessage.miniMessage().deserialize(temp.toString());
        sender.sendMessage(component);
    }

    public static WeaponMechanicsCosmetics getInstance() {
        return INSTANCE;
    }
}

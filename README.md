# WeaponMechanicsCosmetics
Copyright (c) 2026. All rights reserved.

## Requirements
Paper 26.3 or newer, Java 25, PacketEvents 2.15.1, and the Paper 26.3 builds of MechanicsCore and WeaponMechanics. Older
Minecraft versions need an older release of this plugin.

## Building
Run `./gradlew build` with JDK 25. To build against locally published providers, use
`-PmechanicsLocalRepo=<dir> -PmechanicsCoreVersion=<version> -PweaponMechanicsVersion=<version>`.


## Weapon animations
Weapons can have animated slides, magazines, triggers, aiming, reloading, muzzle flashes and casings. This is disabled by
default, and needs a resource pack that was made for it. Copy the options from
[animation-template.yml](src/main/resources/WeaponMechanicsCosmetics/animation-template.yml) to
`<Weapon>.Cosmetics.Animation`, put `runtime-map.json` and `motion.json` in `plugins/WeaponMechanicsCosmetics/gunpack/<Weapon>/`,
and use `/wm reload`. Weapons without this section, including `Cosmetics.Muzzle_Flash` and `Third_Person_Pose`, work like
before.

- Only copies of items inside of packets are changed. The current frame is stored in `minecraft:custom_model_data`: `floats[0]`
  stays reserved for skins, and the runtime map defines the other values. Real items never get extra data.
- Clients older than 1.21.4 (using ViaVersion) don't see the frames.
- Two weapons with the same title are told apart by the server's own item object. If another plugin replaces the held weapon
  by a copy, its animation restarts. Weapons of mobs are told apart by hand and title, since the server only gives out copies.
- When a file or option is invalid after a reload, the console explains it and the weapon keeps its previous animations.
- The report of each muzzle is played once per shot. Don't also put it in `Shoot.Mechanics`.
- Lights and lasers show a beam or dot that ends at the first block. They never light up the world.
- `Weapon_Animations.Reduced_Effects` in config.yml removes flashes, sparks and light beams for everybody.
- The `BOW` pose is recommended for models that were made for a raised arm. Effects follow that arm, including its pitch.
- The server doesn't know the FOV setting of players. Smoke, sparks and casings match the muzzle in first person for the FOV in
  `Weapon_Animations.Base_FOV` in config.yml, and are slightly off for other settings.
- Other plugins can show weapons to observers with something else than the held item by using `ObserverBackend`. The owner
  always sees the held item.

### ItemsAdder and ModelEngine (optional)
Neither plugin is needed. A pack-only gun (`item_model` `g19:sidearm`) works without this section.

```yaml
<Weapon>:
  Cosmetics:
    Third_Person_Pose:
      Default: "BOW"                         # needed for Model_Engine: BOW, SPYGLASS or TOOT_HORN
    Animation:
      Items_Adder_Template: "namespace:id"   # optional
      Model_Engine:
        Enabled: false                       # default
        Model: "blueprint_id"                # required when enabled
        Scale: 1.0                           # 1.0 = 16 Blockbench units per block
        Origin: "0 0 0"                      # the point of the blueprint at the held item
        Translation: "0 0 0"                 # third person translation of the item, in pixels, when the blueprint does not include it
        Parts:                               # <slot> <choice in the runtime map, or stock> <bone>
          - "optic G19_Red_Dot optic_red_dot"
          - "magazine stock mag_stock"
        Action:                              # <bone> <movement when the slide or bolt is open>
          - "slide 0 0 2"
        Hidden: []                           # bones which are never visible
```

`Items_Adder_Template` takes only the `item_model` of that ItemsAdder item and puts it on the visual copies. The real weapon,
its tags and its other components are not changed, and items are never turned into weapons. The item needs its own
`item_model`: `minecraft:` models are ignored, since they choose their texture with `floats[0]`, which is reserved for skins.
The model has to support the same `custom_model_data` channels to be animated. When the id is missing there is 1 warning and
the normal model is used. Ids are checked each time ItemsAdder has loaded. If `/iareload` changes the item model, weapons that
are already held may show the old one until they are updated or selected again.

`Model_Engine` shows a blueprint to observers instead of the held item. The shooter always sees the item, also in third person
(F5). The blueprint points at -z in Blockbench.
- It plays the clips of the runtime map by name (`fire_hip`, `reload_empty`, ...). The bones in `Action` follow the slide of the
  timeline instead of the clips, so a slide that is held open stays open.
- The bones without a parent follow the hand.
- Slots of `Parts`: optic, muzzle, rail, magazine, grip. A choice that does not exist is not reported, its bone just never shows.
  For a light or laser, the bones `<bone>_on` and `<bone>_off` show whether it is turned on.
- The model has no hitbox. A blueprint with hitbox bones is refused, so `Missing hitbox.` in the log of ModelEngine is expected.

Observers see the normal held item when the model can't be used: other poses, swimming, gliding, sleeping, riding, a different
player scale, mobs, viewers who declined the resource pack or spectate the shooter, and while ModelEngine generates its models.
The small idle movement of the arm is not included.

Pack build order: put the gun pack in `ItemsAdder/contents/<folder>/resourcepack/assets`, and set
`merge_other_plugins_resourcepacks_folders: ["ModelEngine/resource pack"]` in ItemsAdder. Run `/meg reload`, wait until
ModelEngine has finished generating, and then run `/iazip` once.

Tested on Paper 26.3 with ModelEngine 4.1.1: importing the G19 blueprint, and how bones move and turn. UNVERIFIED: how the model
looks in the hand and tilts during a reload, shooting through it, switching between item and model, Folia, and `Items_Adder_Template` with the real
ItemsAdder.


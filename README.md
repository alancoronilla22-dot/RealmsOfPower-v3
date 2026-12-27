# RealmsOfPower 3.0 — Legendary Combat
Target: Minecraft Java / Paper **1.21.11**, the actual PVP Land server version.
This is source code, not a compiled JAR. Java 17 bytecode and the legacy Paper 1.20.1 compile API are retained for compatibility with the existing plugin; the new equipment give component commands and resource pack specifically target 1.21.11. No Fabric or client mod needed.

## Build and install (GitHub + Gravel Host)
1. Back up the world, server, old JAR and plugins/RealmsOfPower/config.yml, including players, stats and tokens; keep the config folder on the server.
2. Extract this source ZIP. Create a fresh public GitHub repository named RealmsOfPower-v3 (public so Minecraft can fetch the pack; the source ZIP contains only defaults, not server player data). Upload the contents, preserving the folder structure. Check that build.gradle, settings.gradle, src/, resource-pack/ and .github/workflows/build.yml are at the root. If the web upload puts build.yml at the root, rename its path to .github/workflows/build.yml. Never upload the live config.
3. Commit. Open Actions → Build RealmsOfPower → latest run. Wait for a green check. If it fails, inspect the Build plugin step and send the first error lines, not only the exit code.
4. Download artifact RealmsOfPower-v3-1.21.11 and extract it. Find build/libs/RealmsOfPower-3.0.0.jar (only the JAR is a server plugin).
5. Stop the server. Remove or move the old RealmsOfPower JAR out of plugins/. Do not delete plugins/RealmsOfPower/ or its player config. Upload the new JAR directly in plugins/. Do not upload the build or resource-pack folders to plugins/.
6. Update only the existing resource-pack URL and sha1 fields in plugins/RealmsOfPower/config.yml, keeping players, stats, tokens and other settings. If you use the repository name above and your existing GitHub account, the values are:

```yaml
resource-pack:
  url: 'https://raw.githubusercontent.com/alancoronilla22-dot/RealmsOfPower-v3/main/resource-pack/RealmsOfPower-3.0-ResourcePack-1.21.11.zip'
  sha1: 'f71b1de7dddbf76dc38cee13671c0d3ec83edac0'
```

If your repository, branch or file path differs, copy the raw link to the actual ZIP instead. The SHA-1 above is for this exact pack. If the GitHub repo is private, the raw link will not work for standard joining players. You can alternatively keep the ZIP intact and place it in your local resourcepacks folder. Remove/disable the previous RealmsOfPower pack or old client mod to avoid visual conflicts. If you used the server.properties pack setting, avoid sending the old pack twice.
7. Save, start, reconnect with Server Resource Packs enabled, and check the console and /version RealmsOfPower. No token or reselect is needed just for the upgraded version: existing matching weapons refresh their lore and CustomModelData on join.
8. Test on a backup server first. All new attacks primarily target PvP opponents; vanilla armor mitigation remains. Region protection integrations, low-FPS performance, exact command compatibility, armor appearance, bows/tridents and actual game behavior need live testing. If any issue occurs, stop and restore the previous backed-up JAR/config and pack URL.

## Seven distinct kits
Damage values are maximum raw Bukkit health points before armor (2 points = 1 heart). Effects can miss, be blocked, or be reduced by PvP mechanics.
| Weapon | Active 1 | Active 2 | Ultimate |
|---|---|---|---|
| Inferno | Cinder Wave: travelling blade, 7 | Furnace Seal: delayed mark, 8 | Sunfall: falling core, 12 |
| Frostbite | Crystal Mine: proximity trap, 8 | Glacial Shell: Resistance II + absorption, 4s | Whiteout: 4s zone, 10 per opponent and slow |
| Void Reaper | Rift Rend: aimed slash, 9 | Echo Anchor: dash + five-second return | Eclipse: delayed cross slash, 13 |
| Stormbreaker | Arc Lance: first aimed foe, 9 | Static Relay: three pulses, max 2 hits of 5 per foe | Skyfork: three warning marks, 12 per opponent |
| Nature's Wrath | Thorn Whip: frontal sweep/push, 7 | Bloom: stationary healing, up to 8 HP for caster | Wildheart: regen, speed, up to 6 HP lifesteal on PvP hits |
| Celestial | Prism Guard: 65% reduction on next hostile hit during 5s | Radiant Counter: 7–12 based on blocked damage | Dawnbeam: delayed aimed light beam, 14 |
| Phantom Longbow | Astral Bolt: special arrow capped at 9 | Snare Arrow: slowing arrow capped at 6 | Starfall: four staggered arrows capped at 6 each |

Melee: right click, F (swap hands), sneak + right click.
Bow: ordinary right click draws arrows; F, sneak + right click, sneak + F.
Default active cooldowns 10s / 16s, ultimate 75s plus full charge; Mage shortens active cooldowns. At default charge-per-hit: 20, charge needs five successful eligible PvP hits. Special abilities do not fill the charge. The action bar above the hotbar shows ability names and readiness, or remaining seconds/charge. /abilities lists descriptions and /abilities hud toggles the display for the current session. Set ability-hud.enabled: false in config to disable for all. Set visuals.enabled: false to suppress ability particles/display models if needed; prefer leaving enabled for visible attack warnings. Sounds remain.
Temporary particle effects and display constructs only while abilities are used, no permanent world blocks, max 48 temporary display entities, capped area target counts. These are design limits, not measured FPS.

## Soulforged armor
Four original charcoal, violet, gold and cyan armor pieces. Inventory icons and visible worn textures use native item_model and equippable asset IDs (no OptiFine). Standard netherite material, durability and defense, no extra defense multiplier or set effects. Standard humanoid armor geometry rather than a new mesh.
As OP, with four empty inventory slots:
```
/rop admin armor YOUR_USERNAME
```
The command issues four native give commands; check you receive all four pieces and verify their appearance in inventory and F5. OP only; you decide how to distribute them. Ordinary armor death/drop/enchanting rules apply.

## Classes & switch tokens
Unchanged roles: Warrior, Assassin, Mage, Archer. /class info and /class skill.
Your original selected weapon and class stay locked. Admin grants:
```
/rop admin token YOUR_USERNAME weapon
/rop admin token YOUR_USERNAME class
```
Then /weapon change or /class change and confirm. One token is used for one successful change. First selections are free; cannot change during combat.
Keep existing players, stats, tokens, existing charge tuning and resource pack config. No bosses, levels, money or shop.

## Validation checklist
- Build green; plugin enable message in console, no old duplicate JAR.
- Existing player has original weapon, class, stats; old weapon receives new lore/model.
- Equip each weapon; see HUD and fire each ability on a second test player in PvP area. Check charge, cooldown, guard, recall, traps, bow drawing, protected zones and friendly fire.
- Armor give succeeds and all four worn textures/icons match; normal netherite durability.
- Confirm one-time token consumed once, cooldown applies, no switching in combat.
- Test with several participants; watch server TPS, client FPS and visual clutter.

# Evertool

Evertool is a player-bound tool for Hytale. Its blade separates into fragments and reassembles as a pickaxe, hatchet, or sword. Each form develops independently, so switching from a Mithril pickaxe to a Copper sword preserves both material tiers.

**Evertool 1.0.1** targets Hytale server 0.8.3.

## Playing with Evertool

Crouch and right-click to open the form wheel. Click a silhouette to switch forms, choose **Upgrades** to inspect the skill tree, or press Escape to cancel.

With the sword equipped, hold right-click while standing to block. Each tier uses the guard and stamina settings of its matching Hytale sword.

The server looks for an existing Evertool before granting a Crude pickaxe. If the personal inventory is full, delivery waits for space. The bound tool can move between personal slots. The plugin protects it against ordinary drops, death loss, and transfers into external containers.

## Progression

Confirmed actions advance the corresponding material counter. XP raises the form's level and awards upgrade points. Different ores award different amounts of XP, while each eligible block counts once toward its material threshold.

| Material | Pickaxe blocks | Hatchet logs | Sword kills |
| --- | ---: | ---: | ---: |
| Crude | 0 | 0 | 0 |
| Copper | 50 | 30 | 10 |
| Iron | 100 | 50 | 30 |
| Thorium | 200 | 120 | 80 |
| Adamantite | 800 | 200 | 150 |
| Mithril | 1,500 | 500 | 350 |

Counters are cumulative. Levels continue beyond Mithril. A form switch takes one second. A material upgrade takes four seconds and keeps the current shape.

## Skills

| Form | Special abilities |
| --- | --- |
| Pickaxe | Magnetism and Vein Miner |
| Hatchet | Auto-Replant and Magnetism |
| Sword | Ignite, Holy Swing, Poison, and Magnetism |

The tree also covers block power, sword damage and primary attack speed, Overheat, Fortune, and critical hits. Players can switch learned abilities on or off without spending another point. Auto-Replant clears roots, fills the holes with soil, and plants a matching sapling without consuming one. Holy Swing targets undead and Void creatures.

Each Fortune rank adds 5 percentage points to the extra drop chance. Felled logs and extra wood from Fortune both count toward hatchet XP and tiers. Magnetism collects eligible drops within 10 blocks.

## Rights

Copyright Â© 2026 Pedro Henrique Bezerra Milhomem. All rights reserved. See [LICENSE](LICENSE). Evertool is an independent project. Hytale and its associated materials belong to their respective owners.

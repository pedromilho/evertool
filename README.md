# Evertool

Evertool is a player-bound tool for Hytale. Its blade separates into fragments and reassembles as a pickaxe, hatchet, or sword. Each form develops independently, so switching from a Mithril pickaxe to a Copper sword preserves both material tiers.

**Preview 0.9.3** targets Hytale server 0.8.3.

## Playing with Evertool

Hold the right mouse button to open the form wheel. Click a silhouette to switch forms, choose **Upgrades** to inspect the skill tree, or press Escape to cancel.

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
| Sword | Ignite, Holy Swing, and Poison |

The tree also covers block power, sword damage and primary attack speed, Overheat, Fortune, and critical hits. Players can switch learned abilities on or off without spending another point. Auto-Replant requires a matching sapling. Holy Swing targets undead and Void creatures.

## Source and validation

The repository contains Java gameplay systems, original Blockbench projects and motion clips, resource generators, and server-side regression tests. The generators read material and interaction definitions from the local game assets. Hytale software and generated packs are excluded.

The server tests exercise progression, inventory transactions, skill purchases, and transition timing. Client rendering, network timing, and compatibility with other inventory mods still require in-game checks.

## Rights

Copyright © 2026 Pedro Henrique Bezerra Milhomem. All rights reserved. See [LICENSE](LICENSE). Evertool is an independent project. Hytale and its associated materials belong to their respective owners.

# Staged robot upgrade assets

These resources are organized for the upcoming robot upgrade implementation. This commit only stages the assets: it does not register upgrade items, replace the live robot renderer, or reference the staged model/textures from runtime code.

## Blockbench source

- `industrial_service_robot_vivos_upgrades.bbmodel`: new robot model with detachable upgrade groups.
- `upgrade_manifest.json`: group-to-parent/cube metadata for the 15 modeled upgrades.

The staged model contains 156 cubes, 47 groups and retains the eight existing animation clips.

## Robot color textures

All color variants are stored in `textures/entity/robot/`.

- `industrial_service_robot.png` is the default `light_blue` appearance.
- The suffixed files provide the other 15 dye colors: black, blue, brown, cyan, gray, green, light_gray, lime, magenta, orange, pink, purple, red, white and yellow.

## Upgrade item icons

The 15 `upgrade_*.png` icons are stored in `textures/item/` and are 16x16 RGBA textures.

## Staging rule

The original `Temporal_file` upload is kept untouched as the temporary source archive. Runtime code must use the organized resource paths above, never paths under `Temporal_file`.

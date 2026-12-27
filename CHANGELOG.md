# Changelog

## [1.4.0] - 2026-12-27

### Features

- new feature: added Minecraft 26.4.x support for 26.4 and 26.4.1
- new feature: added a Cannon Settings screen with EasyPlace controls, configurable placement and toggle keys, and Step mode

### Bugfixes

- bugfix: FTL target history saves and restores the selected trajectory for each slot
- bugfix: EasyPlace places observers in the planned direction, including when placing against note blocks
- bugfix: EasyPlace lets Minecraft connect rails and update neighboring rail shapes normally
- bugfix: Step mode hides redstone dust previews until the glass or observer beneath them is in place

## [1.3.0] - 2026-12-10

### Features

- new feature: added a glowing anchor marker with the same look across supported Minecraft versions
- new feature: EasyPlace accepts any full glass block for encoding, any full-cube block for the catcher, and all wool carpet colors

### Bugfixes

- bugfix: Auto Anchor verifies the cannon layout and rejects ambiguous matches
- bugfix: manual anchors save the exact coordinates, including Y=0 and below
- bugfix: EasyPlace keeps the selected slot when aiming between glass and observer previews
- bugfix: EasyPlace protects hotbar tools and fireworks and shows the correct missing material
- bugfix: EasyPlace prefers black stained glass for encoding and red stained glass for the catcher
- bugfix: Pick Block on the catcher preview selects red stained glass only
- bugfix: Step mode shows the observer above a note block after the note block has been placed
- bugfix: renamed the Pig Cannon time estimate to “Time to charge”

## [1.1.0] - 2026-11-23

- Hotfix: item duplication in singleplayer
- Moved return cannon generator from [Schematic Tiling](https://github.com/Selestor1462/Schematic-Tiling-javafied)
- Fix extra block placement when out of items in EasyPlace
- Add Russian translation

---

## [1.0.0] - 2026-11-22

### Added
- Initial release of Cannon Calculator for Minecraft 26.3, 26.2, 1.21.11, 1.21.10, and 1.21.
- FTL Pearl Cannon trajectory calculator and binary selector matrix projecting.
- Pig Cannon four-stage acceleration timings and true landing prediction.
- Integrated EasyPlace with observer and rail orientation support.
- In-world status HUD and Sequential Rails mode.

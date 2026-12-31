# Orbital Cannon Helper (OCH)

**Author:** wolfiekYT  
**Minecraft:** Java Edition 1.21.11  
**Mod loader:** Fabric  
**Environment:** Client-side

OCH is a client-side preparation assistant for Orbital Dog Cannon. Run `/och orbitaldogcannon` to open its control panel, choose a wolf count (1–100), and configure the activation key. Aim at the target block and press the key to begin.

Before activation, have enough wolf spawn eggs, bones, and wolf armor in your inventory. Keep the newly spawned wolves within normal server entity-interaction reach; you do not need to aim at each wolf individually. OCH sends ordinary client interactions and verifies the client-visible entity state between stages. The server remains authoritative: spawn limits, interaction cooldowns, inventory requirements, ownership rules, reach checks, and server latency can affect completion time and result.

The controller processes wolves in batches to avoid needlessly waiting for each individual wolf. A fast completion time is a target, not a guarantee across all servers.

## Build

Requires Java 21. The included Gradle Wrapper pins Gradle 9.2.1, so a separate Gradle installation is not required. On Windows run:

```powershell
.\gradlew.bat build
```

The remapped mod jar is created in `build/libs`.

## Mod Menu

OCH exposes a Mod Menu configuration screen when Mod Menu is installed. Mod Menu is an optional compile-time integration and is not bundled or required to run OCH.

# Orbital Cannon Helper (OCH)

**Author:** wolfiekYT  
**Minecraft:** Java Edition 1.21.11  
**Mod loader:** Fabric  
**Environment:** Client-side

OCH is a client-side preparation assistant for Orbital Dog Cannon. Run `/och orbitaldogcannon` to open its control panel, choose a wolf count (1–100), and configure the activation key. Aim at the target block and press the key to begin.

The controller uses ordinary client interactions and checks the client-visible entity state between stages. The server remains authoritative: spawn limits, interaction cooldowns, inventory requirements, ownership rules, and server latency can affect the actual completion time and result.

## Build

Requires Java 21. The included Gradle Wrapper pins Gradle 9.2.1. On Windows run:

```powershell
.\\gradlew.bat build
```

The remapped mod jar is created in `build/libs`.

## Mod Menu

OCH exposes a Mod Menu configuration screen when Mod Menu is installed. Mod Menu is an optional compile-time integration and is not bundled or required to run OCH.

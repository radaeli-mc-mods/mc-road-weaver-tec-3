# Multiloader validation record

Date: 2026-12-26. Plan: [plano-multiloader-multiversao.md](../plans/plano-multiloader-multiversao.md).
This is a development record, not a public release announcement.

Machine: Windows 11, one AMD GPU (`gfx1010:xnack-`) with FP64. EULA acceptance for the isolated test servers was
authorized by the user.

## Targets

| Minecraft | Loaders | Tectonic used in the tests |
|---|---|---|
| 1.20.1 | Forge, Fabric | 3.0.17 |
| 1.21.1 | NeoForge, Fabric | 3.0.28 |
| 26.1.2 | NeoForge, Fabric | 3.0.28 |
| 26.2 | NeoForge, Fabric | 3.0.28 |
| 26.3 | NeoForge, Fabric | 3.0.32 |

## What runs on each of the ten builds

1. `./gradlew ci-<loader>-<minecraft>`: build, unit tests and `tools/verify-jar.mjs` on the final JAR.
2. `node scripts/validate-terrain.mjs --target <minecraft>-<loader> --accept-eula`: eight dedicated server scenarios.
   Seven compare the GPU, the CPU and the generated chunks. `roads` generates real roads and looks for them in the world.
3. `node scripts/smoke-production.mjs --target <minecraft>-<loader> --accept-eula`: a real server with the final JAR,
   without Tectonic. It must save roads, log no errors and exit cleanly.

All ten builds passed the three steps. The GPU reported `OPENCL_ACCURATE` in the seven scenarios that measure it.

## Client

`runClient` with Tectonic and a temporary harness that opened the screens, called the game's own input handlers and took
screenshots, on both loaders of every version.

## Known limits

- NeoForge and Forge dedicated servers do not ship LWJGL, so they plan on the CPU. Fabric servers use the GPU, because
  the JAR brings LWJGL.
- In two random worlds (1.20.1 and 1.21.1) one GPU height differed from the CPU by one or two blocks. The session check
  noticed it and used the CPU. The cause was not investigated.
- The opt-in GPU unit tests (`ROADWEAVER_TEST_OPENCL_ACCURATE=true`) cannot load LWJGL in the NeoForge 1.21.1 test JVM.
  They pass on Fabric 1.21.1, and the validation server covers the GPU on NeoForge.

## Not tested

- Physical mouse and keyboard, other GPUs, Linux and macOS.
- A client connected to a separate dedicated server.
- Opening a world of an older Minecraft version after an upgrade.
- Optional integrations with Dynamic Trees, ReTerraForged, Oh The Trees You'll Grow and Touhou Little Maid.

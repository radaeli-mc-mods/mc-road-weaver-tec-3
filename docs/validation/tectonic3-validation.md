# Tectonic 3 — implementation and validation record

Date: 2026-11-01. Approved plan: [tectonic-v3-compatibility.md](../plans/tectonic-v3-compatibility.md).
This is a development record, not a public release announcement.

## Confirmed causes and changes

The original RoadWeaver 2.3.1 JAR was loaded in an isolated child classloader
inside the same NeoForge test server, sharing the exact Minecraft/Tectonic
RandomState and generator settings with the new implementation. Its compiler
rejects the final terrain graph at Tectonic's Invert node. Its CPU sampler
uses lava level -54 even when the live generator uses -118 (configured minY -128).

The fork translates Invert to the existing GPU operation, preserves both
ConfigNoise scale orders and output multiplier/offset, and reads the actual
generator fluid picker through platform-specific accessors. The GPU derives
and checks its fluid model against that picker before submission; unsupported
models and numerical mismatches fall back to CPU. CPU/GPU validation continues
to protect individual accurate programs.

Worldgen fingerprints now include the canonical effective Tectonic configuration,
mod version, adapter version, and dimension height. Fingerprints are scoped to
ServerLevel instances and removed on unload/shutdown. Derived terrain/map caches
use the new identity; old unversioned terrain tiles are not imported. Road and
chunk persistence formats are unchanged.

Additional changes: cancellation checks in CPU loops, per-stage timing logs,
administrator `/roadweaver diagnostics`, and a loading notice based on an actual
backend fallback instead of Tectonic's presence alone.

## Automated coverage

Reference environment: Java 21, Minecraft 1.21.1, NeoForge 21.1.80,
Tectonic 3.0.28, Apollib 1.1.6, Lithostitched 1.7.13; FP64 device `gfx1010:xnack-`.
No production saves or live instances were used. EULA acceptance for the isolated
test directories was explicitly authorized by the user.

- The common suite contains 122 tests: 115 passed, 7 environment-gated GPU tests
  were skipped. Real GPU coverage below was performed by the server harness.
- Real JAR reference tests cover Invert, ConfigNoise in both scale modes, and
  normalization of ConfigConstant/ConfigClamp. CPU cancellation is also tested.
- Seven dedicated-server scenarios passed: default, config change on a copy of
  the default world, increased ceiling to 640, minY -128, alternate erosion and
  continent scaling, ultrasmooth, and absence of Tectonic.
- Every scenario compares CPU/GPU values for all three heightmaps across four
  chunks (256 columns each). Coarse GPU batches are compared against CPU as well.
- Chunks with structure beardification are excluded from the pristine NOISE
  comparison; the remaining chunks are scanned block by block for all three
  height predicates. Counts are recorded in the results file.
- Each scenario generates or reopens a persisted artificial road and checks 24
  central paved columns. The config-change scenario requires that the existing
  road fingerprint be found after changing minY in a copy of the saved world.
- Accurate and coarse sample persistence are exercised. The changed configuration
  gets a different terrain-map namespace; existing road data is preserved.
- NeoForge and Fabric production builds passed, including sampling packaging
  checks and NeoForge LWJGL packaging validation. Neither artifact contains the
  validation harness or reference Tectonic classes. Documentation link checks,
  bilingual default/preset parity, and the VitePress build passed.

Detailed results: [tectonic3-results.json](tectonic3-results.json).
Replay logs and isolated worlds remain under `build/terrain-validation/` (ignored).
Small batches include compilation/JIT/native overhead; these measurements are not
a general throughput benchmark or a promise that GPU is faster at every batch size.

## Reproduce

Supply the reference JARs as local paths. The validation source directory is only
compiled with `-PterrainValidation=true`; it is excluded from normal artifacts.
The server harness exits after the saved-world lifecycle event and writes PASS/FAIL.

```powershell
./scripts/validate-tectonic.ps1 -TectonicJar <tectonic.jar> -ApollibJar <apollib.jar> -LithostitchedJar <lithostitched.jar> -BaselineRoadweaverJar <roadweaver-2.3.1.jar> -AcceptEula
./gradlew.bat :common:test :neoforge:build :fabric:build -PtectonicTestJar=<tectonic.jar>
```

Reference SHA-256:

| Artifact | SHA-256 |
|---|---|
| Tectonic 3.0.28 NeoForge 21.1 | `cf188c70e7dd94f6e3a81cef9fe99f1151f13217809f7576aaedb0c3e6547ae1` |
| RoadWeaver 2.3.1 NeoForge 1.21.1 | `9fbe16133279aee8ba86a9b9b25b6fd57c2ffe9d8148c18bf99e188c9e4e3901` |
| Apollib 1.1.6 NeoForge 21.1 | `04c80501091e16952e9a83c152b4ea5ebe6a26c3a3268f7e8706a8caa32959a0` |
| Fork NeoForge 2.3.2-1.21.1 | `04ed0761d97357429c4dc9ecf77ac6fdec0bb294edbf9307341b5f012e75e369` |
| Fork Fabric 2.3.2-1.21.1 | `537e5e5e5b519b7b6f10d60f19fa3e934446f64e5ef3e974cc58259ddee4da94` |

Tectonic's Modrinth version `n4iyW7aB` declares Lithostitched as a required
dependency. Apollib and its JSON5 library are nested in production artifacts;
the dev launch explicitly exposes JSON5 because Loom does not expose it transitively.

## Remaining practical checks

The isolated client reached resource/texture/shader initialization without a fatal
error. Computer Use timed out waiting for authorization to inspect its window, so
the world/map/settings screens were not visually verified. Broad play sessions,
bridge/tunnel appearance, and additional worldgen combinations such as C2ME and
Terralith are not claimed as validated. Fabric is build-checked only.

Player documentation is available in [English](../tectonic3.md) and
[Portuguese](../tectonic3.pt-BR.md), with full configuration defaults and preset
references synchronized to the documentation portal. No commit, tag, push or
external publication is part of this implementation.

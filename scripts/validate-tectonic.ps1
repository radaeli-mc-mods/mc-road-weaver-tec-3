param(
    [Parameter(Mandatory)][string]$TectonicJar,
    [Parameter(Mandatory)][string]$ApollibJar,
    [Parameter(Mandatory)][string]$LithostitchedJar,
    [string]$BaselineRoadweaverJar,
    [ValidateSet('all','default','config-change','increased-height','min-y','smoother','ultrasmooth','no-tectonic')][string]$Scenario = 'all',
    [switch]$AcceptEula
)
$ErrorActionPreference = 'Stop'
if (-not $AcceptEula) { throw 'Read https://aka.ms/MinecraftEULA and explicitly pass -AcceptEula for isolated test worlds.' }
$repoRoot = Split-Path -Parent $PSScriptRoot
$TectonicJar = (Resolve-Path -LiteralPath $TectonicJar).Path
$ApollibJar = (Resolve-Path -LiteralPath $ApollibJar).Path
$LithostitchedJar = (Resolve-Path -LiteralPath $LithostitchedJar).Path
$scenarios = if ($Scenario -eq 'all') { @('default','config-change','increased-height','min-y','smoother','ultrasmooth','no-tectonic') } else { @($Scenario) }
Push-Location $repoRoot
try {
    foreach ($name in $scenarios) {
        $runRoot = Join-Path $repoRoot "build/terrain-validation/$name"
        New-Item -ItemType Directory -Force "$runRoot/config/roadweaver" | Out-Null
        if ($name -eq 'config-change' -and -not (Test-Path -LiteralPath "$runRoot/world")) {
            $referenceWorld = Join-Path $repoRoot 'build/terrain-validation/default/world'
            if (-not (Test-Path -LiteralPath "$referenceWorld/level.dat")) { throw 'Run the default scenario before config-change.' }
            Copy-Item -LiteralPath $referenceWorld -Destination "$runRoot/world" -Recurse
        }
        Set-Content -LiteralPath "$runRoot/eula.txt" -Value 'eula=true' -Encoding utf8
        Set-Content -LiteralPath "$runRoot/server.properties" -Value @('online-mode=false','server-port=0','level-seed=104375236086877','view-distance=2','simulation-distance=2','max-tick-time=0','spawn-protection=0') -Encoding utf8
        Set-Content -LiteralPath "$runRoot/config/roadweaver/roadweaver.json" -Value '{"planning":{"initialPlanRadiusChunks":2,"dynamicPlanEnabled":false},"roadAppearance":{"roadsEnabled":false}}' -Encoding utf8
        $config = Get-Content 'neoforge/src/validation/resources/tectonic-default.json' -Raw | ConvertFrom-Json
        switch ($name) {
            'increased-height' { $config.global_terrain.max_y = 640 }
            'min-y' { $config.global_terrain.min_y = -128 }
            'config-change' { $config.global_terrain.min_y = -128 }
            'smoother' { $config.experimental.alternate_erosion_scaling = $true; $config.experimental.alternate_continents_scaling = $true }
            'ultrasmooth' { $config.global_terrain.ultrasmooth = $true }
        }
        $config | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath "$runRoot/config/tectonic.json" -Encoding utf8
        $gradleArgs = @(':neoforge:runServer','-PterrainValidation=true',"-PterrainScenario=$name",'--console=plain')
        if ($BaselineRoadweaverJar) { $gradleArgs += "-PbaselineRoadweaverJar=$((Resolve-Path -LiteralPath $BaselineRoadweaverJar).Path)" }
        if ($name -ne 'no-tectonic') { $gradleArgs += @("-PtectonicRuntimeJar=$TectonicJar", "-PapollibRuntimeJar=$ApollibJar", "-PlithostitchedRuntimeJar=$LithostitchedJar") }
        Write-Output "Validating $name; output: $runRoot/launch.log"
        & ./gradlew.bat @gradleArgs *> "$runRoot/launch.log"
        if ($LASTEXITCODE -ne 0) { throw "Validation failed: $runRoot/launch.log" }
        $report = Get-Content -LiteralPath "$runRoot/terrain-validation.txt" -Raw
        if ($report -notmatch '(?m)^PASS\s*$') { throw "Missing PASS report: $runRoot/terrain-validation.txt" }
        Write-Output "$name PASS"
    }
} finally {
    Pop-Location
}

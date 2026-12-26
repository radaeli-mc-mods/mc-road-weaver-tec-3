// Starts isolated dedicated servers and compares RoadWeaver's terrain sampling with the generated terrain.
// Usage: node scripts/validate-terrain.mjs --target 1.21.1-neoforge [--scenario default,roads|all] --accept-eula
import { cpSync, existsSync, mkdirSync, openSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const SCENARIOS = {
  'default': () => {},
  // Reopens the default world with other settings: old caches must not be used, saved roads must survive.
  'config-change': config => { config.global_terrain.min_y = -128; },
  'increased-height': config => { config.global_terrain.max_y = 640; },
  'min-y': config => { config.global_terrain.min_y = -128; },
  'smoother': config => {
    config.experimental.alternate_erosion_scaling = true;
    config.experimental.alternate_continents_scaling = true;
  },
  'ultrasmooth': config => { config.global_terrain.ultrasmooth = true; },
  'no-tectonic': null,
  // Uses the default RoadWeaver configuration: plans real structures and waits for real roads.
  'roads': () => {}
};

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const option = name => { const at = process.argv.indexOf(`--${name}`); return at < 0 ? undefined : process.argv[at + 1]; };
const target = option('target');
if (!target || !process.argv.includes('--accept-eula')) {
  console.error('Pass --target <minecraft>-<loader>, and --accept-eula after reading https://aka.ms/MinecraftEULA.');
  process.exit(2);
}
const [, minecraft, loader] = target.match(/^(.+)-(neoforge|forge|fabric)$/);
const requested = option('scenario') ?? 'all';
const scenarios = requested === 'all' ? Object.keys(SCENARIOS) : requested.split(',');
const java = readFileSync(join(root, 'targets', minecraft, 'gradle.properties'), 'utf8').match(/^java_version=(\d+)/m)[1];
// Gradle itself needs Java 17 or newer; the toolchain picks the JDK of the game.
// Gradle and Loom need Java 21 or newer. The game itself runs on the toolchain of the target.
const gradleJava = Math.max(21, Number(java));
const javaHome = process.env[`JAVA_HOME_${gradleJava}`] ?? process.env[`JAVA_HOME_${gradleJava}_X64`] ?? process.env.JAVA_HOME;
const base = join(root, 'build/terrain-validation', target);
let failed = false;

for (const name of scenarios) {
  const run = join(base, name);
  rmSync(join(run, 'world'), { recursive: true, force: true });
  rmSync(join(run, 'config'), { recursive: true, force: true });
  rmSync(join(run, 'terrain-validation.txt'), { force: true });
  mkdirSync(join(run, 'config/roadweaver'), { recursive: true });
  if (name === 'config-change') {
    if (!existsSync(join(base, 'default/world/level.dat'))) throw new Error('Run the default scenario before config-change.');
    cpSync(join(base, 'default/world'), join(run, 'world'), { recursive: true });
    writeFileSync(join(run, 'terrain-validation.txt'), 'reopened\n');
  }
  writeFileSync(join(run, 'eula.txt'), 'eula=true\n');
  writeFileSync(join(run, 'server.properties'), ['online-mode=false', 'server-port=0', 'level-seed=104375236086877',
    'view-distance=2', 'simulation-distance=2', 'max-tick-time=0', 'spawn-protection=0', ''].join('\n'));
  if (name !== 'roads') {
    writeFileSync(join(run, 'config/roadweaver/roadweaver.json'), JSON.stringify({
      planning: { initialPlanRadiusChunks: 2, dynamicPlanEnabled: false }, roadAppearance: { roadsEnabled: false }
    }));
  }
  if (SCENARIOS[name]) {
    const config = JSON.parse(readFileSync(join(root, 'shared/src/validation/resources/tectonic-default.json'), 'utf8'));
    SCENARIOS[name](config);
    writeFileSync(join(run, 'config/tectonic.json'), JSON.stringify(config, null, 2));
  }

  const log = join(run, 'launch.log');
  const output = openSync(log, 'w');
  const windows = process.platform === 'win32';
  const started = Date.now();
  const result = spawnSync(windows ? 'cmd.exe' : 'sh', [...(windows ? ['/d', '/c', '.\\gradlew.bat'] : ['./gradlew']),
    `:${loader}:runServer`, '-PterrainValidation=true', `-PterrainScenario=${name}`, '--console=plain'], {
    cwd: join(root, 'targets', minecraft), env: { ...process.env, JAVA_HOME: javaHome },
    stdio: ['ignore', output, output], timeout: 15 * 60_000
  });
  const reportFile = join(run, 'terrain-validation.txt');
  const report = existsSync(reportFile) ? readFileSync(reportFile, 'utf8') : '';
  const passed = result.status === 0 && /^PASS\s*$/m.test(report);
  console.log(`${target} ${name}: ${passed ? 'PASS' : 'FAIL'} (${Math.round((Date.now() - started) / 1000)}s)`);
  if (!passed) {
    failed = true;
    console.log(`  log: ${log}\n  ${report.trim().split('\n').at(-1)}`);
  }
}
process.exit(failed ? 1 : 0);

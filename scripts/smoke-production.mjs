// Starts a production server with the final JAR, waits for generated roads, and stops it.
// Usage: node scripts/smoke-production.mjs --target 1.21.1-neoforge --accept-eula
import { existsSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { spawn, spawnSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const target = process.argv[process.argv.indexOf('--target') + 1];
const match = target?.match(/^(.+)-(neoforge|forge|fabric)$/);
if (!match || !process.argv.includes('--accept-eula')) {
  console.error('Pass --target <minecraft>-<loader>, and --accept-eula after reading https://aka.ms/MinecraftEULA.');
  process.exit(2);
}
const [, minecraft, loader] = match;
const windows = process.platform === 'win32';
const server = join(root, 'build/production-server', target);

const prepared = spawnSync(windows ? 'cmd.exe' : 'sh', [...(windows ? ['/d', '/c', '.\\gradlew.bat'] : ['./gradlew']),
  `:${loader}:prepareProductionServer`, '-q', '--console=plain'], { cwd: join(root, 'targets', minecraft), encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 }); // the Forge installer prints over 1 MB
if (prepared.status !== 0) {
  console.error(`${prepared.stdout}\n${prepared.stderr}`);
  process.exit(1);
}

const java = readFileSync(join(root, 'targets', minecraft, 'gradle.properties'), 'utf8').match(/^java_version=(\d+)/m)[1];
const home = process.env[`JAVA_HOME_${java}`] ?? process.env[`JAVA_HOME_${java}_X64`];
if (!home) {
  console.error(`Set JAVA_HOME_${java}.`);
  process.exit(2);
}
for (const old of ['world', 'config', 'logs']) rmSync(join(server, old), { recursive: true, force: true });
writeFileSync(join(server, 'eula.txt'), 'eula=true\n');
writeFileSync(join(server, 'server.properties'), ['online-mode=false', 'server-port=0', 'level-seed=104375236086877',
  'view-distance=4', 'max-tick-time=0', ''].join('\n'));

function launchArguments() {
  if (loader === 'fabric') return ['-jar', 'fabric-server-launch.jar', 'nogui'];
  const base = loader === 'forge' ? 'libraries/net/minecraftforge/forge' : 'libraries/net/neoforged/neoforge';
  const version = readdirSync(join(server, base))[0];
  return [`@${base}/${version}/${windows ? 'win' : 'unix'}_args.txt`, 'nogui'];
}

const child = spawn(join(home, 'bin', windows ? 'java.exe' : 'java'), ['-Xmx2G', ...launchArguments()],
  { cwd: server, stdio: ['pipe', 'pipe', 'pipe'] });
let log = '';
let stopping = false;
const stop = () => { if (!stopping) { stopping = true; child.stdin.write('stop\n'); } };
const read = data => {
  const before = log.length;
  log += data;
  // Leave time for the planner, then ask the mod itself for its state.
  if (/Done \(/.test(log.slice(Math.max(0, before - 20)))) {
    setTimeout(() => child.stdin.write('roadweaver diagnostics\n'), 45_000);
    setTimeout(stop, 60_000);
  }
};
child.stdout.setEncoding('utf8').on('data', read);
child.stderr.setEncoding('utf8').on('data', read);
const timeout = setTimeout(() => child.kill(), 10 * 60_000);
child.on('close', code => {
  clearTimeout(timeout);
  writeFileSync(join(server, 'smoke.log'), log);
  // Each generated road is one file. 26.x keeps world data per dimension, so search the whole world folder.
  const world = join(server, 'world');
  const files = existsSync(world) ? readdirSync(world, { recursive: true }).map(file => file.replaceAll('\\', '/')) : [];
  const roads = files.filter(file => /roads\/minecraft_overworld\/roads\/[^/]+$/.test(file)).length;
  // NeoForge and Forge servers have no LWJGL, so falling back to the CPU is expected there.
  // Netty logs its missing Linux and macOS transports on Windows with or without this mod.
  const problems = log.split('\n').filter(line => !/org[\/.]lwjgl|shaded\.lwjgl|io\.netty\.channel\.(epoll|kqueue)\.Native/.test(line)).filter(line => /\/(ERROR|FATAL)\]|Mixin apply.*failed|NoClassDefFoundError|NoSuchMethodError|does not support these generation settings/.test(line));
  const passed = code === 0 && /Done \(/.test(log) && roads > 0 && problems.length === 0;
  console.log(`${target} production: ${passed ? 'PASS' : 'FAIL'} exit=${code} roads=${roads} errors=${problems.length}`);
  console.log(log.split('\n').filter(line => /roadweaver/i.test(line)).slice(-12).join('\n'));
  if (problems.length) console.log(problems.slice(0, 15).join('\n'));
  process.exit(passed ? 0 : 1);
});

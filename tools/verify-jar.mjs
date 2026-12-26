// Inspects a production JAR: name, metadata, bytecode level, mixins, bundled libraries, and leaked classes.
import { readFileSync } from 'node:fs';
import { basename } from 'node:path';
import { inflateRawSync } from 'node:zlib';

const args = Object.fromEntries(process.argv.slice(2).join('\0').split('--').filter(Boolean)
  .map(pair => pair.split('\0').filter(Boolean)));
const { jar, minecraft, loader, java, version } = args;
const problems = [];
const check = (condition, message) => { if (!condition) problems.push(message); };

/** Reads the central directory, so entries with data descriptors work too. */
function readZip(buffer) {
  let end = buffer.length - 22;
  while (end >= 0 && buffer.readUInt32LE(end) !== 0x06054b50) end--;
  if (end < 0) throw new Error('not a ZIP file');
  const entries = new Map();
  let at = buffer.readUInt32LE(end + 16);
  for (let i = buffer.readUInt16LE(end + 10); i > 0; i--) {
    const method = buffer.readUInt16LE(at + 10);
    const size = buffer.readUInt32LE(at + 20);
    const nameLength = buffer.readUInt16LE(at + 28);
    const local = buffer.readUInt32LE(at + 42);
    const name = buffer.toString('utf8', at + 46, at + 46 + nameLength);
    const read = () => {
      const start = local + 30 + buffer.readUInt16LE(local + 26) + buffer.readUInt16LE(local + 28);
      const data = buffer.subarray(start, start + size);
      return method === 0 ? data : inflateRawSync(data);
    };
    if (entries.has(name) && !name.endsWith('/')) problems.push(`duplicate entry ${name}`);
    entries.set(name, read);
    at += 46 + nameLength + buffer.readUInt16LE(at + 30) + buffer.readUInt16LE(at + 32);
  }
  return entries;
}

const entries = readZip(readFileSync(jar));
const names = [...entries.keys()];
const text = name => {
  check(entries.has(name), `missing ${name}`);
  return entries.has(name) ? entries.get(name)().toString('utf8') : '';
};
const json = name => { const value = text(name); return value ? JSON.parse(value) : {}; };

check(basename(jar) === `roadweaver-tec3-${version}+${minecraft}-${loader}.jar`, `unexpected file name ${basename(jar)}`);

// Metadata
const metadataFile = { fabric: 'fabric.mod.json', neoforge: 'META-INF/neoforge.mods.toml', forge: 'META-INF/mods.toml' }[loader];
const metadata = text(metadataFile);
check(!/\$\{/.test(metadata), 'metadata has an unexpanded placeholder');
check(metadata.includes(`${version}+${minecraft}`), 'metadata has the wrong mod version');
check(/"id":\s*"roadweaver"|modId\s*=\s*"roadweaver"/.test(metadata), 'metadata has the wrong mod id');
check(metadata.includes(minecraft), 'metadata does not name the Minecraft version');
for (const [other, file] of [['fabric', 'fabric.mod.json'], ['neoforge', 'META-INF/neoforge.mods.toml'], ['forge', 'META-INF/mods.toml']]) {
  if (other !== loader) check(!entries.has(file), `contains the metadata of ${other}`);
}
check(!/\$\{/.test(text('pack.mcmeta')), 'pack.mcmeta has an unexpanded placeholder');
check(entries.has('LICENSE_roadweaver') && entries.has('NOTICE_roadweaver'), 'license or notice is missing');

// Platform
const service = text('META-INF/services/net.shiroha233.roadweaver.platform.PlatformServices').trim();
check(entries.has(`${service.replaceAll('.', '/')}.class`), `platform service ${service} is missing`);

// Bytecode
const expectedMajor = 44 + Number(java);
for (const name of names.filter(n => n.endsWith('.class') && /^(net\/shiroha233|com\/radaeli)\//.test(n) && !n.includes('/shaded/'))) {
  const major = entries.get(name)().readUInt16BE(6);
  check(major === expectedMajor, `${name} has class version ${major}, expected ${expectedMajor}`);
}

// Mixins
const configs = names.filter(n => /^roadweaver[\w.]*mixins\.json$/.test(n));
check(configs.length >= 2, 'mixin configurations are missing');
for (const config of configs) {
  check(metadata.includes(config) || text('META-INF/MANIFEST.MF').replace(/\r?\n /g, '').includes(config), `${config} is not registered`);
  const { package: owner, mixins = [], client = [], refmap } = json(config);
  for (const mixin of [...mixins, ...client]) {
    check(entries.has(`${owner}.${mixin}`.replaceAll('.', '/') + '.class'), `${config} names the missing mixin ${mixin}`);
  }
  // Only these versions run with names that differ from the ones used in development.
  if (loader === 'forge' || (loader === 'fabric' && minecraft.startsWith('1.'))) {
    check(refmap && entries.has(refmap), `${config} has no reference map`);
  }
}

// Data folders were renamed in 1.21
const plural = minecraft.startsWith('1.20');
const structures = names.filter(n => n.startsWith(`data/roadweaver/${plural ? 'structures' : 'structure'}/`) && n.endsWith('.nbt'));
check(structures.length >= 20, `found only ${structures.length} structure templates`);
check(!names.some(n => n.startsWith(`data/roadweaver/${plural ? 'structure' : 'structures'}/`)), 'data folder of another Minecraft version');

// Bundled libraries
const nested = names.filter(n => /^META-INF\/(jars|jarjar)\/.*\.jar$/.test(n));
check(nested.some(n => n.includes('cloth-config')), 'Cloth Config is not bundled');
if (loader === 'fabric') {
  check(nested.some(n => n.includes('lwjgl-opencl')), 'the OpenCL binding is not bundled');
  check(names.some(n => n.endsWith('.so') && n.includes('lwjgl')), 'LWJGL natives are not bundled');
} else {
  check(entries.has('net/shiroha233/roadweaver/shaded/lwjgl/opencl/CL.class'), 'the OpenCL binding is not relocated into the JAR');
  check(!names.some(n => n.startsWith('org/lwjgl/') && n.endsWith('.class')), 'LWJGL classes leaked into their original package');
}
check(entries.has('assets/roadweaver/opencl/OpenCLCoarseHeightKernel.cl'), 'the OpenCL kernel is missing');

// Leaks
for (const prefix of ['dev/worldgen/tectonic/', 'dev/architectury/', 'com/radaeli/roadweaver/validation/', 'org/junit/']) {
  check(!names.some(n => n.startsWith(prefix)), `contains ${prefix}`);
}
check(!nested.some(n => n.includes('architectury')), 'bundles Architectury');
const otherLoader = loader === 'fabric' ? /platform\/(neo)?forge\// : /platform\/fabric\//;
check(!names.some(n => otherLoader.test(n)), 'contains the platform code of another loader');

if (problems.length) {
  console.error(`${basename(jar)}:\n  ${[...new Set(problems)].join('\n  ')}`);
  process.exit(1);
}
console.log(`${basename(jar)}: ${names.length} entries verified`);

// Keeps the source layers honest: no Minecraft in common, and no shared file that only the 1.x targets use.
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join, relative, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const problems = [];

function files(directory) {
  if (!existsSync(directory)) return [];
  return readdirSync(directory, { recursive: true, withFileTypes: true })
    .filter(entry => entry.isFile())
    .map(entry => relative(directory, join(entry.parentPath, entry.name)).replaceAll('\\', '/'));
}

for (const file of files(join(root, 'common/src'))) {
  const text = readFileSync(join(root, 'common/src', file), 'utf8');
  const match = text.match(/\b(net\.minecraft|com\.mojang|net\.fabricmc|net\.neoforged|net\.minecraftforge)\b/);
  if (match) problems.push(`common/src/${file} uses ${match[1]}`);
}

const base = new Map();
for (const layer of ['common', 'shared']) {
  for (const file of files(join(root, layer, 'src'))) {
    if (base.has(file)) problems.push(`${file} exists in both ${base.get(file)} and ${layer}`);
    base.set(file, layer);
  }
}

// The targets that end up with the shared copy of a file. A more specific layer may replace it for some targets, but a
// copy that only the 1.x line still uses belongs to targets/1.21.1, where 1.20.1 inherits it.
const users = new Map([...base.keys()].map(file => [file, new Set()]));
for (const minecraft of readdirSync(join(root, 'targets'))) {
  const parents = readFileSync(join(root, 'targets', minecraft, 'gradle.properties'), 'utf8')
    .match(/^source_parents=(.*)$/m)?.[1].split(',').map(parent => parent.trim()).filter(Boolean) ?? [];
  for (const loader of ['fabric', 'neoforge', 'forge']) {
    if (!existsSync(join(root, 'targets', minecraft, loader))) continue;
    const layers = [`targets/${minecraft}/${loader}`, `targets/${minecraft}`, ...parents.map(parent => parent.replace('{loader}', loader))];
    const replaced = new Set(layers.flatMap(layer => files(join(root, layer, 'src'))));
    for (const file of base.keys()) if (!replaced.has(file)) users.get(file).add(minecraft);
  }
}
for (const [file, targets] of users) {
  if (![...targets].some(target => !target.startsWith('1.'))) {
    problems.push(`${base.get(file)}/src/${file} is used by ${[...targets].join(', ') || 'no target'}; move it to targets/1.21.1/src`);
  }
}

if (problems.length) {
  console.error(problems.join('\n'));
  process.exit(1);
}
console.log('Source layers are consistent.');

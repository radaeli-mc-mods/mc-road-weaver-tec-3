// Keeps the source layers honest: no Minecraft in common, no shared class that a target replaces, no stale override.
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

for (const minecraft of readdirSync(join(root, 'targets'))) {
  for (const layer of ['', 'fabric', 'neoforge', 'forge']) {
    const name = join('targets', minecraft, layer).replaceAll('\\', '/');
    for (const file of files(join(root, name, 'src'))) {
      if (base.has(file)) {
        problems.push(`${name}/src/${file} replaces the ${base.get(file)} copy; move that copy to targets/1.21.1/src`);
      }
    }
  }
}

if (problems.length) {
  console.error(problems.join('\n'));
  process.exit(1);
}
console.log('Source layers are consistent.');

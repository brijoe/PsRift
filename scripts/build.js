import { build } from 'esbuild';
import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
const root = new URL('../', import.meta.url);
const output = new URL('ui/PsRift-交互稿-v1.html', root);
const bundled = await build({ entryPoints: [fileURLToPath(new URL('ui/src/app.js', root))], bundle: true, write: false, format: 'iife', target: 'es2020', charset: 'utf8', legalComments: 'none' });
const template = await readFile(new URL('ui/src/template.html', root), 'utf8');
const script = bundled.outputFiles[0].text.replace(/<\/script/gi, '<\\/script');
const html = template.replace('<!-- PSRIFT_APP -->', () => `<script>\n${script}</script>`);
if (process.argv.includes('--check')) {
  if (await readFile(output, 'utf8') !== html) throw new Error('Generated prototype is stale. Run npm run build.');
  console.log('Generated prototype matches source.');
} else {
  await writeFile(output, html);
  console.log('Built self-contained PsRift prototype (no server required).');
}

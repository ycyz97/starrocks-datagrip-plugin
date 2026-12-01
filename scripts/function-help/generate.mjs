import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import { normalize, escapeHtml, selectSection, renderMarkdown, isolateFunction, validatePage, catalogBody } from './lib.mjs';

const directory = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(directory, '../..');
const manifestFile = path.join(directory, 'sources.json');
const args = new Set(process.argv.slice(2));
const allowed = new Set(['--check', '--offline', '--update-lock', '--language=en', '--language=zh']);
for (const arg of args) if (!allowed.has(arg)) throw new Error(`Unknown option: ${arg}`);
if (args.has('--update-lock') && (args.has('--check') || args.has('--offline'))) {
  throw new Error('--update-lock requires network access and cannot be combined with --check or --offline');
}
const languages = ['en', 'zh'].filter(language => ![...args].some(arg => arg.startsWith('--language=')) || args.has(`--language=${language}`));
const manifest = JSON.parse(await fs.readFile(manifestFile, 'utf8'));
if (manifest.schemaVersion !== 1 || manifest.repository !== 'StarRocks/starrocks' || !/^[a-f0-9]{40}$/.test(manifest.revision)) {
  throw new Error('Expected schema version 1, the StarRocks repository and a pinned 40-character upstream commit');
}
const output = language => path.join(root, 'src/main/functionHelp', language === 'en' ? 'functions' : 'zh/functions');
const cache = path.join(root, 'build/function-help', manifest.revision);
const digest = text => createHash('sha256').update(normalize(text)).digest('hex');
const sourceUrl = source => `https://github.com/${manifest.repository}/blob/${manifest.revision}/${source}`;
const entries = Object.entries(manifest.functions);
const xml = await fs.readFile(path.join(root, 'src/main/resources/com/github/ycyz/starrocks/datagrip/dialect/functions.xml'), 'utf8');
const prototypes = new Map([...xml.matchAll(/<function\b[^>]*>([\s\S]*?)<\/function>/g)].map(match => [
  match[1].match(/<name>([^<]+)<\/name>/)[1].toLowerCase(),
  [...match[1].matchAll(/<prototype>([^<]+)<\/prototype>/g)].map(item => item[1].replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&amp;', '&'))
]));
for (const name of prototypes.keys()) if (!manifest.functions[name]) throw new Error(`Missing function mapping: ${name}`);
const sources = new Set();
for (const [name, translations] of entries) {
  if (!/^[a-z_][a-z_0-9]*$/.test(name)) throw new Error(`Invalid function name: ${name}`);
  for (const language of ['en', 'zh']) {
    const entry = translations[language];
    if (!entry) throw new Error(`Missing ${language} mapping: ${name}`);
    if (entry.catalog) continue;
    if (!/^docs\/(en|zh)\/sql-reference\/sql-functions\/[a-zA-Z0-9_./-]+\.md$/.test(entry.source) || entry.source.includes('..')) throw new Error(`Invalid source: ${entry.source}`);
    if (entry.override && (!/^overrides\/(en|zh)\/[a-z_0-9]+\.(md|html)$/.test(entry.override) || !entry.override.startsWith(`overrides/${language}/`))) throw new Error(`Invalid override: ${entry.override}`);
    if (/(Window_function|column_size_functions)\.md$/.test(entry.source) && !entry.section && !entry.override) throw new Error(`Shared page needs an explicit section or override: ${name}`);
    if (!entry.override) sources.add(entry.source);
  }
}

async function exists(file) { try { return await fs.readFile(file, 'utf8'); } catch (error) { if (error.code !== 'ENOENT') throw error; return null; } }
async function writeAtomic(file, text) {
  await fs.mkdir(path.dirname(file), { recursive: true });
  const temporary = `${file}.${process.pid}.tmp`;
  await fs.writeFile(temporary, text);
  await fs.rename(temporary, file);
}
async function download(source) {
  const destination = path.join(cache, source);
  let text = args.has('--update-lock') ? null : await exists(destination);
  const downloaded = text === null;
  if (text === null) {
    if (args.has('--offline')) throw new Error(`Offline source missing: ${source}. Run generation online once to populate build/function-help.`);
    let lastError;
    for (let attempt = 0; attempt < 3; attempt++) {
      try {
        const response = await fetch(`https://raw.githubusercontent.com/${manifest.repository}/${manifest.revision}/${source}`, { signal: AbortSignal.timeout(60000) });
        if (!response.ok) throw new Error(`HTTP ${response.status}: ${source}`);
        text = normalize(await response.text());
        break;
      } catch (error) { lastError = error; }
    }
    if (text === null) throw new Error(`Download failed: ${source}`, { cause: lastError });
  }
  const hash = digest(text);
  if (args.has('--update-lock')) manifest.sha256[source] = hash;
  else if (manifest.sha256[source] !== hash) throw new Error(`Source checksum mismatch or missing lock: ${source}`);
  if (downloaded) {
    await writeAtomic(destination, normalize(text));
  }
  return normalize(text);
}

// Load and verify every source before touching any generated page.
const loaded = new Map();
const queue = [...sources].sort();
let cursor = 0;
console.log(`Verifying ${queue.length} pinned upstream sources at ${manifest.revision}...`);
await Promise.all(Array.from({ length: 10 }, async () => {
  while (cursor < queue.length) { const source = queue[cursor++]; loaded.set(source, await download(source)); }
}));
if (args.has('--update-lock')) {
  manifest.sha256 = Object.fromEntries([...sources].sort().map(source => [source, manifest.sha256[source]]));
}

const bodies = new Map();
async function bodyFor(name, language) {
  const key = `${language}/${name}`;
  if (bodies.has(key)) return bodies.get(key);
  const entry = manifest.functions[name][language];
  let body;
  if (entry.catalog) {
    const shapes = prototypes.get(name) || [manifest.functions[name].en.signature?.replace(/^[^(]+/, '') || '(...)'];
    body = catalogBody(name, shapes, language);
  } else if (entry.override) {
    const text = await fs.readFile(path.join(directory, entry.override), 'utf8');
    body = entry.override.endsWith('.html') ? normalize(text) : renderMarkdown(text, sourceUrl(entry.source));
  } else {
    let markdown = loaded.get(entry.source);
    if (entry.section) markdown = `# ${name}\n\n${selectSection(markdown, entry.section)}`;
    body = renderMarkdown(markdown, sourceUrl(entry.source));
  }
  if (entry.examplesFrom) {
    if (language !== 'zh' || entry.examplesFrom !== 'en') throw new Error(`Invalid example dependency: ${key}`);
    const english = await bodyFor(name, 'en');
    const examples = [...english.matchAll(/<pre><code>([\s\S]*?)<\/code><\/pre>/g)]
      .map(match => match[1]).filter(code => !code.trim().startsWith('|') && code.trim() !== ':::');
    body += '\n<h3>语法及完整示例</h3>\n' + examples.map(code => `<pre><code>${code}</code></pre>`).join('\n');
  }
  body = isolateFunction(body, name);
  bodies.set(key, body);
  return body;
}

const pages = [];
const validationErrors = [];
for (const language of languages) {
  const stale = (await fs.readdir(output(language))).filter(file => file.endsWith('.html') && !manifest.functions[file.slice(0, -5)]);
  if (stale.length) throw new Error(`Unmapped generated pages in ${language}: ${stale.join(', ')}`);
  for (const [name, translations] of entries) {
    const entry = translations[language];
    const link = entry.source ? sourceUrl(entry.source) : `https://github.com/${manifest.repository}/blob/${manifest.revision}/gensrc/script/functions.py`;
    const label = language === 'zh' ? '来源：' : 'Source:';
    const html = normalize(`<!DOCTYPE html>\n<html lang="${language === 'zh' ? 'zh-CN' : 'en'}"><head><meta charset="UTF-8"><title>${escapeHtml(name)}</title></head><body>\n${await bodyFor(name, language)}\n<p><b>${label}</b> <a href="${link}">StarRocks documentation</a></p>\n</body></html>\n`);
    try { validatePage(html, name, language); }
    catch (error) { validationErrors.push(error.message); }
    pages.push({ file: path.join(output(language), `${name}.html`), html });
  }
}
if (validationErrors.length) throw new Error(`Invalid documentation pages:\n${validationErrors.join('\n')}`);
if (args.has('--update-lock')) await writeAtomic(manifestFile, JSON.stringify(manifest, null, 2) + '\n');
// An invalid source, override or page cannot leave a partially regenerated catalog.
let changed = 0;
for (const { file, html } of pages) {
  const current = await exists(file);
  if (current === null || normalize(current) !== html) {
    changed++;
    if (args.has('--check')) console.error(`Out of date: ${path.relative(root, file)}`);
    else await writeAtomic(file, html);
  }
}
console.log(`${args.has('--check') ? 'Checked' : 'Generated'} ${pages.length} independent pages; ${changed} ${args.has('--check') ? 'out of date' : 'updated'}.`);
if (args.has('--check') && changed) process.exitCode = 1;

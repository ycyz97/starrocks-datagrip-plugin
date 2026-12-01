import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import { normalize, selectSection, renderMarkdown, isolateFunction, validatePage, catalogBody } from '../lib.mjs';

test('window selection stops at the next function and keeps nested headings', () => {
  const markdown = '# Windows\n### RANK()\nrank body\n#### Example\n```sql\nRANK() OVER ()\n```\n### ROW_NUMBER()\nother body';
  assert.equal(selectSection(markdown, 'rank()').trim(), 'rank body\n#### Example\n```sql\nRANK() OVER ()\n```');
});

test('headings inside SQL fences do not end a function section', () => {
  const markdown = '## `column_size`\n```sql\n# a SQL comment\nSELECT column_size(name);\n```\n## column_compressed_size\nwrong function';
  const selected = selectSection(markdown, 'column_size');
  assert.match(selected, /# a SQL comment/);
  assert.doesNotMatch(selected, /wrong function/);
});

test('missing sections fail instead of using the whole shared page', () => {
  assert.throws(() => selectSection('# Window functions\n### RANK()\ntext', 'LAG()'), /Missing documentation section/);
});

test('relative links and anchors point to the pinned source, including extracted sections', () => {
  const html = renderMarkdown('# abs\n[round](round.md) [local](#examples)\n```sql\nABS(-1)\n```', 'https://github.com/StarRocks/starrocks/blob/revision/docs/en/math/abs.md');
  assert.match(html, /href="https:\/\/github.com\/StarRocks\/starrocks\/blob\/revision\/docs\/en\/math\/round.md"/);
  assert.match(html, /href="https:\/\/github.com\/StarRocks\/starrocks\/blob\/revision\/docs\/en\/math\/abs.md#examples"/);
  assert.match(html, /<pre><code>ABS\(-1\)/);
});

test('alias pages use their own heading and callable syntax', () => {
  const html = isolateFunction('<h2>ceil, dceil</h2><p>ceil is an alias</p><pre><code>CEIL(x)</code></pre>', 'dceil');
  assert.match(html, /<h2>dceil<\/h2>/);
  assert.match(html, /<code>dceil\(x\)/);
  assert.match(html, /<p>ceil is an alias<\/p>/);
});

test('catalog entries preserve typed signatures and escape SQL type parameters', () => {
  const body = catalogBody('test', ['(value:ARRAY<INT>):INT'], 'en');
  assert.match(body, /TEST\(value:ARRAY&lt;INT&gt;\):INT/);
});

test('SCHEMA validation rejects a FILES page even if it has a SCHEMA heading', () => {
  const page = '<title>schema</title><h2>schema</h2><pre><code>SCHEMA() FILES()</code></pre>utility-functions/database.md';
  assert.throws(() => validatePage(page, 'schema', 'en'), /SCHEMA must document/);
});

test('a page must contain its own function call, not just a renamed heading', () => {
  assert.throws(() => validatePage('<title>abs</title><h2>abs</h2><pre><code>SQRT(1)</code></pre>', 'abs', 'en'), /own callable syntax/);
});

test('generated output is stable across CRLF and trailing whitespace', () => {
  assert.equal(normalize('sql  \r\nexample\t\r\n\r\n'), 'sql\nexample\n');
});

test('explicit mappings retain existing English manual corrections', async () => {
  const manifest = JSON.parse(await readFile(new URL('../sources.json', import.meta.url), 'utf8'));
  for (const name of ['schema', 'adddate', 'date_add', 'character_length', 'column_size', 'column_compressed_size', 'cume_dist', 'dense_rank', 'first_value', 'last_value', 'lag', 'lead', 'ntile', 'percent_rank', 'rank', 'row_number']) {
    const source = manifest.functions[name].en;
    assert.ok(source.override, `${name} must preserve the existing English correction`);
    const body = await readFile(new URL(`../${source.override}`, import.meta.url), 'utf8');
    assert.match(body.toLowerCase(), new RegExp(`\\b${name}\\s*\\(`));
  }
  for (const name of ['cume_dist', 'dense_rank', 'first_value', 'last_value', 'lag', 'lead', 'ntile', 'percent_rank', 'rank', 'row_number']) {
    assert.equal(manifest.functions[name].zh.section, `${name.toUpperCase()}()`);
  }
});

test('offline source corruption aborts before any generated HTML is written', async context => {
  const manifest = JSON.parse(await readFile(new URL('../sources.json', import.meta.url), 'utf8'));
  const source = manifest.functions.abs.en.source;
  const cached = new URL(`../../../build/function-help/${manifest.revision}/${source}`, import.meta.url);
  let original;
  try { original = await readFile(cached); }
  catch (error) { if (error.code !== 'ENOENT') throw error; context.skip('Populate the source cache with an online generation first'); return; }
  const output = new URL('../../../src/main/functionHelp/functions/abs.html', import.meta.url);
  const before = await readFile(output);
  try {
    await writeFile(cached, 'corrupt upstream source');
    const result = spawnSync(process.execPath, [fileURLToPath(new URL('../generate.mjs', import.meta.url)), '--offline'], { encoding: 'utf8' });
    assert.notEqual(result.status, 0);
    assert.match(result.stderr, /checksum mismatch/);
    assert.deepEqual(await readFile(output), before);
  } finally { await writeFile(cached, original); }
  // An aborted worker must not truncate other verified cache files.
  await Promise.all(Object.entries(manifest.sha256).map(async ([sourcePath, expected]) => {
    const file = new URL(`../../../build/function-help/${manifest.revision}/${sourcePath}`, import.meta.url);
    const text = await readFile(file, 'utf8');
    assert.equal(createHash('sha256').update(normalize(text)).digest('hex'), expected, sourcePath);
  }));
});

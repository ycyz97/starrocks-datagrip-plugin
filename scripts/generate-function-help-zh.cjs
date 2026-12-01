// Run with Node.js and `marked` installed (NODE_PATH is supported).
// Downloads are cached under build/; normal plugin builds work entirely offline.
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');
const { execFile } = require('node:child_process');
const { promisify } = require('node:util');
const run = promisify(execFile);
const { marked } = require('marked');
const root = path.resolve(__dirname, '..');
const cache = path.join(root, 'build/function-help-zh');
const source = path.join(root, 'src/main/functionHelp/functions');
const output = path.join(root, 'src/main/functionHelp/zh/functions');
fs.mkdirSync(cache, { recursive: true });
fs.mkdirSync(output, { recursive: true });
function download(url, file) {
  if (!fs.existsSync(file)) execFileSync('curl.exe', ['--ssl-no-revoke', '-sSfL', '--retry', '2', url, '-o', file]);
  return fs.readFileSync(file, 'utf8');
}
const treeFile = path.join(root, 'build/starrocks-tree.json');
const tree = JSON.parse(download('https://api.github.com/repos/StarRocks/starrocks/git/trees/main?recursive=1', treeFile));
if (tree.truncated) throw new Error('Incomplete StarRocks source tree');
const paths = tree.tree.map(e => e.path).filter(p => p.startsWith('docs/zh/sql-reference/sql-functions/') && p.endsWith('.md'));
const escape = s => s.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
// Resolve relative Markdown links against the official source directory.
function render(md, sourcePath) {
  md = md.replace(/^---\r?\n[\s\S]*?\r?\n---\r?\n/, '')
    .replace(/^import .*$/gm, '').replace(/^<\/?[A-Z][^>]*>\s*$/gm, '')
    .replace(/^:::[^\n]*$/gm, '');
  return marked.parse(md).replace(/\b(href|src)="([^"#][^"]*)"/g, (all, attr, url) => {
    if (/^[a-z]+:/i.test(url) || url.startsWith('//')) return all;
    return `${attr}="${new URL(url, `https://github.com/StarRocks/starrocks/blob/${tree.sha}/${sourcePath}`).href}"`;
  }).replace(/<h1>/g, '<h2>').replace(/<\/h1>/g, '</h2>')
    .replace(/<code class="[^"]*">/g, '<code>');
}
async function main() {
let official = 0, translated = 0, fallback = 0;
const files = fs.readdirSync(source).filter(f => f.endsWith('.html')).sort();
let cursor = 0;
await Promise.all(Array.from({length: 10}, async () => {
while (cursor < files.length) {
  const file = files[cursor++];
  const name = file.slice(0, -5);
  const en = fs.readFileSync(path.join(source, file), 'utf8');
  const original = name === 'schema' ? 'docs/en/sql-reference/sql-functions/utility-functions/database.md'
    : en.match(/https:\/\/github.com\/StarRocks\/starrocks\/blob\/main\/(docs\/en\/[^"#]+\.md)/)?.[1];
  const expected = original?.replace('docs/en/', 'docs/zh/');
  const candidates = paths.filter(p => path.basename(p, '.md').toLowerCase() === name);
  const sourcePath = candidates.length === 1 ? candidates[0] : paths.includes(expected) ? expected : null;
  let body;
  const translation = path.join(__dirname, 'function-help-zh', `${name}.md`);
  if (fs.existsSync(translation)) {
    body = render(fs.readFileSync(translation, 'utf8'), original);
    if (['http_request', 'json_pretty', 'json_set', 'strcmp', 'sum_map', 'utc_time'].includes(name)) {
      const examples = [...en.matchAll(/<pre><code>([\s\S]*?)<\/code><\/pre>/g)]
        .map(match => match[1]).filter(code => !code.trim().startsWith('|') && code.trim() !== ':::');
      body += '\n<h3>语法及完整示例</h3>\n' + examples.map(code => `<pre><code>${code}</code></pre>`).join('\n');
    }
    body += `\n<p><b>来源：</b><a href="https://github.com/StarRocks/starrocks/blob/${tree.sha}/${original}">StarRocks 官方文档（中文整理）</a></p>`;
    translated++;
  } else if (sourcePath) {
    const cached = path.join(cache, sourcePath.replaceAll('/', '_'));
    if (!fs.existsSync(cached)) await run('curl.exe', ['--ssl-no-revoke', '-sSfL', '--retry', '2', `https://raw.githubusercontent.com/StarRocks/starrocks/${tree.sha}/${sourcePath}`, '-o', cached]);
    const md = fs.readFileSync(cached, 'utf8');
    body = render(md, sourcePath);
    // Some official pages have no fenced example (for example aliases).
    if (!body.includes('<pre><code>')) body += en.match(/<pre><code>[\s\S]*?<\/code><\/pre>/)?.[0] || '';
    body += `\n<p><b>来源：</b><a href="https://github.com/StarRocks/starrocks/blob/${tree.sha}/${sourcePath}">StarRocks 官方中文文档</a></p>`;
    official++;
  } else if (en.includes('No standalone public documentation page')) {
    body = en.slice(en.indexOf('<h2>'), en.indexOf('</body>'))
      .replace('Built-in StarRocks function', 'StarRocks 内置函数')
      .replace('This function is included in the StarRocks built-in function catalog. No standalone public documentation page was found in the StarRocks 4.1 documentation source.', '此函数已收录于 StarRocks 内置函数目录。StarRocks 4.1 文档中未提供独立的公开说明页面。')
      .replace('Syntax:', '语法：').replace('Parameters:', '参数：')
      .replace('See the syntax and the parameter information shown by DataGrip.', '请参阅语法及 DataGrip 显示的参数信息。')
      .replace('Example:', '示例：').replace('Source:', '来源：').replace('StarRocks documentation', 'StarRocks 文档');
    fallback++;
  } else {
    throw new Error(`Missing Chinese documentation for ${name}; add an explicit translation or alias mapping`);
  }
  // Official alias pages often group several callable names under one heading.
  // Each bundled page has its own heading and uses its own callable name in SQL.
  const heading = body.match(/<h2>(.*?)<\/h2>/)?.[1] || '';
  const aliases = heading.split(/[,，]/).map(s => s.trim()).filter(s => /^[a-z_0-9]+$/i.test(s));
  if (aliases.length > 1) body = body.replace(/<pre>[\s\S]*?<\/pre>/g, block => {
    for (const alias of aliases) if (alias.toLowerCase() !== name) {
      block = block.replace(new RegExp(`\\b${alias}(?=\\s*\\()`, 'gi'), name);
    }
    return block;
  });
  body = body.replace(/<h2>[\s\S]*?<\/h2>/, `<h2>${name}</h2>`);
  const html = `<!DOCTYPE html>\n<html lang="zh-CN"><head><meta charset="UTF-8"><title>${escape(name)}</title></head><body>\n${body}\n</body></html>\n`;
  fs.writeFileSync(path.join(output, file), html.replace(/[ \t]+$/gm, ''));
}
}));
console.log(`Generated ${official} official Chinese pages, ${translated} local translations and ${fallback} catalog entries (source ${tree.sha}).`);
}
main().catch(error => { console.error(error); process.exitCode = 1; });

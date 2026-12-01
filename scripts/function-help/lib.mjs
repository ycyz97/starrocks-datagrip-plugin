import { marked } from 'marked';

export const normalize = text => text.replace(/\r\n?/g, '\n').replace(/[ \t]+$/gm, '').trimEnd() + '\n';
export const escapeHtml = text => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
const plainHeading = text => text.replace(/[`*_]/g, '').replace(/\s*\{#[^}]+\}\s*$/, '').trim().toLowerCase();

/** Select a single function section, respecting heading depth and fenced SQL. */
export function selectSection(markdown, selector) {
  const lines = normalize(markdown).split('\n');
  let fence = null, start = -1, depth = 0, end = lines.length;
  for (let index = 0; index < lines.length; index++) {
    const marker = lines[index].match(/^\s*(`{3,}|~{3,})/);
    if (marker) {
      if (!fence) fence = marker[1][0];
      else if (marker[1][0] === fence) fence = null;
      continue;
    }
    if (fence) continue;
    const heading = lines[index].match(/^(#{1,6})\s+(.+?)\s*#*$/);
    if (!heading) continue;
    if (start >= 0 && heading[1].length <= depth) { end = index; break; }
    if (start < 0 && plainHeading(heading[2]) === plainHeading(selector)) {
      start = index + 1;
      depth = heading[1].length;
    }
  }
  if (start < 0) throw new Error(`Missing documentation section: ${selector}`);
  return lines.slice(start, end).join('\n');
}

export function renderMarkdown(markdown, sourceUrl) {
  const cleaned = normalize(markdown)
    .replace(/^---\n[\s\S]*?\n---\n/, '')
    .replace(/^import .*$/gm, '')
    .replace(/^<\/?[A-Z][^>]*>\s*$/gm, '')
    .replace(/^:::[^\n]*$/gm, '');
  return marked.parse(cleaned).replace(/\b(href|src)="([^"]+)"/g, (all, attr, url) => {
    if (/^[a-z]+:/i.test(url) || url.startsWith('//')) return all;
    return `${attr}="${new URL(url, sourceUrl).href}"`;
  }).replace(/<h1>/g, '<h2>').replace(/<\/h1>/g, '</h2>')
    .replace(/<code class="[^"]*">/g, '<code>');
}

export function isolateFunction(body, name) {
  const heading = body.match(/<h2>(.*?)<\/h2>/)?.[1] || '';
  const aliases = heading.split(/[,，]/).map(s => s.trim()).filter(s => /^[a-z_0-9]+$/i.test(s));
  if (aliases.length > 1) {
    body = body.replace(/<pre>[\s\S]*?<\/pre>/g, block => {
      for (const alias of aliases) {
        if (alias.toLowerCase() !== name) block = block.replace(new RegExp(`\\b${alias}(?=\\s*\\()`, 'gi'), name);
      }
      return block;
    });
  }
  return body.replace(/<h2>[\s\S]*?<\/h2>/, `<h2>${name}</h2>`);
}

export function validatePage(html, name, language) {
  for (const text of [`<title>${name}</title>`, `<h2>${name}</h2>`, '<pre><code>']) {
    if (!html.includes(text)) throw new Error(`${language}/${name}: missing ${text}`);
  }
  const code = [...html.matchAll(/<code>([\s\S]*?)<\/code>/g)].map(match => match[1]).join('\n');
  if (!new RegExp(`\\b${name}\\s*\\(`, 'i').test(code)) throw new Error(`${language}/${name}: missing own callable syntax`);
  if (language === 'zh' && !/[\u4e00-\u9fff]/.test(html)) throw new Error(`${name}: missing Chinese text`);
  if (name === 'schema' && (/FILES\s*\(/i.test(code) || !html.includes('utility-functions/database.md'))) {
    throw new Error('SCHEMA must document the current database, not FILES');
  }
}

export function catalogBody(name, prototypes, language) {
  const signatures = prototypes.map(prototype => `${name.toUpperCase()}${prototype}`).join('\n');
  const description = language === 'zh'
    ? '此函数已收录于内置函数目录，暂无独立的公开说明页面。以下签名来自插件函数目录；参数类型及返回类型请参阅 DataGrip 参数提示。'
    : 'This function is included in the built-in catalog without a standalone public documentation page. The signatures below come from the plugin catalog; see DataGrip parameter information for argument and return types.';
  return `<h2>${name}</h2>\n<p>${description}</p>\n<h3>${language === 'zh' ? '函数签名' : 'Signatures'}</h3>\n<pre><code>${escapeHtml(signatures)}</code></pre>`;
}

/**
 * 极简 Markdown 渲染器：先整体转义，再生成白名单标签。
 * 不解析原始 HTML，因此模型输出无法注入脚本。
 */
const ESCAPE = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };

function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, (ch) => ESCAPE[ch]);
}

export function renderMarkdown(input) {
  if (!input) return '';
  const codeBlocks = [];
  const inlineCodes = [];
  let text = String(input);

  text = text.replace(/```[^\n]*\n?([\s\S]*?)```/g, (match, code) => {
    codeBlocks.push(`<pre><code>${escapeHtml(code.replace(/\n$/, ''))}</code></pre>`);
    return `\u0000C${codeBlocks.length - 1}\u0000`;
  });

  text = escapeHtml(text);

  text = text.replace(/`([^`\n]+)`/g, (match, code) => {
    inlineCodes.push(`<code>${code}</code>`);
    return `\u0000I${inlineCodes.length - 1}\u0000`;
  });

  text = text.replace(/\[([^\]]+)]\((https?:\/\/[^\s)]+)\)/g,
    (match, label, url) => `<a href="${url}" target="_blank" rel="noopener noreferrer">${label}</a>`);

  text = text.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>');
  text = text.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
  text = text.replace(/\[(\d+)]/g, '<sup class="cite">[$1]</sup>');

  const lines = text.split('\n');
  const out = [];
  let paragraph = [];
  let listType = null;

  const flushParagraph = () => {
    if (paragraph.length) {
      out.push(`<p>${paragraph.join('<br>')}</p>`);
      paragraph = [];
    }
  };
  const closeList = () => {
    if (listType) {
      out.push(`</${listType}>`);
      listType = null;
    }
  };
  const openList = (type) => {
    if (listType !== type) {
      closeList();
      out.push(`<${type}>`);
      listType = type;
    }
  };

  for (const raw of lines) {
    const line = raw.trim();
    if (!line) {
      flushParagraph();
      closeList();
      continue;
    }
    if (/^\u0000C\d+\u0000$/.test(line)) {
      flushParagraph();
      closeList();
      out.push(line);
      continue;
    }
    const heading = line.match(/^(#{1,4})\s+(.*)$/);
    if (heading) {
      flushParagraph();
      closeList();
      const level = heading[1].length;
      out.push(`<h${level}>${heading[2]}</h${level}>`);
      continue;
    }
    const unordered = line.match(/^[-*]\s+(.*)$/);
    if (unordered) {
      flushParagraph();
      openList('ul');
      out.push(`<li>${unordered[1]}</li>`);
      continue;
    }
    const ordered = line.match(/^\d+[.)]\s+(.*)$/);
    if (ordered) {
      flushParagraph();
      openList('ol');
      out.push(`<li>${ordered[1]}</li>`);
      continue;
    }
    const quote = line.match(/^&gt;\s?(.*)$/);
    if (quote) {
      flushParagraph();
      closeList();
      out.push(`<blockquote>${quote[1]}</blockquote>`);
      continue;
    }
    paragraph.push(line);
  }

  flushParagraph();
  closeList();

  let html = out.join('');
  html = html.replace(/\u0000C(\d+)\u0000/g, (match, index) => codeBlocks[Number(index)] || '');
  html = html.replace(/\u0000I(\d+)\u0000/g, (match, index) => inlineCodes[Number(index)] || '');
  return html;
}

/**
 * 通用 UI 小工具：DOM、提示、徽标、来源卡片、健康状态。
 */
export const $ = (selector, root = document) => root.querySelector(selector);
export const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));

export function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

let toastTimer = null;

export function toast(message, type = '') {
  let node = $('#toast');
  if (!node) {
    node = el('div');
    node.id = 'toast';
    document.body.appendChild(node);
  }
  node.className = `toast ${type}`;
  node.textContent = message;
  requestAnimationFrame(() => node.classList.add('show'));
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => node.classList.remove('show'), 2800);
}

export function locatorText(locator) {
  if (!locator) return '';
  if (locator.type === 'page') return `第${locator.start}页`;
  if (locator.type === 'slide') return `第${locator.start}张幻灯片`;
  const end = locator.end ?? locator.start;
  return end === locator.start ? `第${locator.start}段` : `第${locator.start}-${end}段`;
}

export function badge(status) {
  const map = {
    READY: ['ready', '已入库'],
    FAILED: ['failed', '失败'],
    QUEUED: ['queued', '排队中'],
    PARSING: ['processing', '解析中'],
    CHUNKING: ['processing', '切片中'],
    EMBEDDING: ['processing', '向量化'],
    REJECTED: ['failed', '已拒绝'],
  };
  const [cls, text] = map[status] || ['', status || '未知'];
  return el('span', `badge ${cls}`, text);
}

export function fmtBytes(bytes) {
  if (!bytes && bytes !== 0) return '-';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

export function fmtTime(iso) {
  if (!iso) return '-';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '-';
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getMonth() + 1}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

// 右上角状态胶囊：点击打开 AI 配置弹窗，而不是跳转到健康检查 JSON。
document.addEventListener('click', (event) => {
  const node = event.target instanceof Element ? event.target.closest('#health') : null;
  if (!node) return;
  event.preventDefault();
  import('./ai-settings.js?v=20261227-3')
    .then((module) => module.openAiSettings())
    .catch(() => { window.location.href = node.getAttribute('href') || '/api/health'; });
});

export function setHealth(node, health) {
  if (!node) return;
  node.title = '点击配置 AI 与外部 API';
  node.setAttribute('aria-haspopup', 'dialog');
  const dot = node.querySelector('.dot');
  const text = node.querySelector('.text');
  const status = health?.status || 'DOWN';
  dot.className = `dot ${status === 'UP' ? 'up' : status === 'DEGRADED' ? 'degraded' : 'down'}`;
  if (status === 'UP') {
    text.textContent = '本地模型就绪';
  } else if (status === 'DEGRADED') {
    const missing = [];
    if (!health?.ollama?.chatModelReady) missing.push('对话模型');
    if (!health?.ollama?.embeddingModelReady) missing.push('嵌入模型');
    if (health?.index && health.index.compatible === false) missing.push('索引需重建');
    text.textContent = missing.length ? `待处理：${missing.join('、')}` : '部分能力不可用';
  } else {
    text.textContent = 'Ollama 未连接';
  }
}

export function sourceCard(source) {
  const details = el('details', 'source');
  const summary = el('summary');
  summary.append(
    el('span', 'cite', `[${source.index}]`),
    el('span', 'src-name', source.filename || '未知文件'),
    el('span', 'src-loc', locatorText(source.locator)),
    el('span', 'src-score', Number(source.score || 0).toFixed(2)),
  );

  const snippet = el('p', 'snippet', source.snippet || '');
  const isPdf = /\.pdf$/i.test(source.filename || '');
  const link = el('a', 'origin', isPdf ? '查看原文 ↗' : '下载原文 ↓');
  link.href = `/api/documents/${encodeURIComponent(source.documentId)}/file`
    + (isPdf ? `#page=${source.locator?.start || 1}` : '');
  link.target = '_blank';
  link.rel = 'noopener';
  if (!isPdf) link.download = source.filename || 'document';

  details.append(summary, snippet, link);
  return details;
}

export function renderSources(container, sources) {
  container.replaceChildren();
  if (!sources || sources.length === 0) return;
  const title = el('div', 'small muted', `来源 ${sources.length} 条`);
  container.append(title);
  for (const source of sources) {
    container.append(sourceCard(source));
  }
}

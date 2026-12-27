import { uploadFiles, listDocs, getDoc, deleteDoc, retryDoc } from './api.js?v=20261227-3';
import { $, el, toast, badge, fmtBytes, fmtTime } from './ui.js?v=20261227-3';

const ALLOWED = ['pdf', 'ppt', 'pptx', 'doc', 'docx', 'md', 'txt'];
const MAX_MB = 50;
const POLL_MS = 800;
const POLL_TIMEOUT_MS = 600_000;

const state = { items: [], uploading: false };

export function initUploadPage() {
  const dropzone = $('#dropzone');
  const input = $('#file-input');
  const queue = $('#queue');
  const summary = $('#summary');
  const tbody = $('#doc-list');
  const refreshButton = $('#refresh');

  const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

  dropzone.addEventListener('click', () => input.click());
  dropzone.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      input.click();
    }
  });
  input.addEventListener('change', () => {
    addFiles(input.files);
    input.value = '';
  });

  for (const type of ['dragenter', 'dragover']) {
    dropzone.addEventListener(type, (event) => {
      event.preventDefault();
      dropzone.classList.add('drag');
    });
  }
  for (const type of ['dragleave', 'drop']) {
    dropzone.addEventListener(type, (event) => {
      event.preventDefault();
      dropzone.classList.remove('drag');
    });
  }
  dropzone.addEventListener('drop', (event) => {
    if (event.dataTransfer?.files?.length) {
      addFiles(event.dataTransfer.files);
    }
  });

  refreshButton.addEventListener('click', () => refreshDocs());

  function addFiles(fileList) {
    for (const file of fileList) {
      const ext = (file.name.split('.').pop() || '').toLowerCase();
      if (!ALLOWED.includes(ext)) {
        state.items.push({ file, phase: 'failed', percent: 0, error: '不支持的文件类型' });
        continue;
      }
      if (file.size > MAX_MB * 1024 * 1024) {
        state.items.push({ file, phase: 'failed', percent: 0, error: `单文件不能超过 ${MAX_MB}MB` });
        continue;
      }
      if (state.items.some((item) => item.file.name === file.name
        && item.file.size === file.size && item.phase !== 'failed')) {
        continue;
      }
      state.items.push({ file, phase: 'queued', percent: 0, id: null, error: null });
    }
    renderQueue();
    startUploads();
  }

  async function startUploads() {
    if (state.uploading) return;
    state.uploading = true;
    try {
      for (const item of state.items) {
        if (item.phase !== 'queued') continue;
        await processItem(item);
      }
      await refreshDocs();
    } finally {
      state.uploading = false;
    }
  }

  async function processItem(item) {
    item.phase = 'uploading';
    item.percent = 0;
    renderQueue();
    try {
      const response = await uploadFiles([item.file], (loaded, total) => {
        item.percent = total ? Math.min(100, Math.round((loaded / total) * 100)) : 0;
        renderQueue();
      });
      const result = response.items?.[0];
      if (!result) throw new Error('服务端没有返回上传结果');
      item.id = result.documentId;

      if (result.status === 'REJECTED') {
        throw new Error(result.error?.message || '文件被拒绝');
      }
      if (result.status === 'READY') {
        item.phase = 'ready';
        item.percent = 100;
        renderQueue();
        return;
      }

      item.phase = 'processing';
      const doc = await waitForDoc(item.id, (current) => {
        item.percent = current.progress || 0;
        renderQueue();
      });
      if (doc.status === 'READY') {
        item.phase = 'ready';
        item.percent = 100;
      } else {
        item.phase = 'failed';
        item.error = doc.error?.message || '处理失败';
      }
    } catch (error) {
      item.phase = 'failed';
      item.error = error.hint ? `${error.message}（${error.hint}）` : (error.message || '上传失败');
    }
    renderQueue();
  }

  async function waitForDoc(id, onTick) {
    const start = Date.now();
    while (Date.now() - start < POLL_TIMEOUT_MS) {
      const doc = await getDoc(id);
      onTick?.(doc);
      if (doc.status === 'READY' || doc.status === 'FAILED') return doc;
      await sleep(POLL_MS);
    }
    throw new Error('处理超时，请稍后在课件列表查看');
  }

  function renderQueue() {
    queue.replaceChildren();
    if (state.items.length === 0) return;
    const done = state.items.filter((item) => item.phase === 'ready').length;
    summary.textContent = `本次 ${state.items.length} 个文件，已完成 ${done} 个`;
    for (const item of state.items) {
      const box = el('div', 'q-item');
      const top = el('div', 'q-top');
      top.append(
        el('div', 'q-name', item.file.name),
        el('div', 'q-size', fmtBytes(item.file.size)),
      );

      const bar = el('div', 'progress');
      const fill = el('span');
      fill.style.width = `${item.percent}%`;
      bar.append(fill);
      if (item.phase === 'ready') bar.classList.add('done');
      if (item.phase === 'failed') bar.classList.add('failed');

      const status = el('div', 'q-status', statusText(item));
      if (item.phase === 'failed' && item.error) {
        status.classList.add('error');
        status.textContent = item.error;
      }

      box.append(top, bar, status);
      queue.append(box);
    }
  }

  function statusText(item) {
    switch (item.phase) {
      case 'queued': return '等待上传';
      case 'uploading': return `上传中 ${item.percent}%`;
      case 'processing': return `解析与向量化 ${item.percent}%`;
      case 'ready': return '已入库';
      case 'failed': return '失败';
      default: return '';
    }
  }

  async function refreshDocs() {
    try {
      const data = await listDocs();
      tbody.replaceChildren();
      if (!data.items.length) {
        const row = el('tr');
        const cell = el('td', 'muted', '还没有课件，先拖入几个文件吧');
        cell.colSpan = 7;
        row.append(cell);
        tbody.append(row);
      }
      for (const doc of data.items) {
        tbody.append(renderRow(doc));
      }
      summary.textContent = `共 ${data.total} 份课件，${data.totalChunks} 个片段`;
    } catch (error) {
      toast(error.message || '读取课件列表失败', 'error');
    }
  }

  function renderRow(doc) {
    const row = el('tr');
    row.append(el('td', 'filename', doc.filename));
    row.append(el('td', '', doc.ext.toUpperCase()));
    const status = el('td');
    status.append(badge(doc.status));
    row.append(status);
    row.append(el('td', '', String(doc.pageCount ?? '-')));
    row.append(el('td', '', String(doc.chunkCount ?? '-')));
    row.append(el('td', '', fmtBytes(doc.sizeBytes)));
    row.append(el('td', '', fmtTime(doc.uploadedAt)));

    const actionCell = el('td');
    const actions = el('div', 'actions');
    if (doc.status === 'FAILED') {
      const retry = el('button', 'btn btn-sm', '重试');
      retry.type = 'button';
      retry.addEventListener('click', async () => {
        retry.disabled = true;
        try {
          await retryDoc(doc.id);
          toast('已重新提交', 'ok');
          const result = await waitForDoc(doc.id);
          toast(result.status === 'READY' ? '重试成功' : '重试仍失败', result.status === 'READY' ? 'ok' : 'error');
        } catch (error) {
          toast(error.message || '重试失败', 'error');
        } finally {
          await refreshDocs();
        }
      });
      actions.append(retry);
    }
    const remove = el('button', 'btn btn-sm btn-danger', '删除');
    remove.type = 'button';
    remove.addEventListener('click', async () => {
      if (!window.confirm(`确定删除「${doc.filename}」及其索引吗？`)) return;
      try {
        await deleteDoc(doc.id);
        toast('已删除', 'ok');
        await refreshDocs();
      } catch (error) {
        toast(error.message || '删除失败', 'error');
      }
    });
    actions.append(remove);
    actionCell.append(actions);
    row.append(actionCell);
    return row;
  }

  refreshDocs();
}

import { listDocs, getHealth } from './api.js?v=20261227-3';
import { streamAsk } from './sse.js?v=20261227-3';
import { renderMarkdown } from './format.js?v=20261227-3';
import { $, el, toast, badge, setHealth, renderSources } from './ui.js?v=20261227-3';

const state = {
  docs: [],
  selected: new Set(),
  history: [],
  sending: false,
  controller: null,
};

export function initChatPage() {
  const messages = $('#messages');
  const emptyState = $('#empty-state');
  const input = $('#input');
  const sendButton = $('#send');
  const stopButton = $('#stop');
  const newChatButton = $('#new-chat');
  const charCount = $('#char-count');
  const docList = $('#doc-list');
  const selectAll = $('#select-all');
  const sidebarFoot = $('#sidebar-foot');
  const healthNode = $('#health');

  bindEvents();
  loadAll();

  function bindEvents() {
    sendButton.addEventListener('click', send);
    stopButton.addEventListener('click', stop);
    newChatButton.addEventListener('click', newChat);
    input.addEventListener('input', () => {
      autoGrow();
      updateCount();
    });
    input.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        send();
      }
    });
    selectAll.addEventListener('change', () => {
      state.selected.clear();
      if (selectAll.checked) {
        for (const doc of state.docs) {
          if (doc.status === 'READY') state.selected.add(doc.id);
        }
      }
      syncCheckboxes();
    });
  }

  async function loadAll() {
    try {
      const data = await listDocs();
      state.docs = data.items;
      state.selected = new Set(data.items.filter((doc) => doc.status === 'READY').map((doc) => doc.id));
      renderDocs(data);
    } catch (error) {
      toast(error.message || '读取课件失败', 'error');
    }
    try {
      setHealth(healthNode, await getHealth());
    } catch (error) {
      setHealth(healthNode, { status: 'DOWN' });
    }
    updateCount();
    autoGrow();
  }

  function renderDocs(data) {
    docList.replaceChildren();
    sidebarFoot.textContent = `共 ${data.totalChunks} 个片段`;
    if (!data.items.length) {
      const tip = el('p', 'small muted', '还没有课件，先到「课件」页上传。');
      tip.style.padding = '8px';
      docList.append(tip);
      emptyState.querySelector('h3').textContent = '还没有可用的课件';
      emptyState.querySelector('p').textContent = '上传本学期课件后，就可以在这里提问了。';
      selectAll.disabled = true;
      selectAll.checked = false;
      return;
    }

    for (const doc of data.items) {
      const item = el('label', 'doc-item');
      const checkbox = document.createElement('input');
      checkbox.type = 'checkbox';
      checkbox.value = doc.id;
      checkbox.disabled = doc.status !== 'READY';
      checkbox.checked = state.selected.has(doc.id);
      checkbox.addEventListener('change', () => {
        if (checkbox.checked) state.selected.add(doc.id);
        else state.selected.delete(doc.id);
        syncCheckboxes();
      });

      const meta = el('div', 'meta');
      const name = el('div', 'name', doc.filename);
      const sub = el('div', 'sub');
      sub.append(document.createTextNode(`${doc.pageCount} 页 · ${doc.chunkCount} 块 · `));
      sub.append(badge(doc.status));
      meta.append(name, sub);
      item.append(checkbox, meta);
      docList.append(item);
    }
    syncCheckboxes();
  }

  function syncCheckboxes() {
    let all = true;
    let any = false;
    for (const checkbox of docList.querySelectorAll('input[type="checkbox"]')) {
      if (checkbox.disabled) continue;
      checkbox.checked = state.selected.has(checkbox.value);
      all = all && checkbox.checked;
      any = any || checkbox.checked;
    }
    selectAll.checked = all && any;
    selectAll.indeterminate = any && !all;
  }

  function updateCount() {
    const length = input.value.length;
    charCount.textContent = `${length}/500`;
  }

  function autoGrow() {
    input.style.height = 'auto';
    input.style.height = `${Math.min(160, input.scrollHeight)}px`;
  }

  function hideEmpty() {
    emptyState.hidden = true;
  }

  function nearBottom() {
    return messages.scrollHeight - messages.scrollTop - messages.clientHeight < 80;
  }

  function scrollIfNear(force = false) {
    if (force || nearBottom()) {
      messages.scrollTop = messages.scrollHeight;
    }
  }

  function addUser(text) {
    const wrap = el('div', 'msg user');
    const bubble = el('div', 'bubble prewrap', text);
    wrap.append(bubble, el('div', 'avatar', '你'));
    messages.append(wrap);
    scrollIfNear(true);
  }

  function createAssistant() {
    const wrap = el('div', 'msg assistant');
    const avatar = el('div', 'avatar', 'AI');
    const bubble = el('div', 'bubble');
    const content = el('div', 'content streaming');
    const loading = el('div', 'loading', '检索中');
    content.append(loading);
    const sourcesBox = el('div', 'sources');
    bubble.append(content, sourcesBox);
    wrap.append(avatar, bubble);
    messages.append(wrap);
    scrollIfNear(true);

    let raw = '';
    return {
      append(text) {
        if (loading.isConnected) loading.remove();
        raw += text;
        content.textContent = raw;
        scrollIfNear();
      },
      setSources(sources) {
        if (loading.isConnected) loading.remove();
        renderSources(sourcesBox, sources);
        scrollIfNear();
      },
      finish(answer, usage, engine) {
        content.classList.remove('streaming');
        content.innerHTML = renderMarkdown(answer || raw);
        if (usage) {
          const seconds = (ms) => (ms / 1000).toFixed(1);
          const engineLabel = engine === 'external' ? ' · 外部 API' : '';
          bubble.append(el('div', 'msg-meta',
            `首字 ${seconds(usage.firstTokenMs)}s · 共 ${seconds(usage.totalMs)}s · ${usage.tokens} token${engineLabel}`));
        }
        scrollIfNear(true);
      },
      fail(error) {
        if (loading.isConnected) loading.remove();
        content.classList.remove('streaming');
        const message = error?.hint ? `${error.message}（${error.hint}）` : (error?.message || '回答失败');
        content.append(el('div', 'q-status error', message));
        scrollIfNear(true);
      },
      stopped() {
        if (loading.isConnected) loading.remove();
        content.classList.remove('streaming');
        content.append(el('div', 'msg-meta stopped', '已停止生成'));
      },
    };
  }

  async function send() {
    const question = input.value.trim();
    if (!question || state.sending) return;
    if (!state.docs.length) {
      toast('请先上传课件', 'error');
      return;
    }
    const documentIds = [...state.selected];
    if (!documentIds.length) {
      toast('至少勾选一份课件', 'error');
      return;
    }

    hideEmpty();
    addUser(question);
    input.value = '';
    autoGrow();
    updateCount();

    state.sending = true;
    state.controller = new AbortController();
    setSendingUi(true);
    const bubble = createAssistant();
    const history = state.history.slice(-6);

    try {
      await streamAsk({ question, documentIds, history }, {
        onSources: (sources) => bubble.setSources(sources),
        onToken: (text) => bubble.append(text),
        onDone: (data) => {
          bubble.finish(data.answer, data.usage, data.engine);
          state.history.push({ role: 'user', content: question });
          state.history.push({ role: 'assistant', content: data.answer });
          state.history = state.history.slice(-6);
        },
      }, state.controller.signal);
    } catch (error) {
      if (error.name === 'AbortError') {
        bubble.stopped();
      } else {
        bubble.fail(error);
      }
    } finally {
      state.sending = false;
      state.controller = null;
      setSendingUi(false);
      input.focus();
    }
  }

  function setSendingUi(sending) {
    sendButton.disabled = sending;
    stopButton.hidden = !sending;
    stopButton.disabled = false;
    input.setAttribute('aria-busy', String(sending));
  }

  function stop() {
    if (!state.controller) return;
    stopButton.disabled = true;
    state.controller.abort();
  }

  function newChat() {
    if (state.controller) state.controller.abort();
    state.history = [];
    state.sending = false;
    state.controller = null;
    setSendingUi(false);
    messages.replaceChildren(emptyState);
    emptyState.hidden = false;
    input.value = '';
    updateCount();
    autoGrow();
    input.focus();
  }
}

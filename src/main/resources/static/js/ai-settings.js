import {
  getAiSettings, saveAiSettings, clearAiApiKey, testAiSettings, getHealth,
} from './api.js?v=20261227-3';
import { toast, setHealth } from './ui.js?v=20261227-3';

let dialog = null;
let els = null;
let saved = { hasApiKey: false, apiKeyMasked: '', configured: false };

/**
 * 打开“AI 设置”弹窗。右上角的状态胶囊点击后调用。
 */
export function openAiSettings() {
  ensureDialog();
  if (!dialog.open) dialog.showModal();
  loadSettings();
}

function ensureDialog() {
  if (dialog) return;
  dialog = document.createElement('dialog');
  dialog.className = 'ai-dialog';
  dialog.setAttribute('aria-labelledby', 'ai-dialog-title');
  dialog.innerHTML = `
    <form class="ai-form" id="ai-form">
      <div class="ai-head">
        <div>
          <h2 id="ai-dialog-title">AI 设置</h2>
          <p class="small muted">本地模型优先；本地不可用时，自动调用这里配置的外部 API。</p>
        </div>
        <button type="button" class="ai-close" id="ai-close" aria-label="关闭">×</button>
      </div>

      <label class="ai-field">
        <span>回答方式</span>
        <select id="ai-mode">
          <option value="auto">自动（本地优先）</option>
          <option value="local">仅本地模型</option>
          <option value="external">仅外部 API</option>
        </select>
      </label>

      <label class="ai-field">
        <span>接口地址 <em>OpenAI 兼容，例如 https://api.deepseek.com/v1</em></span>
        <input id="ai-base" type="url" placeholder="https://api.deepseek.com/v1" autocomplete="off" spellcheck="false">
      </label>

      <label class="ai-field">
        <span>API Key</span>
        <input id="ai-key" type="password" placeholder="sk-..." autocomplete="new-password" spellcheck="false">
      </label>

      <label class="ai-field">
        <span>模型名 <em>例如 deepseek-chat、qwen-plus</em></span>
        <input id="ai-model" type="text" placeholder="deepseek-chat" autocomplete="off" spellcheck="false">
      </label>

      <p class="ai-status small muted" id="ai-status"></p>
      <p class="ai-note small muted">外部 API 只负责生成答案，检索始终在本机完成：优先使用 bge-m3 向量，Ollama 不可用时自动退回关键词检索。API Key 只保存在本机 data/ai-settings.json，不会回传到页面。</p>

      <div class="ai-actions">
        <button type="button" class="btn btn-sm btn-danger" id="ai-clear" hidden>清除密钥</button>
        <span class="grow"></span>
        <button type="button" class="btn btn-sm" id="ai-test">测试连接</button>
        <button type="submit" class="btn btn-sm btn-primary" id="ai-save">保存</button>
      </div>
    </form>`;
  document.body.append(dialog);
  els = {
    form: dialog.querySelector('#ai-form'),
    mode: dialog.querySelector('#ai-mode'),
    base: dialog.querySelector('#ai-base'),
    key: dialog.querySelector('#ai-key'),
    model: dialog.querySelector('#ai-model'),
    status: dialog.querySelector('#ai-status'),
    close: dialog.querySelector('#ai-close'),
    clear: dialog.querySelector('#ai-clear'),
    test: dialog.querySelector('#ai-test'),
    save: dialog.querySelector('#ai-save'),
  };

  els.close.addEventListener('click', () => dialog.close());
  dialog.addEventListener('click', (event) => {
    if (event.target === dialog) dialog.close();
  });
  els.form.addEventListener('submit', saveSettings);
  els.test.addEventListener('click', testConnection);
  els.clear.addEventListener('click', clearKey);
}

async function loadSettings() {
  setStatus('读取配置中…', 'muted');
  els.key.value = '';
  try {
    saved = await getAiSettings();
    els.mode.value = saved.mode || 'auto';
    els.base.value = saved.baseUrl || '';
    els.model.value = saved.model || '';
    updateKeyPlaceholder();
    setStatus(saved.configured ? '外部 API 已配置' : '外部 API 尚未配置', 'muted');
  } catch (error) {
    setStatus(`读取配置失败：${error.message}`, 'error');
  }
}

function updateKeyPlaceholder() {
  els.key.placeholder = saved.hasApiKey
    ? `已保存 ${saved.apiKeyMasked}（留空表示不修改）`
    : 'sk-...';
  els.clear.hidden = !saved.hasApiKey;
}

function collect() {
  return {
    mode: els.mode.value,
    baseUrl: els.base.value.trim(),
    model: els.model.value.trim(),
    apiKey: els.key.value.trim(),
  };
}

async function saveSettings(event) {
  event.preventDefault();
  const payload = collect();
  if (payload.mode === 'external' && (!payload.baseUrl || !payload.model || (!payload.apiKey && !saved.hasApiKey))) {
    setStatus('使用「仅外部 API」前，请填写接口地址、API Key 和模型名', 'error');
    return;
  }
  els.save.disabled = true;
  setStatus('保存中…', 'muted');
  try {
    saved = await saveAiSettings(payload);
    els.key.value = '';
    updateKeyPlaceholder();
    setStatus(saved.configured ? '已保存，外部 API 可用' : '已保存；外部 API 尚未配置完整', 'ok');
    toast('AI 配置已保存');
    refreshHealth();
  } catch (error) {
    setStatus(error.message + (error.hint ? `（${error.hint}）` : ''), 'error');
  } finally {
    els.save.disabled = false;
  }
}

async function testConnection() {
  const payload = collect();
  if (!payload.baseUrl || !payload.model) {
    setStatus('请先填写接口地址和模型名', 'error');
    return;
  }
  if (!payload.apiKey && !saved.hasApiKey) {
    setStatus('请先填写 API Key', 'error');
    return;
  }
  els.test.disabled = true;
  setStatus('正在测试连接…', 'muted');
  try {
    const result = await testAiSettings(payload);
    if (result.ok) {
      const reply = result.reply ? `，模型回复：${result.reply}` : '';
      setStatus(`连接成功（${result.latencyMs} ms）${reply}`, 'ok');
    } else {
      setStatus(`连接失败：${result.message}`, 'error');
    }
  } catch (error) {
    setStatus(`连接失败：${error.message}`, 'error');
  } finally {
    els.test.disabled = false;
  }
}

async function clearKey() {
  if (!saved.hasApiKey) return;
  if (!window.confirm('确定清除已保存的 API Key 吗？')) return;
  try {
    saved = await clearAiApiKey();
    els.key.value = '';
    updateKeyPlaceholder();
    setStatus('API Key 已清除', 'ok');
    toast('API Key 已清除');
    refreshHealth();
  } catch (error) {
    setStatus(`清除失败：${error.message}`, 'error');
  }
}

function setStatus(text, type = 'muted') {
  els.status.textContent = text;
  els.status.className = `ai-status small ${type}`;
}

async function refreshHealth() {
  const node = document.querySelector('#health');
  if (!node) return;
  try {
    setHealth(node, await getHealth());
    window.dispatchEvent(new CustomEvent('ai-settings-changed'));
  } catch (error) {
    // 健康状态刷新失败不影响配置保存
  }
}

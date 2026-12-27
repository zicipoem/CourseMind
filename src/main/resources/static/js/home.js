import { getHealth, listDocs, getExam, listTasks, updateTask } from './api.js?v=20261227-3';
import { $, el, setHealth, toast } from './ui.js?v=20261227-3';
import { startCountdown, formatExamDate, formatTimeRange, formatDuration } from './exam.js?v=20261227-3';

let stopCountdown = null;

async function init() {
  await refreshHealth();
  window.setInterval(refreshHealth, 10000);
  window.addEventListener('ai-settings-changed', refreshHealth);
  try {
    const data = await listDocs();
    $('#doc-count').textContent = data.total;
    $('#chunk-count').textContent = data.totalChunks;
  } catch (error) {
    // 首页统计失败不阻塞
  }
  await initExam();
}

async function refreshHealth() {
  try {
    const health = await getHealth();
    setHealth($('#health'), health);
    renderCurrentModel(health);
  } catch (error) {
    setHealth($('#health'), { status: 'DOWN' });
    renderCurrentModel(null);
  }
}

/**
 * 首页卡片实时显示“当前会用来回答的模型”：
 * 仅外部 / 自动且本地不可用但有外部配置 / 其余情况显示本地模型。
 */
function renderCurrentModel(health) {
  const nameNode = $('#model-name');
  const engineNode = $('#model-engine');
  if (!health) {
    nameNode.textContent = '-';
    engineNode.textContent = '状态未知';
    return;
  }
  const localModel = health?.ollama?.chatModel || '';
  const localReady = Boolean(health?.ollama?.chatModelReady);
  const ai = health?.ai || { mode: 'auto', externalConfigured: false, externalModel: '' };
  const externalModel = ai.externalModel || '';
  let name;
  let source;

  if (ai.mode === 'external') {
    name = ai.externalConfigured ? externalModel : '未配置外部 API';
    source = '外部 API';
  } else if (ai.mode === 'auto' && !localReady && ai.externalConfigured) {
    name = externalModel;
    source = '外部 API（本地不可用）';
  } else {
    name = localModel || '-';
    if (localReady) {
      source = '本地 Ollama';
    } else {
      source = ai.mode === 'local' ? '本地模型未就绪' : '本地 Ollama（未就绪）';
    }
  }
  nameNode.textContent = name;
  nameNode.title = name;
  engineNode.textContent = source;
}

async function initExam() {
  try {
    const exam = await getExam();
    if (!exam) {
      $('#exam-countdown').hidden = true;
      $('#exam-main').hidden = true;
      $('#exam-empty').hidden = false;
      return;
    }
    $('#exam-empty').hidden = true;
    $('#exam-countdown').hidden = false;
    $('#exam-main').hidden = false;
    $('#exam-title').textContent = exam.title;

    const meta = $('#exam-meta');
    meta.replaceChildren();
    meta.append(metaItem('📅', formatExamDate(exam)));
    meta.append(metaItem('🕘', `${formatTimeRange(exam)} · ${formatDuration(exam.durationMinutes)}`));
    if (exam.location) meta.append(metaItem('📍', exam.location));
    if (exam.seatNo) meta.append(metaItem('🪑', `座位 ${exam.seatNo}`));

    const notes = $('#exam-notes');
    if (exam.notes) {
      notes.textContent = `备注：${exam.notes}`;
      notes.hidden = false;
    } else {
      notes.hidden = true;
    }

    if (stopCountdown) stopCountdown();
    stopCountdown = startCountdown(exam, {
      label: $('#exam-label'),
      days: $('#exam-days'),
      unit: $('#exam-unit'),
      clock: $('#exam-clock'),
      status: $('#exam-status'),
    });

    await loadTodayTasks();
  } catch (error) {
    $('#exam-countdown').hidden = true;
    $('#exam-main').hidden = true;
    $('#exam-empty').hidden = false;
  }
}

function metaItem(icon, text) {
  const item = el('span', 'exam-meta-item');
  item.append(el('span', 'exam-meta-icon', icon), el('span', '', text));
  return item;
}

async function loadTodayTasks() {
  const summary = $('#home-task-summary');
  const bar = $('#home-task-bar');
  const list = $('#home-tasks');
  try {
    const data = await listTasks();
    const stats = data.stats;
    summary.textContent = stats.total === 0
      ? '今天暂无任务'
      : `${stats.done}/${stats.total} 已完成 · ${stats.totalMinutes} 分钟`;
    bar.style.width = `${stats.progress}%`;
    list.replaceChildren();
    if (!data.items.length) {
      list.append(el('p', 'small muted', '今天还没有任务，去「每日任务」添加一项。'));
      return;
    }
    for (const task of data.items) {
      const row = el('label', `home-task ${task.status === 'DONE' ? 'done' : ''}`);
      const checkbox = document.createElement('input');
      checkbox.type = 'checkbox';
      checkbox.checked = task.status === 'DONE';
      checkbox.addEventListener('change', async () => {
        checkbox.disabled = true;
        try {
          await updateTask(task.id, { status: checkbox.checked ? 'DONE' : 'TODO' });
          await loadTodayTasks();
        } catch (error) {
          checkbox.checked = !checkbox.checked;
          checkbox.disabled = false;
          toast(error.message || '更新任务失败', 'error');
        }
      });
      row.append(checkbox, el('span', 't-title', task.title), el('span', 't-min', `${task.estMinutes} 分钟`));
      list.append(row);
    }
  } catch (error) {
    summary.textContent = '任务加载失败';
  }
}

init();

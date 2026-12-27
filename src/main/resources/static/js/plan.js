import { getHealth, getExam, listTasks, addTask, updateTask, deleteTask } from './api.js?v=20261227-3';
import { $, el, toast, setHealth } from './ui.js?v=20261227-3';
import {
  startCountdown, formatExamDate, formatTimeRange, formatDuration, localDateString,
} from './exam.js?v=20261227-3';

const state = {
  exam: null,
  taskDate: localDateString(),
  stopCountdown: null,
};

function init() {
  $('#task-date').value = state.taskDate;
  bind();
  loadExam();
  loadTasks();
  refreshHealth();
}

function bind() {
  $('#task-date').addEventListener('change', (event) => setTaskDate(event.target.value));
  $('#prev-day').addEventListener('click', () => shiftDate(-1));
  $('#next-day').addEventListener('click', () => shiftDate(1));
  $('#today-btn').addEventListener('click', () => setTaskDate(localDateString()));
  $('#add-task').addEventListener('click', onAddTask);
  $('#new-task-title').addEventListener('keydown', (event) => {
    if (event.key === 'Enter') onAddTask();
  });
}

async function refreshHealth() {
  try {
    setHealth($('#health'), await getHealth());
  } catch (error) {
    setHealth($('#health'), { status: 'DOWN' });
  }
}

async function loadExam() {
  try {
    const exam = await getExam();
    state.exam = exam;
    if (!exam) {
      stopCountdown();
      $('#plan-exam-content').hidden = true;
      $('#plan-exam-empty').hidden = false;
      return;
    }
    $('#plan-exam-empty').hidden = true;
    $('#plan-exam-content').hidden = false;
    $('#plan-exam-title').textContent = exam.title;

    const meta = $('#plan-exam-meta');
    meta.replaceChildren();
    meta.append(metaItem('📅', formatExamDate(exam)));
    meta.append(metaItem('🕘', `${formatTimeRange(exam)} · ${formatDuration(exam.durationMinutes)}`));
    if (exam.location) meta.append(metaItem('📍', exam.location));
    if (exam.seatNo) meta.append(metaItem('🪑', `座位 ${exam.seatNo}`));

    stopCountdown();
    state.stopCountdown = startCountdown(exam, {
      label: $('#plan-exam-label'),
      days: $('#plan-exam-days'),
      unit: $('#plan-exam-unit'),
      clock: $('#plan-exam-clock'),
      status: $('#plan-exam-status'),
    });
  } catch (error) {
    stopCountdown();
    $('#plan-exam-content').hidden = true;
    $('#plan-exam-empty').hidden = false;
  }
}

function stopCountdown() {
  if (state.stopCountdown) {
    state.stopCountdown();
    state.stopCountdown = null;
  }
}

function metaItem(icon, text) {
  const item = el('span', 'exam-meta-item');
  item.append(el('span', 'exam-meta-icon', icon), el('span', '', text));
  return item;
}

function setTaskDate(date) {
  if (!date) return;
  state.taskDate = date;
  $('#task-date').value = date;
  loadTasks();
}

function shiftDate(delta) {
  const date = new Date(`${state.taskDate}T00:00:00`);
  date.setDate(date.getDate() + delta);
  setTaskDate(localDateString(date));
}

async function loadTasks() {
  try {
    const data = await listTasks(state.taskDate);
    const stats = data.stats;
    $('#task-summary').textContent = stats.total === 0
      ? '这一天还没有任务'
      : `${stats.done}/${stats.total} 已完成 · ${stats.doneMinutes}/${stats.totalMinutes} 分钟`;
    $('#task-bar').style.width = `${stats.progress}%`;

    const list = $('#task-list');
    list.replaceChildren();
    if (!data.items.length) {
      list.append(el('p', 'empty-hint', '这一天还没有任务，可以在上面添加一项。'));
      return;
    }
    for (const task of data.items) {
      const row = el('div', `plan-task ${task.status === 'DONE' ? 'done' : ''}`);
      const checkbox = document.createElement('input');
      checkbox.type = 'checkbox';
      checkbox.checked = task.status === 'DONE';
      checkbox.setAttribute('aria-label', `完成任务：${task.title}`);
      checkbox.addEventListener('change', async () => {
        checkbox.disabled = true;
        try {
          await updateTask(task.id, { status: checkbox.checked ? 'DONE' : 'TODO' });
          await loadTasks();
        } catch (error) {
          checkbox.checked = !checkbox.checked;
          checkbox.disabled = false;
          toast(error.message || '更新任务失败', 'error');
        }
      });

      const title = el('span', 'task-title', task.title);
      const minutes = el('span', 'task-minutes', `${task.estMinutes} 分钟`);
      const remove = el('button', 'task-delete', '删除');
      remove.type = 'button';
      remove.addEventListener('click', async () => {
        remove.disabled = true;
        try {
          await deleteTask(task.id);
          await loadTasks();
        } catch (error) {
          remove.disabled = false;
          toast(error.message || '删除任务失败', 'error');
        }
      });

      row.append(checkbox, title, minutes, remove);
      list.append(row);
    }
  } catch (error) {
    $('#task-summary').textContent = '任务加载失败';
    toast(error.message || '任务加载失败', 'error');
  }
}

async function onAddTask() {
  const titleInput = $('#new-task-title');
  const title = titleInput.value.trim();
  if (!title) {
    toast('请填写任务内容', 'error');
    titleInput.focus();
    return;
  }
  const minutes = Number($('#new-task-minutes').value || 30);
  const button = $('#add-task');
  button.disabled = true;
  try {
    await addTask({ title, planDate: state.taskDate, estMinutes: minutes });
    titleInput.value = '';
    await loadTasks();
    toast('任务已添加', 'ok');
  } catch (error) {
    toast(error.hint ? `${error.message}（${error.hint}）` : error.message, 'error');
  } finally {
    button.disabled = false;
  }
}

init();

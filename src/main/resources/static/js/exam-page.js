import { getHealth, getExam, saveExam, deleteExam } from './api.js?v=20261227-3';
import { $, el, toast, setHealth } from './ui.js?v=20261227-3';
import {
  startCountdown, formatExamDate, formatTimeRange, formatDuration,
} from './exam.js?v=20261227-3';

const state = {
  exam: null,
  stopCountdown: null,
};

function init() {
  bind();
  loadExam();
  refreshHealth();
}

function bind() {
  $('#save-exam').addEventListener('click', onSaveExam);
  $('#clear-exam').addEventListener('click', onClearExam);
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
    if (exam) {
      fillForm(exam);
      renderPreview(exam);
    } else {
      clearForm();
      showPreviewEmpty();
    }
  } catch (error) {
    showPreviewEmpty();
    toast(error.message || '读取考试信息失败', 'error');
  }
}

function fillForm(exam) {
  $('#exam-title-input').value = exam.title || '';
  $('#exam-date-input').value = exam.examDate || '';
  $('#exam-time-input').value = exam.startTime || '';
  $('#exam-duration-input').value = exam.durationMinutes || 120;
  $('#exam-location-input').value = exam.location || '';
  $('#exam-seat-input').value = exam.seatNo || '';
  $('#exam-notes-input').value = exam.notes || '';
  $('#exam-notes-input').title = exam.notes || '';
  $('#clear-exam').hidden = false;
}

function clearForm() {
  $('#exam-title-input').value = '';
  $('#exam-date-input').value = '';
  $('#exam-time-input').value = '';
  $('#exam-duration-input').value = 120;
  $('#exam-location-input').value = '';
  $('#exam-seat-input').value = '';
  $('#exam-notes-input').value = '';
  $('#exam-notes-input').title = '';
  $('#clear-exam').hidden = true;
}

function showPreviewEmpty() {
  if (state.stopCountdown) {
    state.stopCountdown();
    state.stopCountdown = null;
  }
  $('#preview-empty').hidden = false;
  $('#preview-body').hidden = true;
}

function renderPreview(exam) {
  $('#preview-empty').hidden = true;
  $('#preview-body').hidden = false;
  const meta = $('#plan-exam-meta');
  meta.replaceChildren();
  meta.append(metaRow('考试时间', `${formatExamDate(exam)} ${formatTimeRange(exam)}`));
  meta.append(metaRow('考试时长', formatDuration(exam.durationMinutes)));
  if (exam.location) meta.append(metaRow('考试地点', exam.location));
  if (exam.seatNo) meta.append(metaRow('座位号', exam.seatNo));
  if (exam.notes) meta.append(metaRow('备注', exam.notes));

  if (state.stopCountdown) state.stopCountdown();
  state.stopCountdown = startCountdown(exam, {
    label: $('#plan-exam-label'),
    days: $('#plan-exam-days'),
    unit: $('#plan-exam-unit'),
    clock: $('#plan-exam-clock'),
    status: $('#plan-exam-status'),
  });
}

function metaRow(label, value) {
  const row = el('div', 'preview-meta-row');
  row.append(el('span', 'preview-meta-label', label), el('span', '', value));
  return row;
}

async function onSaveExam() {
  const body = {
    title: $('#exam-title-input').value.trim(),
    examDate: $('#exam-date-input').value,
    startTime: $('#exam-time-input').value,
    durationMinutes: Number($('#exam-duration-input').value || 120),
    location: $('#exam-location-input').value.trim(),
    seatNo: $('#exam-seat-input').value.trim(),
    notes: $('#exam-notes-input').value.trim(),
  };
  if (!body.title) {
    toast('请填写考试名称', 'error');
    return;
  }
  if (!body.examDate || !body.startTime) {
    toast('请填写考试日期和开始时间', 'error');
    return;
  }
  const button = $('#save-exam');
  button.disabled = true;
  try {
    const exam = await saveExam(body);
    state.exam = exam;
    fillForm(exam);
    renderPreview(exam);
    toast('考试信息已保存', 'ok');
  } catch (error) {
    toast(error.hint ? `${error.message}（${error.hint}）` : error.message, 'error');
  } finally {
    button.disabled = false;
  }
}

async function onClearExam() {
  if (!state.exam) return;
  if (!window.confirm('清除后首页倒计时会消失，确定吗？')) return;
  try {
    await deleteExam();
    state.exam = null;
    clearForm();
    showPreviewEmpty();
    toast('考试信息已清除', 'ok');
  } catch (error) {
    toast(error.message || '清除失败', 'error');
  }
}

init();

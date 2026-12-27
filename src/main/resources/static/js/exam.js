/**
 * 考试时间计算与倒计时。日期时间按浏览器本地时区解析。
 */
export function examStart(exam) {
  return new Date(`${exam.examDate}T${exam.startTime}:00`);
}

export function examEnd(exam) {
  const start = examStart(exam);
  return new Date(start.getTime() + (Number(exam.durationMinutes) || 0) * 60000);
}

export function examPhase(exam, now = new Date()) {
  const start = examStart(exam);
  const end = examEnd(exam);
  if (Number.isNaN(start.getTime())) return { phase: 'INVALID', start, end };
  if (now < start) return { phase: 'UPCOMING', start, end };
  if (now < end) return { phase: 'ONGOING', start, end };
  return { phase: 'FINISHED', start, end };
}

export function formatExamDate(exam) {
  const date = new Date(`${exam.examDate}T00:00:00`);
  if (Number.isNaN(date.getTime())) return exam.examDate || '-';
  const weekdays = ['日', '一', '二', '三', '四', '五', '六'];
  return `${date.getFullYear()} 年 ${date.getMonth() + 1} 月 ${date.getDate()} 日 · 周${weekdays[date.getDay()]}`;
}

export function formatTimeRange(exam) {
  const start = examStart(exam);
  const end = examEnd(exam);
  if (Number.isNaN(start.getTime())) return '-';
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(start.getHours())}:${pad(start.getMinutes())} – ${pad(end.getHours())}:${pad(end.getMinutes())}`;
}

export function formatDuration(minutes) {
  const value = Number(minutes) || 0;
  if (value >= 60 && value % 60 === 0) return `${value / 60} 小时`;
  if (value > 60) return `${Math.floor(value / 60)} 小时 ${value % 60} 分钟`;
  return `${value} 分钟`;
}

function clockText(ms) {
  const total = Math.max(0, Math.floor(ms / 1000));
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const seconds = total % 60;
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(hours)}:${pad(minutes)}:${pad(seconds)}`;
}

/**
 * 启动倒计时，每秒更新。返回停止函数。
 */
export function startCountdown(exam, nodes) {
  const label = nodes.label;
  const days = nodes.days;
  const unit = nodes.unit;
  const clock = nodes.clock;
  const status = nodes.status;

  const tick = () => {
    const now = new Date();
    const { phase, start, end } = examPhase(exam, now);
    if (phase === 'UPCOMING') {
      const diff = start.getTime() - now.getTime();
      const dayCount = Math.floor(diff / 86400000);
      if (label) label.textContent = '距离考试';
      if (days) days.textContent = String(dayCount);
      if (unit) unit.textContent = '天';
      if (clock) clock.textContent = clockText(diff % 86400000);
      if (status) {
        status.textContent = dayCount > 0
          ? `还有 ${dayCount} 天`
          : '今天考试，加油';
      }
    } else if (phase === 'ONGOING') {
      const left = end.getTime() - now.getTime();
      if (label) label.textContent = '考试进行中';
      if (days) days.textContent = '0';
      if (unit) unit.textContent = '天';
      if (clock) clock.textContent = clockText(left);
      if (status) status.textContent = '剩余考试时间';
    } else {
      if (label) label.textContent = '考试状态';
      if (days) days.textContent = '—';
      if (unit) unit.textContent = '';
      if (clock) clock.textContent = '已结束';
      if (status) status.textContent = '考试已结束';
    }
  };

  tick();
  const timer = setInterval(tick, 1000);
  return () => clearInterval(timer);
}

export function localDateString(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

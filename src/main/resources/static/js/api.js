/**
 * 后端 API 封装。所有请求同源，失败统一抛 ApiError。
 */
export class ApiError extends Error {
  constructor(code, message, hint, requestId, status) {
    super(message || '请求失败');
    this.name = 'ApiError';
    this.code = code || 'UNKNOWN';
    this.hint = hint || '';
    this.requestId = requestId || '';
    this.status = status || 0;
  }
}

async function readError(response) {
  let data = null;
  try {
    data = await response.json();
  } catch (ignored) {
    // 非 JSON 错误
  }
  return new ApiError(
    data?.code,
    data?.message || `请求失败（HTTP ${response.status}）`,
    data?.hint,
    data?.requestId,
    response.status,
  );
}

export async function api(path, { method = 'GET', body, signal } = {}) {
  const init = { method, signal, headers: {} };
  if (body !== undefined) {
    init.headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(body);
  }
  const response = await fetch(path, init);
  if (response.status === 204) return null;
  if (!response.ok) throw await readError(response);
  return response.json();
}

export function uploadFiles(files, onProgress) {
  return new Promise((resolve, reject) => {
    const form = new FormData();
    for (const file of files) {
      form.append('files', file);
    }
    const xhr = new XMLHttpRequest();
    xhr.open('POST', '/api/documents/upload');
    xhr.responseType = 'json';
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable && onProgress) {
        onProgress(event.loaded, event.total);
      }
    };
    xhr.onload = () => {
      const data = xhr.response;
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve(data);
      } else {
        reject(new ApiError(
          data?.code,
          data?.message || `上传失败（HTTP ${xhr.status}）`,
          data?.hint,
          data?.requestId,
          xhr.status,
        ));
      }
    };
    xhr.onerror = () => reject(new ApiError('NETWORK_ERROR', '网络错误，上传失败'));
    xhr.onabort = () => reject(new ApiError('ABORTED', '上传已取消'));
    xhr.send(form);
  });
}

export const listDocs = () => api('/api/documents');
export const getDoc = (id) => api(`/api/documents/${encodeURIComponent(id)}`);
export const deleteDoc = (id) => api(`/api/documents/${encodeURIComponent(id)}`, { method: 'DELETE' });
export const retryDoc = (id) => api(`/api/documents/${encodeURIComponent(id)}/retry`, { method: 'POST' });
export const getHealth = () => api('/api/health');

export const getAiSettings = () => api('/api/ai/settings');
export const saveAiSettings = (body) => api('/api/ai/settings', { method: 'PUT', body });
export const clearAiApiKey = () => api('/api/ai/settings/key', { method: 'DELETE' });
export const testAiSettings = (body) => api('/api/ai/test', { method: 'POST', body });

export const getExam = () => api('/api/exam');
export const saveExam = (body) => api('/api/exam', { method: 'PUT', body });
export const deleteExam = () => api('/api/exam', { method: 'DELETE' });
export const listTasks = (date) => api('/api/tasks' + (date ? `?date=${encodeURIComponent(date)}` : ''));
export const addTask = (body) => api('/api/tasks', { method: 'POST', body });
export const updateTask = (id, body) => api(`/api/tasks/${encodeURIComponent(id)}`, { method: 'PATCH', body });
export const deleteTask = (id) => api(`/api/tasks/${encodeURIComponent(id)}`, { method: 'DELETE' });

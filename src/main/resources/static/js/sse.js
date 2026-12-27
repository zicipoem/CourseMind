import { ApiError } from './api.js?v=20261227-3';

/**
 * 发送流式问答请求并解析 SSE。
 * @param {{question:string, documentIds?:string[], history?:object[]}} payload
 * @param {{onSources?:Function, onToken?:Function, onDone?:Function}} handlers
 * @param {AbortSignal} signal
 */
export async function streamAsk(payload, handlers, signal) {
  const response = await fetch('/api/rag/ask/stream', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    signal,
  });

  if (!response.ok) {
    let data = null;
    try { data = await response.json(); } catch (ignored) { /* ignore */ }
    throw new ApiError(data?.code, data?.message || `请求失败（HTTP ${response.status}）`,
      data?.hint, data?.requestId, response.status);
  }
  if (!response.body) {
    throw new ApiError('STREAM_UNSUPPORTED', '当前浏览器不支持流式响应');
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    buffer = buffer.replace(/\r\n/g, '\n');

    let index;
    while ((index = buffer.indexOf('\n\n')) >= 0) {
      const frame = buffer.slice(0, index);
      buffer = buffer.slice(index + 2);
      dispatch(frame, handlers);
    }
  }

  if (buffer.trim()) {
    dispatch(buffer, handlers);
  }
}

function dispatch(frame, handlers) {
  let event = 'message';
  const dataLines = [];
  for (const line of frame.split('\n')) {
    if (!line || line.startsWith(':')) continue;
    if (line.startsWith('event:')) {
      event = line.slice(6).trim();
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).replace(/^ /, ''));
    }
  }
  if (dataLines.length === 0) return;

  let data;
  try {
    data = JSON.parse(dataLines.join('\n'));
  } catch (ignored) {
    return;
  }

  if (event === 'sources') {
    handlers.onSources?.(data.sources || [], Boolean(data.noContext));
  } else if (event === 'token') {
    handlers.onToken?.(data.text || '');
  } else if (event === 'done') {
    handlers.onDone?.(data);
  } else if (event === 'error') {
    throw new ApiError(data.code, data.message, data.hint, data.requestId);
  }
}

# API 文档

Base URL：`http://127.0.0.1:8080`

## 通用约定

- 请求与响应均为 UTF-8；JSON 响应带 `Content-Type: application/json;charset=UTF-8`。
- 成功直接返回数据；失败返回统一错误体：

```json
{
  "code": "DOCUMENT_EMPTY",
  "message": "PDF 未提取到文本",
  "hint": "可能是扫描件，暂不支持 OCR",
  "requestId": "b4274c7a"
}
```

- 每个响应带 `X-Request-Id`，可与后端日志对应。
- 时间字段为 ISO-8601 UTC，例如 `2026-10-29T10:20:31Z`。

## 错误码

| HTTP | code | 场景 |
|---|---|---|
| 400 | `INVALID_REQUEST` | 请求体不是合法 JSON、状态不允许 |
| 400 | `QUESTION_EMPTY` / `QUESTION_TOO_LONG` | 问题为空 / 超过 500 字 |
| 400 | `NO_FILES` | 没有上传文件 |
| 404 | `DOCUMENT_NOT_FOUND` | 文档不存在或原始文件丢失 |
| 409 | `DOCUMENT_PROCESSING` | 同一文件正在处理 |
| 409 | `REINDEX_RUNNING` | 已有重建任务在跑 |
| 413 | `REQUEST_TOO_LARGE` | 单文件 > 50MB 或单次 > 200MB |
| 415 | `UNSUPPORTED_FILE_TYPE` | 扩展名不在白名单 |
| 422 | `DOCUMENT_PARSE_FAILED` | 文件损坏、加密、格式不匹配 |
| 422 | `DOCUMENT_EMPTY` | 未提取到文本（扫描件、图片型 PPT） |
| 503 | `OLLAMA_UNAVAILABLE` | 连不上 Ollama |
| 503 | `MODEL_NOT_READY` | 模型未 pull |
| 504 | `MODEL_TIMEOUT` | 推理超时 |
| 500 | `INTERNAL_ERROR` | 未预期异常 |

---

## 1. 上传课件

`POST /api/documents/upload`，`multipart/form-data`，字段名 `files`，一次 1–10 个。

支持扩展名：`pdf`、`ppt`、`pptx`、`doc`、`docx`、`md`、`txt`。

```bash
curl -X POST http://127.0.0.1:8080/api/documents/upload \
  -F "files=@数据结构.pdf" \
  -F "files=@操作系统.pptx"
```

响应 `202 Accepted`：

```json
{
  "items": [
    {
      "documentId": "doc_8f3a...",
      "filename": "数据结构.pdf",
      "status": "QUEUED",
      "duplicate": false,
      "error": null
    },
    {
      "documentId": "doc_1c07...",
      "filename": "操作系统.pptx",
      "status": "READY",
      "duplicate": true,
      "error": null
    }
  ]
}
```

`status`：

- `QUEUED`：已入队，后台处理中，需要轮询详情。
- `READY`：命中已有文档（`duplicate=true`），直接复用。
- `REJECTED`：该文件被拒绝（类型不支持等），不产生文档记录。
- `FAILED`：任务队列拒绝，需要重试。

说明：

- 请求级错误（无文件、总大小超限）直接返回 4xx；单文件问题在 `items` 中体现。
- 同一 SHA-256 的文档已存在且 READY 时直接复用；处理中返回 409。

## 2. 课件列表

`GET /api/documents`

```json
{
  "items": [
    {
      "id": "doc_8f3a...",
      "filename": "数据结构.pdf",
      "ext": "pdf",
      "sizeBytes": 2411724,
      "pageCount": 42,
      "chunkCount": 68,
      "status": "READY",
      "progress": 100,
      "uploadedAt": "2026-10-29T10:20:31Z",
      "error": null
    }
  ],
  "total": 1,
  "totalChunks": 68
}
```

`status` 取值：`QUEUED`、`PARSING`、`CHUNKING`、`EMBEDDING`、`READY`、`FAILED`。
`progress` 为 0–100；`FAILED` 时 `error` 形如 `{"code":"DOCUMENT_EMPTY","message":"..."}`。

## 3. 课件详情

`GET /api/documents/{id}`

返回列表中的单个对象。前端建议每 800ms 轮询一次，直到 `READY` 或 `FAILED`。

## 4. 重试失败文档

`POST /api/documents/{id}/retry`

- 仅 `FAILED` 状态可用，否则 400 `INVALID_REQUEST`。
- 成功返回 `202 Accepted`，无 body；随后轮询详情。

## 5. 删除课件

`DELETE /api/documents/{id}`

删除文档记录、全部片段、原始文件目录；返回 `204 No Content`。

## 6. 原始文件

`GET /api/documents/{id}/file`

- PDF：`Content-Disposition: inline`，可配合 `#page=N` 在浏览器中定位页码。
- 其他：`Content-Disposition: attachment`，下载。
- 响应带 `X-Content-Type-Options: nosniff`。

## 7. 同步问答

`POST /api/rag/ask`

```json
{
  "question": "第三章的核心证明思路是什么？",
  "documentIds": ["doc_8f3a..."],
  "history": [
    { "role": "user", "content": "第三章讲了什么？" },
    { "role": "assistant", "content": "……" }
  ]
}
```

字段说明：

| 字段 | 必填 | 说明 |
|---|---|---|
| `question` | 是 | 1–500 字 |
| `documentIds` | 否 | 限定检索的文档；省略或空数组表示全库 |
| `history` | 否 | 最近对话，最多取最后 3 轮（6 条） |

响应：

```json
{
  "answer": "第三章采用反证法……[1][2]",
  "sources": [
    {
      "index": 1,
      "documentId": "doc_8f3a...",
      "filename": "数据结构.pdf",
      "locator": { "type": "page", "start": 12, "end": 12 },
      "chunkIndex": 18,
      "snippet": "……原文片段……",
      "score": 0.83
    }
  ],
  "noContext": false,
  "usage": {
    "retrievedMs": 96,
    "firstTokenMs": 0,
    "totalMs": 16800,
    "tokens": 286
  }
}
```

- `locator.type`：`page`（PDF）、`slide`（PPT/PPTX）、`paragraph`（DOC/DOCX/MD/TXT）。
- `noContext=true` 时 `sources` 为空，`answer` 固定为「根据已有资料无法回答这个问题。」。
- 同步接口的 `firstTokenMs` 恒为 0（没有流式首字概念）。

## 8. 流式问答（SSE）

`POST /api/rag/ask/stream`，请求体同上，响应 `text/event-stream`。

事件顺序：`sources` → `token` × N → `done`；异常时为 `error`。

```
event: sources
data: {"sources":[...],"noContext":false}

event: token
data: {"text":"第三章"}

event: token
data: {"text":"采用反证法"}

event: done
data: {"answer":"...","sources":[...],"noContext":false,"usage":{...}}
```

错误事件：

```
event: error
data: {"code":"MODEL_TIMEOUT","message":"...","hint":"...","requestId":"..."}
```

说明：

- 先推 `sources`，前端可立即渲染引用，再显示正文。
- `done` 中的 `answer` 是后端清洗后的完整答案（去掉 `<think>`、越界引用）。
- 出错时 HTTP 仍是 200（响应已开始），以 `error` 事件为准。
- 客户端可用 `AbortController` 中断，服务端会停止继续写；已生成内容保留。
- 服务端超时 300 秒。

curl 调试：

```bash
curl -N -X POST http://127.0.0.1:8080/api/rag/ask/stream \
  -H "Content-Type: application/json" \
  -d "{\"question\":\"二叉树有什么特点？\"}"
```

## 9. 健康检查

`GET /api/health`

```json
{
  "status": "UP",
  "ollama": {
    "reachable": true,
    "version": "0.40.15",
    "chatModel": "qwen2.5:3b",
    "chatModelReady": true,
    "embeddingModel": "bge-m3",
    "embeddingModelReady": true
  },
  "index": { "documents": 4, "chunks": 5, "compatible": true },
  "warmup": { "done": true, "embeddingMs": 435, "chatMs": 1139 },
  "reindex": { "running": false, "done": 0, "total": 0 }
}
```

`status`：

- `UP`：Ollama 可达、两个模型就绪、索引维度兼容。
- `DEGRADED`：模型缺失或索引需重建。
- `DOWN`：Ollama 不可达。

## 10. 重建索引

`POST /api/admin/reindex`

- 按原始文件重新解析、切片、嵌入全部 READY 文档。
- 返回 `202` 和 `{"started":true}`；进行中重复调用返回 409 `REINDEX_RUNNING`。
- 进度通过 `/api/health` 的 `reindex` 字段查看。
- 重建期间向量库会先清空，检索会暂时为空。

## 11. 状态与进度

```
QUEUED(0) → PARSING(5) → CHUNKING(10) → EMBEDDING(15→90) → READY(100)
                                   ↘ FAILED（保留最后进度与错误码）
```

## 12. 考试信息与每日任务

### 读取考试信息

`GET /api/exam`

- 已设置：`200`，返回：

```json
{
  "id": "current",
  "title": "Hadoop 期末考试",
  "examDate": "2027-01-15",
  "startTime": "09:00",
  "durationMinutes": 120,
  "location": "教三 302",
  "seatNo": "18",
  "notes": "闭卷，覆盖 HDFS、MapReduce、HBase",
  "updatedAt": "2026-12-23T11:43:40.020Z"
}
```

- 未设置：`204`，无响应体。

### 保存 / 更新考试信息

`PUT /api/exam`

```json
{
  "title": "Hadoop 期末考试",
  "examDate": "2027-01-15",
  "startTime": "09:00",
  "durationMinutes": 120,
  "location": "教三 302",
  "seatNo": "18",
  "notes": "闭卷，覆盖 HDFS、MapReduce、HBase"
}
```

- `examDate`：`yyyy-MM-dd`；`startTime`：`HH:mm`。
- `durationMinutes` 取值 1–600，缺省 120。
- 当前只保存一条 `id=current` 的考试信息；再次 `PUT` 会覆盖。

`DELETE /api/exam` 清除考试信息，返回 `204`。

### 查询每日任务

`GET /api/tasks?date=2026-12-23`

`date` 缺省为今天。

```json
{
  "date": "2026-12-23",
  "items": [
    {
      "id": "task_...",
      "planDate": "2026-12-23",
      "title": "复习 MapReduce 的 Shuffle 过程",
      "estMinutes": 45,
      "status": "DONE",
      "sortOrder": 1
    }
  ],
  "stats": {
    "total": 2,
    "done": 1,
    "todo": 1,
    "progress": 50,
    "totalMinutes": 75,
    "doneMinutes": 45
  }
}
```

### 新增每日任务

`POST /api/tasks`

```json
{
  "title": "整理 HBase 模式设计笔记",
  "planDate": "2026-12-23",
  "estMinutes": 30
}
```

- `title` 必填，最多 120 字；`estMinutes` 取值 5–600，缺省 30。
- `planDate` 缺省为今天。

### 修改 / 完成任务

`PATCH /api/tasks/{id}`

```json
{ "status": "DONE" }
```

- `status` 仅支持 `TODO` / `DONE`。
- 也可以传 `title`、`estMinutes` 修改内容与时长。

`DELETE /api/tasks/{id}` 删除任务，返回 `204`。

## AI 配置（外部 API 兜底）

外部 API 是可选能力：本地 Ollama 对话模型优先，本地失败且未输出内容时才调用外部 API。课件检索始终在本机完成：优先使用 `bge-m3` 向量检索，Ollama 完全不可用时自动降级为关键词检索；外部请求只发送问题、最近对话与命中的片段。

### 读取设置

`GET /api/ai/settings`

```json
{
  "mode": "auto",
  "baseUrl": "https://api.deepseek.com/v1",
  "model": "deepseek-chat",
  "hasApiKey": true,
  "apiKeyMasked": "****abcd",
  "configured": true
}
```

- `mode`：`auto`（本地优先）/ `local`（仅本地）/ `external`（仅外部 API）。
- 接口不会返回完整 API Key。

### 保存设置

`PUT /api/ai/settings`

```json
{
  "mode": "auto",
  "baseUrl": "https://api.deepseek.com/v1",
  "model": "deepseek-chat",
  "apiKey": "sk-..."
}
```

- `apiKey` 为空表示保留已保存的密钥。
- `baseUrl` 需为 `http://` 或 `https://` 开头的地址；未以 `/chat/completions` 结尾时自动补全。
- 使用 `external` 模式前必须已经配置接口地址、API Key 与模型名。
- 配置写入本机 `data/ai-settings.json`。

### 清除密钥

`DELETE /api/ai/settings/key`

清除已保存的 API Key，返回脱敏后的设置视图。

### 测试连接

`POST /api/ai/test`

请求体字段同保存接口（`mode` 不参与测试）；`apiKey` 留空时使用已保存的密钥。响应示例：

```json
{
  "ok": true,
  "message": "连接成功",
  "reply": "OK",
  "latencyMs": 620
}
```

失败时 `ok=false`，`message` 为可读错误（如 HTTP 401、地址不可达）。

### 问答响应中的 engine

`POST /api/rag/ask` 与流式 `done` 事件新增 `engine` 字段：

- `local`：本地 Ollama 生成；
- `external`：外部 API 生成；
- `none`：检索为空，未调用任何模型。

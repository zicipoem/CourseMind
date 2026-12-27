# 架构说明

## 1. 总体结构

系统采用四层结构，与开题报告的架构图对应：

```mermaid
flowchart TB
  subgraph UI["用户交互层（浏览器，无构建）"]
    A1["index.html 首页"]
    A2["upload.html 课件管理"]
    A3["chat.html 对话与引用"]
  end

  subgraph WEB["业务逻辑层（Spring MVC）"]
    B1["DocumentController / DocumentService"]
    B2["RagController / RagService"]
    B3["IngestService（异步）"]
    B4["ReindexService / AdminController"]
  end

  subgraph CORE["核心能力层"]
    C1["Parser（PDFBox / POI）"]
    C2["TextChunker"]
    C3["EmbeddingModel（Ollama bge-m3）"]
    C4["Retriever + SqliteVectorStore"]
    C5["PromptBuilder + ChatModel（qwen2.5）"]
  end

  subgraph DATA["数据存储层（全部本地）"]
    D1[("data/coursemind.db")]
    D2["data/uploads/{docId}/"]
  end

  UI --> WEB
  WEB --> CORE
  CORE --> DATA
  C3 -. HTTP .-> O["Ollama 127.0.0.1:11434"]
  C5 -. HTTP .-> O
```

前端不直接调用模型；所有解析、检索、生成都在后端完成。

## 2. 模块职责

| 包 | 职责 |
|---|---|
| `config` | 配置绑定、Ollama 客户端、线程池、启动预热 |
| `common` | 错误码、统一异常、`X-Request-Id` |
| `db` | SQLite 单连接、建表与 PRAGMA |
| `document` | 上传编排、状态机、解析器、切片、入库、重建 |
| `vector` | 向量编解码、余弦相似度、SQLite 向量库 |
| `rag` | 检索后处理、Prompt、流式/同步问答、SSE |
| `study` | 考试信息、每日任务、完成统计 |
| `health` | Ollama / 模型 / 索引 / 预热 / 重建状态 |
| `admin` | 重建索引入口 |

## 3. 入库流程

```mermaid
sequenceDiagram
  participant B as 浏览器
  participant S as Spring Boot
  participant D as SQLite
  participant O as Ollama

  B->>S: POST /api/documents/upload (multipart)
  S->>S: 扩展名/大小校验 + SHA-256 去重
  S->>D: INSERT document (QUEUED) + 原始文件落盘
  S-->>B: 202 QUEUED
  S->>S: 异步线程：解析 → 切片
  S->>O: /api/embed（每批 16 块）
  O-->>S: 1024 维向量
  S->>D: INSERT segment（向量 BLOB）
  S->>D: UPDATE document (READY, 100%)
  B->>S: 轮询 GET /api/documents/{id}
  S-->>B: status=READY, chunkCount
```

关键点：

- **先落盘再解析**，失败也保留原始文件，便于重试。
- 解析结果统一为 `ParsedUnit(locator, text)`；PDF 页、PPT 幻灯片、DOCX 段落各有自己的 locator。
- 切片：页/幻灯片为硬边界，段落型可跨段合并并记录段落区间；重叠落在句首，不劈开句子。
- 嵌入按 16 块一批，进度 `15 + 75 × 已完成/总数`。

## 4. 问答流程

```mermaid
sequenceDiagram
  participant B as 浏览器
  participant S as Spring Boot
  participant D as SQLite
  participant O as Ollama

  B->>S: POST /api/rag/ask/stream + 历史
  S->>O: embed(question)
  O-->>S: query 向量
  S->>D: 内存索引余弦检索（Top-K）
  S->>S: 阈值 + 相对分差 + 每文档限流 + 相邻去重
  alt 没有命中
    S-->>B: event sources（空, noContext=true）
    S-->>B: event done（固定拒答）
  else 有命中
    S-->>B: event sources（引用列表）
    S->>S: 拼 Prompt（规则 + 编号资料 + 历史）
    S->>O: /api/chat（流式）
    O-->>S: token...
    S-->>B: event token（逐字）
    S-->>B: event done（清洗后的答案 + usage）
  end
```

## 5. 数据模型

```mermaid
erDiagram
  document ||--o{ segment : "1:N"
  document {
    TEXT id PK
    TEXT filename
    TEXT ext
    INTEGER size_bytes
    TEXT sha256 UK
    INTEGER page_count
    INTEGER chunk_count
    TEXT status
    INTEGER progress
    TEXT error_code
    TEXT error_message
    TEXT stored_file
    TEXT embedding_model
    INTEGER embedding_dim
    TEXT uploaded_at
    TEXT completed_at
  }
  segment {
    TEXT id PK
    TEXT document_id FK
    INTEGER chunk_index
    TEXT locator_type
    INTEGER locator_start
    INTEGER locator_end
    TEXT content
    BLOB vector
    TEXT created_at
  }
  meta {
    TEXT key PK
    TEXT value
  }
  exam_info {
    TEXT id PK
    TEXT title
    TEXT exam_date
    TEXT start_time
    INTEGER duration_minutes
    TEXT location
    TEXT seat_no
    TEXT notes
    TEXT updated_at
  }
  study_task {
    TEXT id PK
    TEXT plan_date
    TEXT title
    INTEGER est_minutes
    TEXT status
    INTEGER sort_order
    TEXT created_at
  }
```

- `segment.id = documentId#chunkIndex`。
- 向量为 float32 小端 BLOB，长度 `dim × 4`。
- `meta` 记录嵌入模型、维度、schema 版本，用于启动兼容性判断。
- `exam_info` 只保留一条 `id=current` 记录；`study_task` 按 `plan_date` 查询每日任务。
- 外键级联删除：删除文档自动删片段。

## 6. 关键设计决策

| 决策 | 选择 | 理由 |
|---|---|---|
| 向量存储 | 自实现 `SqliteVectorStore`，内存索引 + SQLite 持久化 | 无需 Docker；重启不丢；可按文档过滤与删除；分数口径可控 |
| 相似度 | 余弦，展示分 `(cos+1)/2` | 落在 0–1，阈值和前端展示统一 |
| 检索过滤 | 绝对阈值 + 相对分差 0.10 + 每文档 2 条 + 相邻块去重 | 绝对阈值防无关问题，相对分差防「高分旁边挂低分来源」 |
| 位置建模 | `Locator(type, start, end)` | 页码 / 幻灯片号 / 段落区间语义不同，必须分开 |
| 切片边界 | 页/幻灯片不跨页 | 引用页码永远准确 |
| 生成方式 | SSE 流式 | 本地 3B 模型完整回答约 10 秒，流式首字 0.4–1 秒 |
| 会话 | 后端无状态，历史随请求携带 | 无需会话存储，重启不丢上下文 |
| 预热 | 启动时 embed + 1 token chat，且 `numCtx` 与正式请求一致 | 参数不一致会触发 Ollama 重新加载，预热失效 |
| 重建索引 | 清空片段后按原始文件重跑 | 换嵌入模型后维度变化，只能重建 |
| 前端依赖 | 无框架、无 CDN、自写 Markdown 渲染 | 运行期完全离线；先转义再生成白名单标签，避免 XSS |

## 7. 并发与一致性

- SQLite 单连接、所有读写串行；WAL 模式。
- 入库线程池固定 2 线程，队列 8；同一请求内多文件顺序处理。
- 向量库 `ConcurrentHashMap` + 写库后更新内存；重建时先清空。
- 长任务（入库、重建）与请求线程解耦，HTTP 不阻塞。

## 8. 失败与恢复

| 阶段 | 失败处理 |
|---|---|
| 上传校验 | 请求级 4xx，不产生记录 |
| 落盘/注册 | 返回 500，前端提示重试 |
| 解析 | 文档标记 FAILED，保留原始文件，可重试 |
| 嵌入 | 清理该文档已写入片段，标记 FAILED |
| 生成 | SSE `error` 事件；已生成内容保留 |
| 索引损坏/维度不符 | 健康检查 DEGRADED，提示重建 |

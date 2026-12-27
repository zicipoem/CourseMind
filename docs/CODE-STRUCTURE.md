# 代码结构说明

> 目标：拿到这份文档，能在 10 分钟内知道「哪个功能在哪个包、一次请求经过哪些类、改哪里不会影响别处」。

## 1. 顶层目录

```text
CourseMind/
├── pom.xml                     Maven 构建；Spring Boot 3.3.5 + LangChain4j + PDFBox/POI + SQLite
├── README.md                   项目门面
├── run.bat                     Windows 启动脚本（UTF-8 参数）
├── .gitignore                  target / data
├── docs/                       文档（见 docs/INDEX.md）
├── src/
│   ├── main/java/com/coursemind/
│   └── main/resources/         application.yml + static 前端
├── data/                       运行期生成，不入库
│   ├── coursemind.db
│   └── uploads/{docId}/original.<ext>
└── target/                     构建产物，不入库
```

## 2. 后端包结构

```text
com.coursemind
├── CourseMindApplication.java        @SpringBootApplication + @ConfigurationPropertiesScan
│
├── config/                           配置与装配（8 个）
│   ├── AppProperties.java            app.*：数据目录、扩展名白名单、单文件/单请求大小
│   ├── OllamaProperties.java         ollama.*：地址、模型名、维度、超时、生成参数
│   ├── RagProperties.java            rag.*：切片、TopK、阈值、相对分差、历史轮数
│   ├── LangChain4jConfig.java        三个 Bean：EmbeddingModel / ChatModel / StreamingChatModel
│   ├── StorageConfig.java            Db + SqliteVectorStore Bean；启动建表
│   ├── AsyncConfig.java              ingestExecutor（2 线程）+ streamExecutor（4–8 线程）
│   ├── WebConfig.java                JSON 响应显式 UTF-8
│   └── WarmupService.java            启动预热嵌入与对话模型
│
├── common/                           横切关注点（5 个）
│   ├── ErrorCode.java                全部错误码枚举
│   ├── BusinessException.java        业务异常（code + message + hint）
│   ├── ApiError.java                 统一错误响应体
│   ├── GlobalExceptionHandler.java   业务异常/上传超限/非法 JSON/兜底 → HTTP 状态
│   └── RequestIdFilter.java          X-Request-Id + MDC，贯穿日志
│
├── db/                               SQLite 基础设施（3 个）
│   ├── Db.java                       单连接、query/inTx、重入同步
│   ├── Schema.java                   建表 DDL + WAL + 外键
│   └── SqlWork.java                  允许抛 SQLException 的回调
│
├── document/                         文档域（8 + 5 dto + 11 ingest + 2 chunk）
│   ├── DocumentController.java       /api/documents/*：上传、列表、详情、重试、删除、原文件
│   ├── DocumentService.java          上传编排：校验、SHA-256、去重、落盘、登记、提交异步
│   ├── IngestService.java            入库流水线：解析→切片→嵌入→写向量→更新状态
│   ├── ReindexService.java           清空片段后按原始文件全量重建
│   ├── DocumentRegistry.java         document 表读写接口
│   ├── JdbcDocumentRegistry.java     SQLite 实现
│   ├── DocumentRecord.java           文档元数据 record
│   ├── DocumentStatus.java           QUEUED/PARSING/CHUNKING/EMBEDDING/READY/FAILED
│   ├── dto/
│   │   ├── UploadItem.java           单个文件的上传结果
│   │   ├── UploadResponse.java       items[]
│   │   ├── DocumentView.java         列表项
│   │   ├── DocumentListResponse.java items + total + totalChunks
│   │   └── DocumentError.java        code + message
│   ├── ingest/
│   │   ├── DocumentParser.java       解析器接口：supports(ext) / parse(path)
│   │   ├── ParsedDocument.java       单元列表
│   │   ├── ParsedUnit.java           locator + text
│   │   ├── ParserRegistry.java       按扩展名选解析器
│   │   ├── TextCleaner.java          换行/BOM/零宽字符/空行归一
│   │   ├── TextParser.java           txt / md
│   │   ├── PdfParser.java            PDFBox，逐页
│   │   ├── PptxParser.java           XSLF，逐张幻灯片
│   │   ├── PptParser.java            HSLF，老 .ppt
│   │   ├── DocxParser.java           XWPF，段落 + 表格行
│   │   └── DocParser.java            HWPF，老 .doc
│   └── chunk/
│       ├── TextChunker.java          句界切片、重叠、尾块合并、页边界
│       └── Chunk.java                text + locator + index
│
├── vector/                           向量域（8 个）
│   ├── VectorStore.java              接口：addAll / search / removeByDocument / clear / size
│   ├── SqliteVectorStore.java        内存索引 + SQLite 持久化 + 余弦检索
│   ├── InMemoryVectorStore.java      单测用
│   ├── Segment.java                  向量 + 文本 + 归属文档 + locator
│   ├── Hit.java                      segment + score
│   ├── Locator.java                  page / slide / paragraph(start,end)
│   ├── VectorCodec.java              float[] ↔ float32 小端 BLOB
│   └── Cosine.java                   余弦 + 分数归一化 (cos+1)/2
│
├── rag/                              问答域（6 + 5 dto）
│   ├── RagController.java            /api/rag/ask 与 /ask/stream
│   ├── RagService.java               校验、检索、Prompt、同步/流式、usage
│   ├── Retriever.java                阈值 + 相对分差 + 每文档限流 + 相邻去重
│   ├── PromptBuilder.java            system + 历史 + 带编号资料
│   ├── AnswerPostProcessor.java     去 <think>、清理越界引用、空答案兜底
│   ├── SseStreamer.java              sources/token/done/error 事件
│   └── dto/
│       ├── AskRequest.java           question + documentIds + history
│       ├── HistoryMessage.java       role + content
│       ├── SourceRef.java            引用：文件名、locator、片段、分数
│       ├── Usage.java                检索/首字/总耗时/token
│       └── AskResponse.java          answer + sources + noContext + usage + engine
│
├── ai/                               外部 API 可选兜底（4 个）
│   ├── AiSettings.java               auto/local/external、地址、密钥、模型名
│   ├── AiSettingsService.java        读写 data/ai-settings.json、密钥脱敏
│   ├── AiSettingsController.java     GET/PUT /api/ai/settings、测试连接、清密钥
│   └── ExternalChatClient.java       OpenAI 兼容聊天客户端（同步 + 流式）
│
├── study/                            考试信息与每日任务（5 个）
│   ├── StudyController.java          GET/PUT/DELETE /api/exam、/api/tasks
│   ├── StudyService.java             考试信息校验、任务增删改、统计
│   ├── StudyRepository.java          exam_info / study_task 读写
│   ├── ExamInfo.java                 考试名称、日期、时间、地点、座位、备注
│   └── StudyTask.java                每日任务
│
├── health/                           健康检查（2 个）
│   ├── HealthController.java         GET /api/health
│   └── HealthService.java            Ollama 可达/版本/模型、索引、预热、重建状态
│
└── admin/                            管理接口（1 个）
    └── AdminController.java          POST /api/admin/reindex
```

## 3. 包之间的依赖方向

```text
        ┌──────────────┐
        │  controller  │  document / rag / health / admin
        └──────┬───────┘
               ▼
        ┌──────────────┐
        │   service    │  DocumentService / IngestService / RagService / ReindexService
        └──┬────┬───┬──┘
           │    │   │
           ▼    ▼   ▼
   ┌────────┐ ┌────────┐ ┌────────┐
   │ registry│ │ vector │ │ parser │
   └───┬────┘ └───┬────┘ └───┬────┘
       │          │          │
       └──────────┴──────────┘
                  ▼
              ┌──────┐
              │  db  │
              └──────┘

config 负责把以上对象装配成 Bean；common 被所有层引用。
document → vector（Segment/Locator/VectorStore）
rag      → document（Registry 查文件名）+ vector
study    → db（exam_info / study_task），不依赖 RAG
vector   ✗ 不依赖 document/rag/study
```

**没有循环依赖**：`vector` 是最底层的领域包，`rag` 只在上层组合。

## 4. 一次上传经过哪些类

```text
POST /api/documents/upload
  │
  ├─ DocumentController.upload(files)
  │     └─ DocumentService.upload
  │           ├─ validateSizes()                单文件 50MB / 总 200MB
  │           └─ handleOne(file) × N
  │                 ├─ sanitizeName / extensionOf
  │                 ├─ sha256(file)
  │                 ├─ registry.findBySha()      命中 READY → 直接复用
  │                 ├─ Files.copy → data/uploads/{docId}/original.ext
  │                 ├─ registry.insert(QUEUED)
  │                 └─ ingestService.submit(id, path, ext)   ← 立即返回 202
  │
  └─ IngestService.submit → ingestExecutor（2 线程）
        └─ ingest()
              ├─ registry.updateStatus(PARSING, 5)
              ├─ ParserRegistry.forExt(ext) → PdfParser / PptxParser / ...
              ├─ TextChunker.chunk(parsed, rag)
              ├─ registry.updateStatus(CHUNKING, 10)
              ├─ embeddingModel.embedAll(每批 16 块)
              ├─ vectorStore.addAll(segments)     ← 写库 + 更新内存
              ├─ registry.updateReady(pageCount, chunkCount, model, dim)
              └─ 异常：vectorStore.removeByDocument + updateStatus(FAILED)
```

前端每 800ms 调 `GET /api/documents/{id}` 看 `status/progress`。

## 5. 一次问答经过哪些类

```text
POST /api/rag/ask/stream
  │
  ├─ RagController.stream
  │     └─ RagService.stream
  │           ├─ validate(question)              空/超长直接 400（请求线程）
  │           ├─ new SseEmitter(300s)
  │           └─ streamExecutor.execute(doStream)
  │
  └─ doStream()
        ├─ Retriever.retrieve(query, docIds)
        │     ├─ embeddingModel.embed(question)
        │     ├─ vectorStore.search(qv, overFetch)
        │     └─ 过滤：minScore → 相对分差 → 每文档 2 条 → 相邻块去重 → 上下文截断
        ├─ SseStreamer.sources(...)                ← 先给引用
        ├─ PromptBuilder.build(question, history, sources)
        ├─ streamingChatModel.chat(messages, handler)
        │     ├─ onPartialResponse → SseStreamer.token
        │     ├─ onCompleteResponse → AnswerPostProcessor.clean → SseStreamer.done
        │     └─ onError → SseStreamer.error
        └─ emitter.complete()
```

同步接口 `RagService.ask` 复用同一套 `Retriever`、`PromptBuilder`、`AnswerPostProcessor`，只是把流式模型换成 `ChatModel.chat`。

## 6. 数据与线程

### 数据

| 位置 | 内容 |
|---|---|
| `data/coursemind.db` | `document` 元数据、`segment` 文本 + 向量 BLOB、`meta` 模型/维度 |
| 堆内 `ConcurrentHashMap` | 启动时从 `segment` 全量加载，检索走内存 |
| `data/uploads/{docId}/` | 原始课件，用于删除、重建、查看原文 |

### 线程

| 线程池 | 配置 | 用途 |
|---|---|---|
| Tomcat 请求线程 | 默认 | HTTP 请求、SSE 连接 |
| `ingestExecutor` | core 2 / max 2 / queue 8 | 解析与嵌入，避免大文件阻塞请求 |
| `streamExecutor` | core 4 / max 8 / queue 50 | SSE 生成任务、启动预热 |
| Ollama | 外部进程 | 嵌入与对话推理 |

## 7. 前端结构

```text
src/main/resources/static/
├── index.html            首页
├── upload.html           课件管理
├── chat.html             问答
├── plan.html             每日任务
├── exam.html             考试信息
├── css/app.css           全站样式（变量 + 布局 + 组件 + 响应式）
└── js/
    ├── api.js            fetch/XHR 封装、ApiError、上传进度
    ├── sse.js            POST + ReadableStream 解析 SSE
    ├── ui.js             DOM 工具、toast、徽标、来源卡片、健康灯
    ├── format.js         安全 Markdown 渲染（先转义，再白名单标签）
    ├── home.js           首页统计、考试倒计时、今日任务
    ├── upload.js         上传队列、两段进度、轮询、删除/重试
    ├── chat.js           对话状态机、流式渲染、历史、新对话
    ├── exam.js           考试时间计算与每秒倒计时
    ├── exam-page.js      考试信息表单、保存与倒计时预览
    └── plan.js           每日任务增删改与进度
```

依赖关系：

```text
home.js      → api.js, ui.js, exam.js
upload.js    → api.js, ui.js
chat.js      → api.js, sse.js, format.js, ui.js
plan.js      → api.js, ui.js, exam.js
exam-page.js → api.js, ui.js, exam.js
```

无构建工具，浏览器原生 ES Module；所有资源本地，运行期零外网。

## 8. 改代码时去哪里

| 需求 | 改哪里 | 不需要动 |
|---|---|---|
| 新增一种课件格式 | 新建 `DocumentParser` 实现，标 `@Component`，实现 `supports/parse` | `ParserRegistry`、上传接口、前端 |
| 调整切片大小/重叠 | `application.yml` 的 `rag.chunk-*`；必要时 `TextChunker` | 解析器、向量库 |
| 调整检索数量/阈值 | `rag.max-results/min-score/relative-gap`；逻辑在 `Retriever` | Controller、前端 |
| 换对话模型 | `ollama.chat-model`，重启 | 向量、索引 |
| 换嵌入模型 | `ollama.embedding-model` + `embedding-dim`，重启后 `POST /api/admin/reindex` | 解析、前端 |
| 新增接口 | 对应 `*Controller` + Service + dto；异常抛 `BusinessException` | 存储层 |
| 改引用展示 | `SourceRef` 字段 + `static/js/ui.js` 的 `sourceCard` | 后端检索 |
| 改页面样式 | `static/css/app.css` | Java |
| 新增健康指标 | `HealthService` + `HealthResponse` 字段 | 前端（按需渲染） |

## 9. 建议阅读顺序

1. `CourseMindApplication` → 知道包扫描与配置绑定。
2. `config/*` → 知道模型、线程池、数据目录怎么来。
3. `db/Schema` → 知道核心表与考试/任务表。
4. `document/ingest` + `chunk` → 知道文件怎么变片段。
5. `vector/SqliteVectorStore` → 知道向量怎么存、怎么查。
6. `document/IngestService` → 把前面串成入库流水线。
7. `rag/Retriever` + `RagService` → 问答主流程。
8. `DocumentController` / `RagController` → 对外契约。
9. `static/js/chat.js` → 前端如何消费 SSE。

## 10. 规模

| 部分 | 文件数 | 行数 |
|---|---|---|
| 后端主代码 | 70 | 约 3500 |
| 前端 | 5 HTML + 10 JS + 1 CSS | 约 2360 |
| 文档 | 11 份 Markdown + 2 份 docx | — |

代码组织遵循「按功能分包」：`document`、`vector`、`rag` 各自闭环，跨包只通过接口与 record 交互，便于论文分章节描述，也便于单独测试。

# CourseMind

基于本地大模型的个人课程知识库问答系统：上传本学期课件 → 本地解析、切片、向量化 → 自然语言提问 → 返回带原文出处的回答。**默认运行期完全离线，资料不出本机；也可在右上角配置外部 API 作为可选兜底。**

> 毕业设计项目 · Java 17 + Spring Boot 3 + LangChain4j + Ollama + SQLite

---

## 功能

- **7 种格式**：PDF、PPT、PPTX、DOC、DOCX、Markdown、TXT；`.ppt/.doc` 为尽力解析。
- **异步入库**：上传立即返回，后台解析与向量化，前端轮询进度。
- **本地 RAG**：`bge-m3` 嵌入 + `qwen2.5:3b` 生成，检索 Top-K 后拼中文 Prompt。
- **外部 API 兜底（可选）**：点击右上角「本地模型就绪」胶囊，在弹窗中填写兼容 OpenAI 的接口地址、API Key 与模型名；本地模型优先，本地不可用时自动改走外部 API。检索优先使用本地 `bge-m3`，Ollama 未启动时自动降级为本地关键词检索。
- **流式回答**：SSE 逐 token 推送，首字通常在 1 秒内（预热后）。
- **来源可追溯**：文件名 + 页码 / 幻灯片号 / 段落区间 + 相似度，PDF 可跳到对应页。
- **多轮对话**：最近 3 轮进 Prompt，指代问题自动扩展检索 query。
- **可控幻觉**：检索为空时不调用模型，直接回答「根据已有资料无法回答」。
- **持久化**：SQLite 存储文档、片段与向量，重启不丢；支持重建索引。
- **去重与重试**：SHA-256 判重；失败文档可一键重试。
- **考试与每日任务**：首页显示考试基本信息、实时倒计时和今日任务；考试信息在 `/exam.html` 维护，每日任务在 `/plan.html` 单独一页按日期添加/完成。
- **顶部导航**：每日任务和考试信息直接放在顶部导航，首页、课件、问答页均可一键切换。

## 技术栈

| 层       | 选型                                         |
| ------- | ------------------------------------------ |
| 后端      | Java 17、Spring Boot 3.3.5、Spring MVC       |
| LLM 客户端 | LangChain4j 1.0.0-beta5（仅 Ollama 客户端）      |
| 模型      | Ollama：`bge-m3`（1024 维）、`qwen2.5:3b`       |
| 文档解析    | PDFBox 3.0.3、POI 5.3.0（ooxml + scratchpad） |
| 存储      | SQLite（`sqlite-jdbc`），单文件                  |
| 前端      | 原生 HTML/CSS/ES Module，无构建、无 CDN            |

## 环境要求

- JDK 17+
- Maven 3.9+
- Ollama（本机 `127.0.0.1:11434`）
- 内存 16GB 起（3B 模型 + 嵌入模型约 5–6GB）
- 端口 8080 空闲

## 快速开始

```powershell
# 1. 准备模型（只需一次，需要网络）
ollama pull bge-m3
ollama pull qwen2.5:3b

# 2. 构建（首次会下载依赖）
mvn clean package

# 3. 启动
java -jar target\course-rag-0.1.0.jar
```

浏览器打开 <http://127.0.0.1:8080>。Windows 也可以直接双击 `run.bat`。

启动后会自动预热嵌入模型与对话模型，日志出现 `预热完成` 后提问最快。

## 使用流程

1. **课件页**：拖入 PDF / PPT / Word / Markdown / TXT，等待状态变为「已入库」。
2. **问答页**：左侧勾选参与检索的课件（默认全选）。
3. 输入问题，Enter 发送；回答逐字出现，下方展开「来源」。
4. 点击「查看原文」，PDF 会跳到对应页码；其他格式下载原文件。
5. 追问时自动携带最近 3 轮上下文；「新对话」清空历史。

## 目录结构

```text
CourseMind/
├── pom.xml
├── run.bat
├── docs/                        # API / 架构 / 部署 / 测试文档
├── data/                        # 运行期生成（gitignore）
│   ├── coursemind.db            # 文档 + 片段 + 向量
│   └── uploads/{docId}/original.<ext>
├── src/main/java/com/coursemind/
│   ├── config/                  # 配置、模型客户端、线程池、预热
│   ├── common/                  # 错误码、统一异常、请求 id
│   ├── db/                      # SQLite 连接与建表
│   ├── document/                # 上传、解析、切片、入库、重建
│   ├── vector/                  # 向量存储与余弦检索
│   ├── rag/                     # 检索、Prompt、流式问答
│   ├── study/                   # 考试信息与每日任务
│   ├── health/                  # 健康检查
│   └── admin/                   # 重建索引接口
├── src/main/resources/
│   ├── application.yml
│   └── static/                  # index / upload / chat / plan / exam 五页
└── target/                      # 构建产物（gitignore）
```

## 配置

`src/main/resources/application.yml` 主要项：

| 配置 | 默认值 | 说明 |
|---|---|---|
| `server.port` | `8080` | 服务端口 |
| `server.address` | `127.0.0.1` | 只监听本机 |
| `app.data-dir` | `./data` | 数据目录 |
| `app.max-file-size-mb` | `50` | 单文件上限 |
| `app.max-request-size-mb` | `200` | 单次请求上限 |
| `ollama.base-url` | `http://127.0.0.1:11434` | Ollama 地址 |
| `ollama.chat-model` | `qwen2.5:3b` | 对话模型 |
| `ollama.embedding-model` | `bge-m3` | 嵌入模型 |
| `ollama.embedding-dim` | `1024` | 向量维度，换模型时同步改 |
| `rag.chunk-size` | `500` | 切片目标字数 |
| `rag.chunk-overlap` | `50` | 重叠字数 |
| `rag.min-score` | `0.68` | 绝对相似度阈值 |
| `rag.relative-gap` | `0.10` | 与最高分的相对分差 |
| `rag.max-results` | `5` | 最多引用片段数 |

## 外部 API（可选）

点击任意页面右上角的状态胶囊（如「本地模型就绪」），会打开「AI 设置」弹窗：

- **回答方式**：`自动（本地优先）` / `仅本地模型` / `仅外部 API`；
- **接口地址**：OpenAI 兼容地址，例如 `https://api.deepseek.com/v1`，程序会自动拼接 `/chat/completions`；
- **API Key** 与 **模型名**（如 `deepseek-chat`、`qwen-plus`）；
- **测试连接** 会发送一条很短的消息验证地址、密钥与模型名。

路由规则：

1. 默认 `auto`：每次提问先调用本地 Ollama 对话模型；本地调用失败且尚未输出内容时，自动改用外部 API；
2. 本地模型恢复后，下一次请求仍然优先本地；
3. 流式回答一旦已经输出 token，中途失败不会擅自切换到外部 API，而是提示重试，避免两段答案拼接；
4. 外部 API 只替换「答案生成」环节，检索始终在本机完成：正常情况下用 `bge-m3` 向量检索；Ollama 完全不可用时自动降级为本地关键词检索，仍可把命中的课件片段交给外部 API 生成答案，只是召回质量会下降。完整课件不会上传，但问题、最近对话与命中的片段会发送给外部服务商，请自行评估隐私。

配置保存在本机 `data/ai-settings.json`（已 gitignore）；API Key 只保存在后端，页面读取时只显示 `****` 加末四位。换供应商只需改弹窗里的三项配置，不用改代码。

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/documents/upload` | 上传课件（multipart，字段 `files`） |
| GET | `/api/documents` | 课件列表 |
| GET | `/api/documents/{id}` | 课件详情（轮询用） |
| POST | `/api/documents/{id}/retry` | 重试失败文档 |
| DELETE | `/api/documents/{id}` | 删除课件与索引 |
| GET | `/api/documents/{id}/file` | 原始文件 |
| POST | `/api/rag/ask` | 同步问答 |
| POST | `/api/rag/ask/stream` | SSE 流式问答 |
| GET | `/api/exam` | 读取考试信息，未设置返回 204 |
| PUT | `/api/exam` | 保存 / 更新考试信息 |
| DELETE | `/api/exam` | 清除考试信息 |
| GET | `/api/tasks?date=` | 指定日期的任务与统计 |
| POST | `/api/tasks` | 新增每日任务 |
| PATCH | `/api/tasks/{id}` | 完成 / 取消 / 修改任务 |
| DELETE | `/api/tasks/{id}` | 删除任务 |
| GET | `/api/health` | 健康检查 |
| GET | `/api/ai/settings` | 读取外部 API 配置（密钥脱敏） |
| PUT | `/api/ai/settings` | 保存配置；`apiKey` 留空表示保留已保存的密钥 |
| DELETE | `/api/ai/settings/key` | 清除已保存的 API Key |
| POST | `/api/ai/test` | 测试外部 API 连接 |
| POST | `/api/admin/reindex` | 重建索引 |

完整请求/响应示例见 [docs/API.md](docs/API.md)。

## 数据与持久化

- `data/coursemind.db`：`document`、`segment`、`meta` 三张核心表；向量以 float32 BLOB 存储；考试与任务使用 `exam_info`、`study_task`。
- `data/ai-settings.json`：外部 API 配置（回答方式、接口地址、模型名、API Key），只保存在本机。
- `data/uploads/{docId}/`：原始课件，用于删除、重建索引和「查看原文」。
- 启动时全量加载向量到内存做暴力余弦检索；1 万片段约 10ms。
- 换嵌入模型后：修改 `ollama.embedding-model` 与 `embedding-dim`，调用 `POST /api/admin/reindex`，健康检查会显示重建进度。

## 离线部署

运行期不需要外网，但**首次构建和首次拉模型需要网络**。

1. 目标机安装同版本 Ollama。
2. 把源机 `C:\Users\<用户>\.ollama\models` 整个目录拷到目标机同一路径（或设置 `OLLAMA_MODELS`）。
3. 拷贝 `target/course-rag-0.1.0.jar` 和可选的 `data/`。
4. 断网启动，访问 `/api/health` 确认 `status=UP`。

详见 [docs/DEPLOY.md](docs/DEPLOY.md)。

## 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 启动报 8080 被占用 | 端口冲突 | 停止占用进程，或改 `server.port` |
| health 为 DOWN | Ollama 未启动 | 运行 `ollama serve` |
| health 为 DEGRADED，模型未就绪 | 模型没 pull | `ollama pull bge-m3` / `ollama pull qwen2.5:3b` |
| 上传后 FAILED：`DOCUMENT_EMPTY` | 扫描件 / 图片型 PPT | 本期不做 OCR，换有文字层的文件 |
| 上传后 FAILED：`DOCUMENT_PARSE_FAILED` | 文件损坏或加密 | 解密或重新导出 |
| 换模型后检索为空 | 向量维度不一致 | 调用重建索引接口 |
| 第一个问题很慢 | 模型冷加载 | 等日志出现「预热完成」再问 |

## 已知限制

1. 不支持扫描件与图片型课件的 OCR。
2. `.doc` / `.ppt` 为尽力解析，复杂版式可能丢内容。
3. 3B 模型偶有冗余表述；对质量要求高可换 7B，但 CPU 上会超过 20 秒。
4. 单用户、无登录，仅监听本机。
5. 前端 Markdown 渲染为自写子集（标题、列表、加粗、代码、链接），不支持表格。
6. `min-score` / `relative-gap` 目前是经验值，建议用真实课程问题再标定一次。

## 文档

- [文档索引](docs/INDEX.md) —— 全部文档的导航与阅读顺序
- [接口文档](docs/API.md)
- [架构说明](docs/ARCHITECTURE.md)
- [项目解析](docs/PROJECT-ANALYSIS.md)
- [代码结构](docs/CODE-STRUCTURE.md)
- [部署说明](docs/DEPLOY.md)
- [测试计划](docs/TEST-PLAN.md)

**设计文档**

- [系统设计方案 v2](docs/design/系统设计方案-v2.md) —— 为什么这样设计
- [实现规格书 v3](docs/design/实现规格书-v3.md) —— 生成代码时的文件/类/算法规格
- [历史方案 v1](docs/design/系统设计方案-v1.md)

> 课题材料（任务书、开题报告、毕业论文）与答辩 PPT 属于个人材料，不包含在本仓库中。

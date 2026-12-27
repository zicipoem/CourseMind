# 部署说明

## 1. 环境

| 项 | 要求 |
|---|---|
| 操作系统 | Windows 10/11（开发与演示环境） |
| JDK | 17+ |
| Maven | 3.9+（仅构建需要） |
| Ollama | 与本机模型版本一致 |
| 内存 | 16GB 起 |
| 磁盘 | 模型约 3.1GB + 数据目录 |
| 端口 | 8080（应用）、11434（Ollama） |

应用只监听 `127.0.0.1`，默认不对外网开放。

## 2. 准备模型

```powershell
ollama pull bge-m3
ollama pull qwen2.5:3b
ollama list
```

`bge-m3` 约 1.2GB，`qwen2.5:3b` 约 1.9GB。首次拉取需要网络，之后离线可用。

## 3. 构建

```powershell
mvn -DskipTests package
```

产物：`target/course-rag-0.1.0.jar`（Spring Boot 可执行 jar，内含前端静态资源）。

首次构建会从 Maven 中央仓库下载依赖（需要网络），之后可复用本机 `~/.m2` 缓存。

## 4. 运行

```powershell
java -jar target\course-rag-0.1.0.jar
```

或双击 `run.bat`（已设置 UTF-8 参数）。

启动后：

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health
```

期望 `status=UP`，`ollama.reachable=true`，两个模型 `*Ready=true`。
日志出现「预热完成」后，第一个问题也能在 1 秒左右出字。

## 5. 数据目录

首次启动自动创建：

```text
data/
├── coursemind.db          # 文档、片段、向量、meta
└── uploads/{docId}/       # 原始课件
```

- 修改位置：`app.data-dir`。
- 备份：停止应用后复制整个 `data/`。
- 迁移：把 `data/` 拷到新机器同一相对位置即可。
- 重置：停止应用，删除 `data/`，重启后为空库。

## 6. 离线部署（答辩机房）

运行期不需要外网；**构建和首次拉模型需要**。完全离线机器的步骤如下。

### 6.1 在联网机器准备

```powershell
ollama pull bge-m3
ollama pull qwen2.5:3b
mvn -DskipTests package
```

准备：

1. `target/course-rag-0.1.0.jar`
2. Ollama 安装包（版本与源机一致）
3. 模型目录：`C:\Users\<用户>\.ollama\models`
4. 可选：已入库的 `data/`（带上可免去现场重新入库）

### 6.2 目标机器安装

1. 安装同版本 Ollama。
2. 把 `models` 目录复制到目标机 `C:\Users\<目标用户>\.ollama\models`。
   路径不同时设置环境变量：

   ```powershell
   setx OLLAMA_MODELS "D:\ollama-models"
   ```

3. 启动 Ollama，执行 `ollama list` 确认两个模型可见。
4. 复制 jar（和可选的 `data/`），运行：

   ```powershell
   java -jar course-rag-0.1.0.jar
   ```

5. 断网访问 `http://127.0.0.1:8080`，确认 health 为 UP。

### 6.3 模型体积参考

| 模型 | 体积 |
|---|---|
| `bge-m3` | 1.2GB |
| `qwen2.5:3b` | 1.9GB |
| `qwen2.5:7b`（可选） | 4.7GB |

U 盘/移动硬盘预留 10GB 比较稳妥。

## 7. 换模型

### 7.1 换对话模型

修改 `application.yml`：

```yaml
ollama:
  chat-model: qwen2.5:7b
```

重启即可；向量不受影响，无需重建。

7B 在 CPU 上生成会明显变慢（可能超过 20 秒），演示时建议仍用 3B。

### 7.2 换嵌入模型

嵌入模型决定向量维度，必须重建索引：

1. 修改：

   ```yaml
   ollama:
     embedding-model: nomic-embed-text
     embedding-dim: 768
   ```

2. 重启应用。健康检查会显示 `DEGRADED`、`index.compatible=false`。
3. 调用重建：

   ```powershell
   Invoke-RestMethod -Method Post http://127.0.0.1:8080/api/admin/reindex
   ```

4. 轮询 `/api/health` 的 `reindex.running`，直到 `done == total`。

重建按原始文件重新解析、嵌入，耗时与文档量成正比。

## 8. 端口与防火墙

- 改端口：`server.port`。
- 应用默认绑定 `127.0.0.1`，局域网无法访问；如需演示投屏，建议在本机浏览器打开，不要改绑定。
- Ollama 默认监听 `127.0.0.1:11434`，无需对外开放。

## 9. 演示前检查清单

- [ ] `ollama list` 能看到 `bge-m3` 和 `qwen2.5:3b`
- [ ] `ollama ps` 显示模型已加载（或刚预热过）
- [ ] `GET /api/health` 返回 `UP`
- [ ] 课件页至少 3 份 READY 文档
- [ ] 问答页能正常出字、来源可展开、PDF 能跳页
- [ ] 断网后重复一次问答
- [ ] 浏览器缩放 100%，分辨率 1280×720 以上

## 10. 常见故障

| 现象 | 处理 |
|---|---|
| `Port 8080 was already in use` | `Get-NetTCPConnection -LocalPort 8080` 找到进程并停止，或改端口 |
| health DOWN | 启动 Ollama：`ollama serve` |
| health DEGRADED，模型未就绪 | 重新 `ollama pull` |
| health DEGRADED，`compatible=false` | 换过嵌入模型，执行重建索引 |
| 上传后 FAILED `DOCUMENT_EMPTY` | 扫描件/图片型课件，换文本版 |
| 首个问题很慢 | 等待启动预热完成，或手动问一次简单问题 |
| 中文日志乱码 | 用 `run.bat` 启动（带 `-Dfile.encoding=UTF-8`） |
| 重建后检索为空 | 确认 `reindex.done == total`，且文档状态 READY |
| 页面样式错乱 / 新功能没显示 | 浏览器缓存了旧 CSS/JS，按 `Ctrl+F5` 强制刷新；服务端已对静态资源设置 `no-store` |

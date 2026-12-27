package com.coursemind.rag.dto;

import java.util.List;

/**
 * 问答响应。
 *
 * @param engine 生成本次答案的引擎：local（本地 Ollama）、external（外部 API）、none（未调用模型）
 */
public record AskResponse(String answer, List<SourceRef> sources, boolean noContext, Usage usage, String engine) {
}

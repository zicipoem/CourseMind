package com.coursemind.rag.dto;

import java.util.List;

/**
 * 提问请求。
 *
 * @param question    用户问题，1-500 字
 * @param documentIds 限定检索的文档，null 或空表示全库
 * @param history     最近几轮对话
 */
public record AskRequest(String question, List<String> documentIds, List<HistoryMessage> history) {
}

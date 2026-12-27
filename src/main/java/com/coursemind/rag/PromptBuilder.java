package com.coursemind.rag;

import com.coursemind.rag.dto.HistoryMessage;
import com.coursemind.rag.dto.SourceRef;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 构造中文 RAG 提示词。
 */
@Component
public class PromptBuilder {

    static final String SYSTEM = """
            你是课程学习助手。只能依据下面【参考资料】回答，不要使用资料以外的知识。

            规则：
            1. 资料不足时，回答「根据已有资料无法回答」，并说明缺少什么信息，不要猜测。
            2. 引用资料时在句末标注编号，如 [1][2]；编号必须来自参考资料，不要虚构。
            3. 先给结论，再分点说明；回答控制在 250 字以内，用户要求展开时除外。
            4. 若不同资料存在冲突，请指出冲突点。
            """;

    public List<ChatMessage> build(String question, List<HistoryMessage> history, List<SourceRef> sources) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(SYSTEM));
        for (HistoryMessage item : history) {
            if (item == null || item.content() == null || item.content().isBlank()) {
                continue;
            }
            if ("assistant".equalsIgnoreCase(item.role())) {
                messages.add(AiMessage.from(item.content()));
            } else {
                messages.add(UserMessage.from(item.content()));
            }
        }
        messages.add(UserMessage.from(userPrompt(question, sources)));
        return messages;
    }

    private String userPrompt(String question, List<SourceRef> sources) {
        StringBuilder sb = new StringBuilder();
        sb.append("【参考资料】\n");
        for (SourceRef source : sources) {
            sb.append('[').append(source.index()).append("] 《")
                    .append(source.filename()).append("》 ")
                    .append(source.locator().display()).append('\n')
                    .append(source.snippet()).append("\n\n");
        }
        sb.append("用户问题：").append(question);
        return sb.toString();
    }
}

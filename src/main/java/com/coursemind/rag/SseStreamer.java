package com.coursemind.rag;

import com.coursemind.rag.dto.AskResponse;
import com.coursemind.rag.dto.SourceRef;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 事件发送器。发送失败（客户端断开）时返回 false，由调用方决定是否继续。
 */
@Component
public class SseStreamer {

    public boolean sources(SseEmitter emitter, List<SourceRef> sources, boolean noContext) {
        return send(emitter, "sources", Map.of("sources", sources, "noContext", noContext));
    }

    public boolean token(SseEmitter emitter, String text) {
        return send(emitter, "token", Map.of("text", text));
    }

    public boolean done(SseEmitter emitter, AskResponse response) {
        return send(emitter, "done", response);
    }

    public boolean error(SseEmitter emitter, String code, String message, String hint, String requestId) {
        return send(emitter, "error", Map.of(
                "code", code,
                "message", message,
                "hint", hint == null ? "" : hint,
                "requestId", requestId == null ? "" : requestId));
    }

    private boolean send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
            return true;
        } catch (IOException | IllegalStateException e) {
            return false;
        }
    }
}

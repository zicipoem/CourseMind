package com.coursemind.rag;

import com.coursemind.ai.AiSettings;
import com.coursemind.ai.AiSettingsService;
import com.coursemind.ai.ExternalChatClient;
import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.common.RequestIdFilter;
import com.coursemind.config.RagProperties;
import com.coursemind.document.DocumentRecord;
import com.coursemind.document.DocumentRegistry;
import com.coursemind.rag.dto.AskRequest;
import com.coursemind.rag.dto.AskResponse;
import com.coursemind.rag.dto.HistoryMessage;
import com.coursemind.rag.dto.SourceRef;
import com.coursemind.rag.dto.Usage;
import com.coursemind.vector.Hit;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 问答服务：检索 → 拼 Prompt → 本地模型优先，本地不可用时调用外部 API → 组装答案与来源。
 * <p>同步接口用于评测/curl，流式接口用于页面。</p>
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);
    private static final long STREAM_TIMEOUT_MS = 300_000L;

    private final Retriever retriever;
    private final PromptBuilder promptBuilder;
    private final AnswerPostProcessor postProcessor;
    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final SseStreamer streamer;
    private final DocumentRegistry registry;
    private final RagProperties rag;
    private final Executor streamExecutor;
    private final AiSettingsService aiSettings;
    private final ExternalChatClient externalChatClient;

    public RagService(Retriever retriever, PromptBuilder promptBuilder, AnswerPostProcessor postProcessor,
                      ChatModel chatModel, StreamingChatModel streamingChatModel, SseStreamer streamer,
                      DocumentRegistry registry, RagProperties rag,
                      @Qualifier("streamExecutor") Executor streamExecutor,
                      AiSettingsService aiSettings, ExternalChatClient externalChatClient) {
        this.retriever = retriever;
        this.promptBuilder = promptBuilder;
        this.postProcessor = postProcessor;
        this.chatModel = chatModel;
        this.streamingChatModel = streamingChatModel;
        this.streamer = streamer;
        this.registry = registry;
        this.rag = rag;
        this.streamExecutor = streamExecutor;
        this.aiSettings = aiSettings;
        this.externalChatClient = externalChatClient;
    }

    public AskResponse ask(AskRequest request) {
        String question = validate(request);
        Set<String> documentIds = toDocumentIds(request.documentIds());
        List<HistoryMessage> history = trimHistory(request.history());

        long start = System.nanoTime();
        List<Hit> hits = retriever.retrieve(retrievalQuery(question, history), documentIds);
        long retrievedMs = elapsedMs(start);

        if (hits.isEmpty()) {
            return new AskResponse(postProcessor.fallback(), List.of(), true,
                    new Usage(retrievedMs, 0, elapsedMs(start), 0), "none");
        }

        List<SourceRef> sources = toSources(hits);
        // 只在问题确实需要指代消解时把历史交给生成模型，避免小模型复述上一轮回答。
        List<HistoryMessage> promptHistory = needsHistory(question) ? history : List.of();
        List<ChatMessage> messages = promptBuilder.build(question, promptHistory, sources);
        AiSettings settings = aiSettings.current();

        if (settings.externalMode()) {
            return askExternal(settings, messages, sources, retrievedMs, start);
        }
        try {
            return askLocal(messages, sources, retrievedMs, start);
        } catch (RuntimeException localError) {
            log.warn("本地模型调用失败: {}", brief(localError.getMessage()));
            if (!settings.localMode() && settings.externalConfigured()) {
                log.info("改用外部 API 生成答案");
                return askExternal(settings, messages, sources, retrievedMs, start);
            }
            if (!settings.localMode()) {
                throw new BusinessException(ErrorCode.MODEL_NOT_READY,
                        "本地模型不可用，且尚未配置外部 API",
                        "点击右上角状态，在 AI 设置中填写外部 API 后再试");
            }
            throw new BusinessException(ErrorCode.MODEL_NOT_READY,
                    "本地模型调用失败", "请检查 Ollama 是否运行、模型是否已加载");
        }
    }

    private AskResponse askLocal(List<ChatMessage> messages, List<SourceRef> sources,
                                 long retrievedMs, long start) {
        ChatResponse response = chatModel.chat(messages);
        String answer = postProcessor.clean(response.aiMessage().text(), sources.size());
        int tokens = response.tokenUsage() == null ? 0 : response.tokenUsage().totalTokenCount();
        return new AskResponse(answer, sources, false,
                new Usage(retrievedMs, 0, elapsedMs(start), tokens), "local");
    }

    private AskResponse askExternal(AiSettings settings, List<ChatMessage> messages, List<SourceRef> sources,
                                    long retrievedMs, long start) {
        ensureExternalConfigured(settings);
        try {
            ExternalChatClient.Result result = externalChatClient.chat(settings, messages);
            String answer = postProcessor.clean(result.text(), sources.size());
            return new AskResponse(answer, sources, false,
                    new Usage(retrievedMs, 0, elapsedMs(start), result.tokens()), "external");
        } catch (RuntimeException e) {
            log.error("外部 API 同步生成失败", e);
            throw new BusinessException(ErrorCode.EXTERNAL_AI_FAILED,
                    "外部 API 调用失败：" + brief(e.getMessage()),
                    "请检查接口地址、API Key、模型名、额度或网络");
        }
    }

    /**
     * 流式问答：先推 sources，再逐 token 推送，最后推 done。
     * 参数校验在请求线程完成，校验失败仍返回 400。
     */
    public SseEmitter stream(AskRequest request) {
        String question = validate(request);
        Set<String> documentIds = toDocumentIds(request.documentIds());
        List<HistoryMessage> history = trimHistory(request.history());
        String requestId = MDC.get(RequestIdFilter.MDC_KEY);

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        emitter.onTimeout(emitter::complete);
        try {
            streamExecutor.execute(() -> doStream(question, documentIds, history, requestId, emitter));
        } catch (RuntimeException e) {
            emitter.complete();
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "流式线程池繁忙，请稍后重试", e);
        }
        return emitter;
    }

    private void doStream(String question, Set<String> documentIds, List<HistoryMessage> history,
                          String requestId, SseEmitter emitter) {
        MDC.put(RequestIdFilter.MDC_KEY, requestId == null ? "" : requestId);
        long start = System.nanoTime();
        try {
            List<Hit> hits = retriever.retrieve(retrievalQuery(question, history), documentIds);
            long retrievedMs = elapsedMs(start);

            if (hits.isEmpty()) {
                streamer.sources(emitter, List.of(), true);
                streamer.done(emitter, new AskResponse(postProcessor.fallback(), List.of(), true,
                        new Usage(retrievedMs, 0, elapsedMs(start), 0), "none"));
                emitter.complete();
                return;
            }

            List<SourceRef> sources = toSources(hits);
            streamer.sources(emitter, sources, false);

            List<HistoryMessage> promptHistory = needsHistory(question) ? history : List.of();
            List<ChatMessage> messages = promptBuilder.build(question, promptHistory, sources);
            StringBuilder answerBuffer = new StringBuilder();
            AtomicReference<Long> firstTokenMs = new AtomicReference<>();
            AiSettings settings = aiSettings.current();

            if (settings.externalMode()) {
                streamExternal(settings, messages, sources, retrievedMs, start,
                        answerBuffer, firstTokenMs, emitter, requestId);
                return;
            }

            AtomicBoolean emitted = new AtomicBoolean(false);
            streamingChatModel.chat(messages, new StreamingChatResponseHandler() {
                @Override
                public void onPartialResponse(String token) {
                    emitted.set(true);
                    if (firstTokenMs.get() == null) {
                        firstTokenMs.set(elapsedMs(start));
                    }
                    answerBuffer.append(token);
                    streamer.token(emitter, token);
                }

                @Override
                public void onCompleteResponse(ChatResponse response) {
                    String answer = postProcessor.clean(answerBuffer.toString(), sources.size());
                    int tokens = response.tokenUsage() == null ? 0 : response.tokenUsage().totalTokenCount();
                    streamer.done(emitter, new AskResponse(answer, sources, false,
                            new Usage(retrievedMs,
                                    firstTokenMs.get() == null ? 0 : firstTokenMs.get(),
                                    elapsedMs(start), tokens), "local"));
                    emitter.complete();
                }

                @Override
                public void onError(Throwable error) {
                    if (!emitted.get() && !settings.localMode() && settings.externalConfigured()) {
                        log.warn("本地模型流式调用失败，改用外部 API: {}", brief(error.getMessage()));
                        streamExternal(settings, messages, sources, retrievedMs, start,
                                answerBuffer, firstTokenMs, emitter, requestId);
                        return;
                    }
                    log.error("流式生成失败", error);
                    if (!emitted.get() && !settings.localMode()) {
                        String hint = settings.externalConfigured()
                                ? "本地模型不可用，请稍后重试或改用外部 API"
                                : "点击右上角状态配置外部 API，或启动 Ollama 后重试";
                        streamer.error(emitter, ErrorCode.MODEL_NOT_READY.name(),
                                "本地模型生成失败: " + brief(error.getMessage()), hint, requestId);
                    } else if (emitted.get()) {
                        streamer.error(emitter, ErrorCode.MODEL_NOT_READY.name(),
                                "模型生成中断，请重试", "重试时会重新选择可用模型", requestId);
                    } else {
                        streamer.error(emitter, ErrorCode.MODEL_NOT_READY.name(),
                                "本地模型生成失败: " + brief(error.getMessage()),
                                "请检查 Ollama 是否运行、模型是否已加载", requestId);
                    }
                    emitter.complete();
                }
            });
        } catch (BusinessException e) {
            streamer.error(emitter, e.code().name(), e.getMessage(), e.hint(), requestId);
            emitter.complete();
        } catch (RuntimeException e) {
            log.error("流式问答失败", e);
            streamer.error(emitter, ErrorCode.INTERNAL_ERROR.name(), "问答失败",
                    "请查看后端日志", requestId);
            emitter.complete();
        } finally {
            MDC.remove(RequestIdFilter.MDC_KEY);
        }
    }

    private void streamExternal(AiSettings settings, List<ChatMessage> messages, List<SourceRef> sources,
                                long retrievedMs, long start, StringBuilder answerBuffer,
                                AtomicReference<Long> firstTokenMs, SseEmitter emitter, String requestId) {
        if (!settings.externalConfigured()) {
            streamer.error(emitter, ErrorCode.INVALID_REQUEST.name(), "尚未配置外部 API",
                    "点击右上角状态，在 AI 设置中填写接口地址、API Key 和模型名", requestId);
            emitter.complete();
            return;
        }
        try {
            ExternalChatClient.Result result = externalChatClient.stream(settings, messages, token -> {
                if (firstTokenMs.get() == null) {
                    firstTokenMs.set(elapsedMs(start));
                }
                answerBuffer.append(token);
                streamer.token(emitter, token);
            });
            String answer = postProcessor.clean(answerBuffer.toString(), sources.size());
            streamer.done(emitter, new AskResponse(answer, sources, false,
                    new Usage(retrievedMs,
                            firstTokenMs.get() == null ? 0 : firstTokenMs.get(),
                            elapsedMs(start), result.tokens()), "external"));
            emitter.complete();
        } catch (RuntimeException e) {
            log.error("外部 API 流式生成失败", e);
            streamer.error(emitter, ErrorCode.EXTERNAL_AI_FAILED.name(),
                    "外部 API 生成失败: " + brief(e.getMessage()),
                    "请检查接口地址、API Key、模型名、额度或网络后重试", requestId);
            emitter.complete();
        }
    }

    private void ensureExternalConfigured(AiSettings settings) {
        if (!settings.externalConfigured()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "尚未配置外部 API",
                    "点击右上角状态，在 AI 设置中填写接口地址、API Key 和模型名");
        }
    }

    private String brief(String value) {
        if (value == null) {
            return "未知错误";
        }
        String text = value.replaceAll("\\s+", " ").trim();
        return text.length() > 160 ? text.substring(0, 160) + "…" : text;
    }

    private String validate(AskRequest request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new BusinessException(ErrorCode.QUESTION_EMPTY, "问题不能为空");
        }
        String question = request.question().trim();
        if (question.length() > 500) {
            throw new BusinessException(ErrorCode.QUESTION_TOO_LONG, "问题不能超过 500 字");
        }
        return question;
    }

    private Set<String> toDocumentIds(List<String> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            return Set.of();
        }
        return documentIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
    }

    private List<HistoryMessage> trimHistory(List<HistoryMessage> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        int limit = Math.max(0, rag.getMaxHistoryTurns()) * 2;
        List<HistoryMessage> valid = history.stream()
                .filter(item -> item != null && item.content() != null && !item.content().isBlank())
                .toList();
        if (valid.isEmpty()) {
            return List.of();
        }
        List<HistoryMessage> tail = valid.size() <= limit ? valid : valid.subList(valid.size() - limit, valid.size());
        List<HistoryMessage> result = new ArrayList<>(tail);
        while (!result.isEmpty() && "assistant".equalsIgnoreCase(result.get(0).role())) {
            result.remove(0);
        }
        return result;
    }

    /**
     * 只有短问题且带指代词时才需要借助历史做指代消解。
     */
    private boolean needsHistory(String question) {
        if (question == null || question.length() >= 8) {
            return false;
        }
        return question.contains("它") || question.contains("这个") || question.contains("那个")
                || question.contains("这") || question.contains("那") || question.contains("其");
    }

    /**
     * 短问题 + 指代词时，把上一轮用户问题拼进检索 query，解决“它/这个”没有主语的问题。
     */
    private String retrievalQuery(String question, List<HistoryMessage> history) {
        if (!needsHistory(question)) {
            return question;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            HistoryMessage item = history.get(i);
            if ("user".equalsIgnoreCase(item.role()) && !item.content().isBlank()) {
                return item.content() + " " + question;
            }
        }
        return question;
    }

    private List<SourceRef> toSources(List<Hit> hits) {
        List<SourceRef> sources = new ArrayList<>(hits.size());
        for (int i = 0; i < hits.size(); i++) {
            Hit hit = hits.get(i);
            String filename = registry.find(hit.segment().documentId())
                    .map(DocumentRecord::filename)
                    .orElse("未知文件");
            sources.add(new SourceRef(
                    i + 1,
                    hit.segment().documentId(),
                    filename,
                    hit.segment().locator(),
                    hit.segment().chunkIndex(),
                    hit.segment().text(),
                    hit.score()));
        }
        return sources;
    }

    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}

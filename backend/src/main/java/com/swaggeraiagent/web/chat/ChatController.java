package com.swaggeraiagent.web.chat;

import com.swaggeraiagent.orchestration.api.AgentConversation;
import com.swaggeraiagent.orchestration.api.ChatCommand;
import com.swaggeraiagent.orchestration.api.ChatOutcome;
import com.swaggeraiagent.orchestration.api.ConversationSummary;
import com.swaggeraiagent.orchestration.api.ConversationView;
import com.swaggeraiagent.orchestration.api.ProgressListener;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.web.support.ApiExceptionHandler;
import com.swaggeraiagent.web.support.CallerResolver;
import com.swaggeraiagent.web.support.CorrelationIdFilter;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Read-only chat API: synchronous and Server-Sent Events variants, plus the caller's conversation history. */
@RestController
@RequestMapping("/api/v1")
class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private static final Duration STREAM_TIMEOUT = Duration.ofSeconds(120);

    private final AgentConversation agent;
    private final CallerResolver callers;
    private final ExecutorService chatExecutor;

    ChatController(AgentConversation agent, CallerResolver callers, ExecutorService chatExecutor) {
        this.agent = agent;
        this.callers = callers;
        this.chatExecutor = chatExecutor;
    }

    @PostMapping("/chat")
    ChatOutcome chat(@Valid @RequestBody ChatRequest request, Authentication authentication) {
        Caller caller = callers.resolve(authentication);
        return agent.send(new ChatCommand(caller, request.conversationId(), request.message(),
                CorrelationIdFilter.current()), ProgressListener.NONE);
    }

    /** Streams {@code progress} events, then one {@code result} (or {@code error}) event. */
    @PostMapping(path = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter chatStream(@Valid @RequestBody ChatRequest request, Authentication authentication) {
        Caller caller = callers.resolve(authentication);
        String correlationId = CorrelationIdFilter.current();
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT.toMillis());
        chatExecutor.submit(() -> {
            MDC.put(CorrelationIdFilter.MDC_KEY, correlationId);
            try {
                ChatOutcome outcome = agent.send(new ChatCommand(caller, request.conversationId(),
                        request.message(), correlationId), event -> send(emitter, "progress", event));
                send(emitter, "result", outcome);
                emitter.complete();
            } catch (PlatformException e) {
                send(emitter, "error", ApiExceptionHandler.toProblem(ApiExceptionHandler.statusOf(e.code()),
                        e.code(), e.getMessage()));
                emitter.complete();
            } catch (RuntimeException e) {
                log.error("Streamed chat failed", e);
                send(emitter, "error", ApiExceptionHandler.toProblem(
                        ApiExceptionHandler.statusOf(ErrorCode.INTERNAL_ERROR), ErrorCode.INTERNAL_ERROR,
                        "An unexpected error occurred"));
                emitter.complete();
            } finally {
                MDC.remove(CorrelationIdFilter.MDC_KEY);
            }
        });
        return emitter;
    }

    @GetMapping("/conversations")
    List<ConversationSummary> conversations(Authentication authentication) {
        return agent.list(callers.resolve(authentication));
    }

    @GetMapping("/conversations/{id}")
    ConversationView conversation(@PathVariable UUID id, Authentication authentication) {
        return agent.get(callers.resolve(authentication), id);
    }

    private static void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            log.debug("Client disconnected from chat stream: {}", e.getMessage());
        }
    }
}

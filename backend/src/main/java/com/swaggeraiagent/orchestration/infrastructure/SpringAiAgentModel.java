package com.swaggeraiagent.orchestration.infrastructure;

import com.swaggeraiagent.orchestration.application.AgentMessage;
import com.swaggeraiagent.orchestration.application.AgentModelPort;
import com.swaggeraiagent.orchestration.application.ModelTurn;
import com.swaggeraiagent.orchestration.application.ToolCallRequest;
import com.swaggeraiagent.orchestration.application.ToolSpec;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Spring AI adapter. Calls {@link ChatModel} directly (not ChatClient's tool-calling advisor), so tool calls are
 * returned to the orchestrator instead of being executed by the framework.
 */
@Component
class SpringAiAgentModel implements AgentModelPort {

    private static final Logger log = LoggerFactory.getLogger(SpringAiAgentModel.class);

    private final ObjectProvider<ChatModel> chatModel;

    SpringAiAgentModel(ObjectProvider<ChatModel> chatModel) {
        this.chatModel = chatModel;
    }

    @Override
    public ModelTurn next(String systemPrompt, List<AgentMessage> messages, List<ToolSpec> tools) {
        ChatModel model = chatModel.getIfAvailable();
        if (model == null) {
            throw new PlatformException(ErrorCode.MODEL_UNAVAILABLE,
                    "No chat model is configured. Set OPENAI_API_KEY (or an OpenAI-compatible endpoint).");
        }
        List<ToolCallback> callbacks = tools.stream()
                .<ToolCallback>map(t -> new DeclaredToolCallback(t.name(), t.description(), t.inputSchemaJson()))
                .toList();
        Prompt prompt = new Prompt(toMessages(systemPrompt, messages),
                ToolCallingChatOptions.builder().toolCallbacks(callbacks).build());
        ChatResponse response;
        try {
            response = model.call(prompt);
        } catch (RuntimeException e) {
            log.warn("Model provider call failed: {}", e.getMessage());
            throw new PlatformException(ErrorCode.MODEL_UNAVAILABLE, "The language model provider call failed", e);
        }
        if (response == null || response.getResult() == null) {
            throw new PlatformException(ErrorCode.MODEL_UNAVAILABLE, "The language model returned no result");
        }
        AssistantMessage output = response.getResult().getOutput();
        List<ToolCallRequest> calls = output.getToolCalls().stream()
                .map(c -> new ToolCallRequest(c.id(), c.name(), c.arguments()))
                .toList();
        return new ModelTurn(output.getText(), calls, totalTokens(response));
    }

    private static List<Message> toMessages(String systemPrompt, List<AgentMessage> messages) {
        List<Message> result = new ArrayList<>();
        result.add(new SystemMessage(systemPrompt));
        for (AgentMessage message : messages) {
            result.add(switch (message) {
                case AgentMessage.UserText user -> new UserMessage(user.text());
                case AgentMessage.AssistantText assistant -> new AssistantMessage(assistant.text());
                case AgentMessage.AssistantToolCalls calls -> AssistantMessage.builder()
                        .content(calls.text())
                        .toolCalls(calls.calls().stream()
                                .map(c -> new AssistantMessage.ToolCall(c.id(), "function", c.name(),
                                        c.argumentsJson()))
                                .toList())
                        .build();
                case AgentMessage.ToolResults results -> ToolResponseMessage.builder()
                        .responses(results.results().stream()
                                .map(r -> new ToolResponseMessage.ToolResponse(r.id(), r.name(), r.contentJson()))
                                .toList())
                        .build();
            });
        }
        return result;
    }

    private static int totalTokens(ChatResponse response) {
        if (response.getMetadata() == null) {
            return 0;
        }
        Usage usage = response.getMetadata().getUsage();
        return usage == null || usage.getTotalTokens() == null ? 0 : usage.getTotalTokens();
    }
}

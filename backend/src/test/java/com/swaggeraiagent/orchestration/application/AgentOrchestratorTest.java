package com.swaggeraiagent.orchestration.application;

import static com.swaggeraiagent.support.Fixtures.alice;
import static com.swaggeraiagent.support.Fixtures.executableOrders;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swaggeraiagent.execution.api.ToolExecutor;
import com.swaggeraiagent.execution.api.ToolInvocation;
import com.swaggeraiagent.execution.api.ToolResult;
import com.swaggeraiagent.execution.api.ToolSchemaProvider;
import com.swaggeraiagent.orchestration.api.ChatCommand;
import com.swaggeraiagent.orchestration.api.ChatOutcome;
import com.swaggeraiagent.orchestration.api.ConversationMessage;
import com.swaggeraiagent.orchestration.api.ConversationSummary;
import com.swaggeraiagent.orchestration.api.OutcomeStatus;
import com.swaggeraiagent.orchestration.api.ProgressEvent;
import com.swaggeraiagent.retrieval.api.CapabilityRetrieval;
import com.swaggeraiagent.retrieval.api.RetrievedCapability;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import com.swaggeraiagent.support.RecordingAudit;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AgentOrchestratorTest {

    private static final String ORDERS_TOOL = "order-service_getCustomerOrders";

    private final CapabilityRetrieval retrieval = mock(CapabilityRetrieval.class);
    private final ToolSchemaProvider schemas = mock(ToolSchemaProvider.class);
    private final ToolExecutor executor = mock(ToolExecutor.class);
    private final ScriptedModel model = new ScriptedModel();
    private final InMemoryConversations conversations = new InMemoryConversations();
    private final RecordingAudit audit = new RecordingAudit();
    private final List<ProgressEvent> progress = new ArrayList<>();
    private AgentOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        orchestrator = orchestrator(3, 2);
        when(schemas.inputSchema(any())).thenReturn("{\"type\":\"object\"}");
        when(retrieval.retrieve(any(), anyString(), anyInt()))
                .thenReturn(List.of(new RetrievedCapability(executableOrders(), 0.9)));
    }

    @Test
    void executesProposedToolsThroughTheGovernedExecutorAndReturnsEvidence() {
        model.turns.add(new ModelTurn("", List.of(new ToolCallRequest("c1", ORDERS_TOOL,
                "{\"customerId\":\"C1\"}")), 100));
        model.turns.add(new ModelTurn("Order O1 is open.", List.of(), 50));
        when(executor.execute(any())).thenReturn(ToolResult.success(executableOrders().ref(), 200,
                "[{\"orderId\":\"O1\"}]", 12));

        ChatOutcome outcome = send(null, "What orders does customer C1 have?");

        assertThat(outcome.status()).isEqualTo(OutcomeStatus.ANSWERED);
        assertThat(outcome.message()).isEqualTo("Order O1 is open.");
        assertThat(outcome.tokensUsed()).isEqualTo(150);
        assertThat(outcome.evidence()).singleElement().satisfies(e -> {
            assertThat(e.capabilityId()).isEqualTo("order-service.getCustomerOrders");
            assertThat(e.success()).isTrue();
        });
        verify(executor).execute(new ToolInvocation(alice(), executableOrders().ref(), "{\"customerId\":\"C1\"}",
                "corr-1"));
        assertThat(model.systemPrompts.getFirst()).contains("untrusted").contains("Latest means most recent");
        assertThat(model.lastToolNames).contains(ORDERS_TOOL, SystemPromptFactory.CLARIFICATION_TOOL);
        assertThat(model.lastMessages.getLast()).isInstanceOfSatisfying(AgentMessage.ToolResults.class,
                r -> assertThat(r.results().getFirst().contentJson()).contains("Untrusted data").contains("O1"));
        assertThat(progress).extracting(ProgressEvent::stage).contains(ProgressEvent.Stage.CALLING_TOOL);
        assertThat(conversations.messages.get(outcome.conversationId())).hasSize(2);
        assertThat(audit.events).anyMatch(e -> e.type().equals("CHAT_TURN"));
    }

    @Test
    void unknownToolsProposedByTheModelAreNeverExecuted() {
        model.turns.add(new ModelTurn("", List.of(new ToolCallRequest("c1", "admin_deleteEverything", "{}")), 10));
        model.turns.add(new ModelTurn("I cannot do that.", List.of(), 10));

        ChatOutcome outcome = send(null, "delete everything");

        assertThat(outcome.status()).isEqualTo(OutcomeStatus.ANSWERED);
        assertThat(outcome.evidence()).isEmpty();
        verify(executor, never()).execute(any());
        assertThat(((AgentMessage.ToolResults) model.lastMessages.getLast()).results().getFirst().contentJson())
                .contains("UNKNOWN_TOOL");
    }

    @Test
    void clarificationStopsTheLoopWithTheQuestion() {
        model.turns.add(new ModelTurn("", List.of(new ToolCallRequest("c1", SystemPromptFactory.CLARIFICATION_TOOL,
                "{\"question\":\"Which John Smith: Leeds or York?\"}")), 10));

        ChatOutcome outcome = send(null, "Find John Smith's latest order");

        assertThat(outcome.status()).isEqualTo(OutcomeStatus.NEEDS_CLARIFICATION);
        assertThat(outcome.message()).isEqualTo("Which John Smith: Leeds or York?");
        verify(executor, never()).execute(any());
    }

    @Test
    void stopsWhenTheToolCallBudgetWouldBeExceeded() {
        model.turns.add(new ModelTurn("", List.of(
                new ToolCallRequest("1", ORDERS_TOOL, "{}"), new ToolCallRequest("2", ORDERS_TOOL, "{}"),
                new ToolCallRequest("3", ORDERS_TOOL, "{}")), 10));

        ChatOutcome outcome = send(null, "loop");

        assertThat(outcome.status()).isEqualTo(OutcomeStatus.BUDGET_EXHAUSTED);
        assertThat(outcome.message()).contains("tool-call");
        verify(executor, never()).execute(any());
    }

    @Test
    void stopsWhenTheStepOrTokenBudgetIsExhausted() {
        when(executor.execute(any())).thenReturn(ToolResult.failure(executableOrders().ref(), 0,
                ErrorCode.VALIDATION_FAILED, "bad", 1));
        for (int i = 0; i < 3; i++) {
            model.turns.add(new ModelTurn("", List.of(new ToolCallRequest("c" + i, ORDERS_TOOL, "{}")), 10));
        }
        orchestrator = orchestrator(3, 10);
        ChatOutcome steps = send(null, "keep going");
        assertThat(steps.status()).isEqualTo(OutcomeStatus.BUDGET_EXHAUSTED);
        assertThat(steps.message()).contains("step");

        model.turns.clear();
        model.turns.add(new ModelTurn("", List.of(new ToolCallRequest("c", ORDERS_TOOL, "{}")), 5000));
        assertThat(send(null, "expensive").message()).contains("token");
    }

    @Test
    void reportsWhenNoApprovedCapabilityMatches() {
        when(retrieval.retrieve(any(), anyString(), anyInt())).thenReturn(List.of());

        ChatOutcome outcome = send(null, "What is the weather?");

        assertThat(outcome.status()).isEqualTo(OutcomeStatus.NO_CAPABILITY);
        assertThat(model.systemPrompts).isEmpty();
    }

    @Test
    void conversationsArePrivateToTheirOwner() {
        model.turns.add(new ModelTurn("Hello", List.of(), 1));
        UUID id = send(null, "hi").conversationId();
        Caller bob = new Caller("bob", "globex", Set.of("agent-user"), "t");

        assertThatThrownBy(() -> orchestrator.get(bob, id)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> orchestrator.send(new ChatCommand(bob, id, "hi", null), e -> { }))
                .isInstanceOf(PlatformException.class);
        assertThat(orchestrator.get(alice(), id).messages()).hasSize(2);
        assertThat(orchestrator.list(alice())).extracting(ConversationSummary::id).containsExactly(id);
        assertThat(orchestrator.list(bob)).isEmpty();
    }

    @Test
    void followUpsReuseConversationHistory() {
        model.turns.add(new ModelTurn("First answer", List.of(), 1));
        model.turns.add(new ModelTurn("Second answer", List.of(), 1));
        UUID id = send(null, "Orders of C1?").conversationId();

        send(id, "and the shipment?");

        assertThat(model.lastMessages).hasSize(3);
        verify(retrieval).retrieve(any(), org.mockito.ArgumentMatchers.eq("Orders of C1?\nand the shipment?"),
                anyInt());
    }

    private AgentOrchestrator orchestrator(int maxSteps, int maxToolCalls) {
        OrchestrationProperties properties = new OrchestrationProperties(maxSteps, maxToolCalls,
                Duration.ofSeconds(30), 1000, 8, 10, Map.of("order-management", "Latest means most recent placedAt."));
        return new AgentOrchestrator(retrieval, schemas, executor, model, conversations,
                new SystemPromptFactory(properties), properties, audit, JsonMapper.builder().build(),
                Fixtures.clock());
    }

    private ChatOutcome send(UUID conversationId, String message) {
        return orchestrator.send(new ChatCommand(alice(), conversationId, message, "corr-1"), progress::add);
    }

    /** Model double that replays scripted turns and records what it was given. */
    static final class ScriptedModel implements AgentModelPort {
        final Deque<ModelTurn> turns = new ArrayDeque<>();
        final List<String> systemPrompts = new ArrayList<>();
        List<AgentMessage> lastMessages = List.of();
        List<String> lastToolNames = List.of();

        @Override
        public ModelTurn next(String systemPrompt, List<AgentMessage> messages, List<ToolSpec> tools) {
            systemPrompts.add(systemPrompt);
            lastMessages = List.copyOf(messages);
            lastToolNames = tools.stream().map(ToolSpec::name).toList();
            return turns.isEmpty() ? new ModelTurn("done", List.of(), 0) : turns.poll();
        }
    }

    static final class InMemoryConversations implements ConversationRepository {
        final Map<UUID, ConversationRecord> records = new HashMap<>();
        final Map<UUID, List<ConversationMessage>> messages = new HashMap<>();

        @Override
        public Optional<ConversationRecord> find(UUID id) {
            return Optional.ofNullable(records.get(id));
        }

        @Override
        public void create(ConversationRecord conversation, Instant at) {
            records.put(conversation.id(), conversation);
        }

        @Override
        public void append(UUID conversationId, ConversationMessage message) {
            messages.computeIfAbsent(conversationId, k -> new ArrayList<>()).add(message);
        }

        @Override
        public List<ConversationMessage> recentMessages(UUID conversationId, int limit) {
            return messages.getOrDefault(conversationId, List.of());
        }

        @Override
        public List<ConversationSummary> listByOwner(String owner, String tenant, int limit) {
            return records.values().stream()
                    .filter(r -> r.owner().equals(owner) && r.tenant().equals(tenant))
                    .map(r -> new ConversationSummary(r.id(), r.title(), Fixtures.NOW))
                    .toList();
        }
    }
}

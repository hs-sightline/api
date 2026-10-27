package com.hssightline.api.mobile;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hssightline.api.ai.AiClient;
import com.hssightline.api.ai.AiUnavailableException;
import com.hssightline.api.common.ApiException;
import com.hssightline.api.common.FieldErrors;
import com.hssightline.api.common.ResultCode;
import com.hssightline.api.mobile.DetectionViews.ActionStatus;
import com.hssightline.api.mobile.DetectionViews.Type;
import com.hssightline.api.mobile.LocalStore.Kind;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

/**
 * 도우미 대화(IF-08). 질문은 AI 서비스의 /api/assistant/query(학습한 sLLM 또는 규칙)로 처리한다.
 * 같은 질문 ID를 다시 보내면 기존 결과를 돌려주고, 응답이 늦으면 PROCESSING으로 먼저 응답한 뒤
 * 앱이 GET으로 결과를 확인한다. 대화는 메모리에만 두며 서버를 다시 시작하면 사라진다.
 */
@Service
public class AssistantService implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

	private static final int MAX_CONVERSATIONS = 500;

	private final AiClient ai;

	private final MonitoringService monitoring;

	private final LocalStore store;

	private final MobileProperties properties;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	private final AtomicLong conversationSeq = new AtomicLong(1);

	private final AtomicLong turnSeq = new AtomicLong(1);

	private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();

	public AssistantService(AiClient ai, MonitoringService monitoring, LocalStore store,
			MobileProperties properties) {
		this.ai = ai;
		this.monitoring = monitoring;
		this.store = store;
		this.properties = properties;
	}

	@Override
	public void destroy() {
		executor.shutdownNow();
	}

	private static final class Conversation {

		final String id;

		final Instant createdAt = Instant.now();

		final Map<String, Turn> turns = new LinkedHashMap<>();

		Conversation(String id) {
			this.id = id;
		}

	}

	private static final class Turn {

		final String id;

		final String question;

		final String selectedEventId;

		final Instant createdAt = Instant.now();

		volatile String status = "PROCESSING";

		volatile Map<String, Object> result = Map.of();

		volatile String failureCode;

		volatile Instant completedAt;

		CompletableFuture<Void> work;

		Turn(String id, String question, String selectedEventId) {
			this.id = id;
			this.question = question;
			this.selectedEventId = selectedEventId;
		}

	}

	public Map<String, Object> createConversation() {
		if (conversations.size() >= MAX_CONVERSATIONS) {
			conversations.values().stream()
				.min((a, b) -> a.createdAt.compareTo(b.createdAt))
				.ifPresent(oldest -> conversations.remove(oldest.id));
		}
		Conversation conversation = new Conversation(Long.toString(conversationSeq.getAndIncrement()));
		conversations.put(conversation.id, conversation);
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("conversation_id", conversation.id);
		data.put("created_at", conversation.createdAt.toString());
		return data;
	}

	public record TurnResult(boolean created, Map<String, Object> data) {
	}

	public TurnResult ask(String conversationId, Map<String, Object> body) {
		FieldErrors errors = new FieldErrors(body);
		String question = errors.requiredText("question", 500);
		String turnId = errors.optionalText("turn_id", 64, null);
		if (turnId != null && !turnId.matches("[A-Za-z0-9-]{1,64}")) {
			errors.add("turn_id", FieldErrors.INVALID_FORMAT);
		}
		String selected = errors.optionalText("selected_event_id", 18, null);
		if (selected != null && !selected.matches("\\d{1,18}")) {
			errors.add("selected_event_id", FieldErrors.INVALID_FORMAT);
		}
		errors.throwIfAny();
		Conversation conversation = conversation(conversationId);

		Turn turn;
		synchronized (conversation) {
			expire(conversation);
			if (turnId != null && conversation.turns.containsKey(turnId)) {
				Turn existing = conversation.turns.get(turnId);
				// 같은 질문 ID·같은 본문은 중복 오류가 아니라 기존 처리 결과다.
				if (existing.question.equals(question) && Objects.equals(existing.selectedEventId, selected)) {
					return new TurnResult(false, view(conversation, existing));
				}
				throw new ApiException(ResultCode.TURN_ID_CONFLICT);
			}
			if (conversation.turns.values().stream().anyMatch(t -> "PROCESSING".equals(t.status))) {
				throw new ApiException(ResultCode.CONVERSATION_BUSY);
			}
			String id = turnId != null ? turnId : "t" + turnSeq.getAndIncrement();
			turn = new Turn(id, question, selected);
			conversation.turns.put(id, turn);
			turn.work = CompletableFuture.runAsync(() -> process(turn), executor);
		}
		try {
			turn.work.get(properties.assistantWait().toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException ex) {
			// 앱은 같은 질문 ID로 GET 해서 결과를 확인한다.
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		catch (Exception ex) {
			log.warn("Assistant turn failed", ex);
		}
		if ("ASSISTANT_UNAVAILABLE".equals(turn.failureCode)) {
			synchronized (conversation) {
				conversation.turns.remove(turn.id);
			}
			throw new ApiException(ResultCode.ASSISTANT_UNAVAILABLE);
		}
		synchronized (conversation) {
			return new TurnResult(true, view(conversation, turn));
		}
	}

	public Map<String, Object> turn(String conversationId, String turnId) {
		Conversation conversation = conversation(conversationId);
		synchronized (conversation) {
			expire(conversation);
			Turn turn = conversation.turns.get(turnId);
			if (turn == null) {
				throw new ApiException(ResultCode.TURN_NOT_FOUND);
			}
			return view(conversation, turn);
		}
	}

	private Conversation conversation(String id) {
		Conversation conversation = id == null ? null : conversations.get(id);
		if (conversation == null) {
			throw new ApiException(ResultCode.CONVERSATION_NOT_FOUND);
		}
		return conversation;
	}

	/** 제한 시간(기본 60초)을 넘긴 처리 중 질문은 실패로 정리한다. */
	private void expire(Conversation conversation) {
		Duration limit = properties.assistantTimeout();
		for (Turn turn : conversation.turns.values()) {
			if ("PROCESSING".equals(turn.status) && Duration.between(turn.createdAt, Instant.now()).compareTo(limit) > 0) {
				turn.work.cancel(true);
				fail(turn, "ASSISTANT_TIMEOUT");
			}
		}
	}

	private void process(Turn turn) {
		try {
			String selectedInternal = turn.selectedEventId == null ? null
					: store.internalId(Kind.EVENT, turn.selectedEventId).orElse(null);
			Map<String, Object> query = AiClient.json("question", turn.question,
					"session_id", monitoring.currentAiSession(), "selected_id", selectedInternal);
			AiClient.Reply reply = ai.send(HttpMethod.POST, "/api/assistant/query", query);
			if (!reply.ok()) {
				log.warn("Assistant query failed: {} {}", reply.status(), reply.detail());
				fail(turn, reply.status() >= 500 ? "ASSISTANT_UNAVAILABLE" : "QUERY_REJECTED");
				return;
			}
			if (!"PROCESSING".equals(turn.status)) {
				return;
			}
			turn.result = reply.body();
			turn.completedAt = Instant.now();
			turn.status = "SUCCEEDED";
		}
		catch (AiUnavailableException ex) {
			fail(turn, "ASSISTANT_UNAVAILABLE");
		}
		catch (ApiException ex) {
			// 관제 상태 조회 실패도 AI 서비스 연결 문제다.
			fail(turn, ex.code() == ResultCode.SERVER_UNAVAILABLE ? "ASSISTANT_UNAVAILABLE" : "INTERNAL_ERROR");
		}
		catch (RuntimeException ex) {
			log.error("Assistant turn crashed", ex);
			fail(turn, "INTERNAL_ERROR");
		}
	}

	private static void fail(Turn turn, String code) {
		if ("PROCESSING".equals(turn.status)) {
			turn.failureCode = code;
			turn.completedAt = Instant.now();
			turn.status = "FAILED";
		}
	}

	private Map<String, Object> view(Conversation conversation, Turn turn) {
		Map<String, Object> result = turn.result;
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("conversation_id", conversation.id);
		data.put("turn_id", turn.id);
		data.put("question", turn.question);
		data.put("selected_event_id", turn.selectedEventId);
		data.put("response_status", turn.status);
		data.put("answer", "SUCCEEDED".equals(turn.status) ? Json.str(result, "answer") : null);
		data.put("failure_code", turn.failureCode);
		data.put("related_detections", "SUCCEEDED".equals(turn.status) ? related(result) : List.of());
		data.put("actions", "SUCCEEDED".equals(turn.status) ? actions(result) : List.of());
		data.put("engine", Json.str(result, "engine"));
		data.put("created_at", turn.createdAt.toString());
		data.put("completed_at", turn.completedAt == null ? null : turn.completedAt.toString());
		return data;
	}

	private List<Map<String, Object>> related(Map<String, Object> result) {
		List<Map<String, Object>> items = new ArrayList<>();
		for (Map<String, Object> record : Json.list(result, "records")) {
			String id = Json.str(record, "id");
			if (id == null) {
				continue;
			}
			Type type = DetectionViews.typeOfKind(Json.str(record, "kind"), Json.str(record, "source") != null);
			ActionStatus status = ActionStatus.fromAi(Json.str(record, "status"));
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("event_id", store.publicId(Kind.EVENT, id));
			item.put("type", type.name());
			item.put("type_label", type.label());
			item.put("location", Json.str(record, "location"));
			item.put("detected_at", Json.str(record, "created_at"));
			item.put("action_status", status.name());
			items.add(item);
		}
		return items;
	}

	/** AI 서비스의 화면 동작 제안(기록 열기, 상태 변경 확인)을 숫자 ID로 바꾼다. */
	private List<Map<String, Object>> actions(Map<String, Object> result) {
		List<Map<String, Object>> actions = new ArrayList<>();
		for (Map<String, Object> action : Json.list(result, "actions")) {
			String record = Json.str(action, "record_id");
			if (record == null) {
				continue;
			}
			Map<String, Object> item = new LinkedHashMap<>();
			if ("open_record".equals(Json.str(action, "type"))) {
				item.put("type", "OPEN_DETECTION");
			}
			else if ("confirm_status".equals(Json.str(action, "type"))) {
				item.put("type", "CONFIRM_ACTION_STATUS");
				item.put("status", ActionStatus.fromAi(Json.str(action, "status")).name());
			}
			else {
				continue;
			}
			item.put("event_id", store.publicId(Kind.EVENT, record));
			actions.add(item);
		}
		return actions;
	}

}

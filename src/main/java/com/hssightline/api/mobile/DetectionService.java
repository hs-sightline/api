package com.hssightline.api.mobile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.hssightline.api.ai.AiClient;
import com.hssightline.api.ai.AiUnavailableException;
import com.hssightline.api.common.ApiException;
import com.hssightline.api.common.FieldErrors;
import com.hssightline.api.common.ResultCode;
import com.hssightline.api.mobile.DetectionViews.ActionStatus;
import com.hssightline.api.mobile.DetectionViews.Type;
import com.hssightline.api.mobile.LocalStore.Kind;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

/** 감지 기록 목록·상세·조치 저장·근거 이미지(IF-05, IF-06). */
@Service
public class DetectionService {

	private static final int DEFAULT_LIMIT = 20;

	private static final int MAX_LIMIT = 100;

	private static final String DEFAULT_DESCRIPTION = null;

	private final AiClient ai;

	private final AiSnapshots snapshots;

	private final DetectionViews views;

	private final LocalStore store;

	public DetectionService(AiClient ai, AiSnapshots snapshots, DetectionViews views, LocalStore store) {
		this.ai = ai;
		this.snapshots = snapshots;
		this.views = views;
		this.store = store;
	}

	// ---------------------------------------------------------------- 목록

	public Map<String, Object> list(String query, String status, String sessionPublicId, String limitText,
			String cursor) {
		FieldErrors errors = new FieldErrors(Map.of());
		int limit = DEFAULT_LIMIT;
		if (limitText != null) {
			try {
				limit = Integer.parseInt(limitText);
				if (limit < 1 || limit > MAX_LIMIT) {
					errors.add("limit", FieldErrors.INVALID_VALUE);
				}
			}
			catch (NumberFormatException ex) {
				errors.add("limit", FieldErrors.INVALID_TYPE);
			}
		}
		String statusFilter = status == null || status.isBlank() ? "ALL" : status;
		if (!statusFilter.equals("ALL") && ActionStatus.parse(statusFilter) == null) {
			errors.add("status", FieldErrors.INVALID_VALUE);
		}
		if (query != null && query.length() > 100) {
			errors.add("query", FieldErrors.MAX_LENGTH);
		}
		errors.throwIfAny();

		String sessionFilter = null;
		if (sessionPublicId != null && !sessionPublicId.isBlank()) {
			sessionFilter = store.internalId(Kind.SESSION, sessionPublicId)
				.orElseThrow(() -> new ApiException(ResultCode.SESSION_NOT_FOUND));
		}
		String needle = normalize(query);
		String conditions = Integer.toHexString(Objects.hash(needle, statusFilter, sessionFilter, limit));
		int offset = decodeCursor(cursor, conditions);

		List<Map<String, Object>> all = snapshots.records();
		List<Map<String, Object>> matched = new ArrayList<>();
		for (Map<String, Object> record : all) {
			if (sessionFilter != null && !sessionFilter.equals(DetectionViews.aiSessionId(record))) {
				continue;
			}
			if (!statusFilter.equals("ALL") && DetectionViews.status(record).name().compareTo(statusFilter) != 0) {
				continue;
			}
			if (!needle.isEmpty() && !matches(record, needle)) {
				continue;
			}
			matched.add(record);
		}
		// AI 서비스가 최근순으로 주지만, 순서를 계약으로 보장하기 위해 다시 정렬한다.
		matched.sort((a, b) -> String.valueOf(Json.str(b, "created_at")).compareTo(String.valueOf(Json.str(a, "created_at"))));

		int end = Math.min(matched.size(), offset + limit);
		List<Map<String, Object>> items = new ArrayList<>();
		for (Map<String, Object> record : matched.subList(Math.min(offset, matched.size()), end)) {
			items.add(views.summary(record));
		}
		// counts는 검색·상태·세션 조건을 적용하지 않은 전체 상태별 건수다(칩 표시용).
		Map<String, Object> counts = new LinkedHashMap<>();
		counts.put("all", all.size());
		for (ActionStatus value : ActionStatus.values()) {
			counts.put(value.name().toLowerCase(Locale.ROOT),
					all.stream().filter(r -> DetectionViews.status(r) == value).count());
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("items", items);
		data.put("total", matched.size());
		data.put("counts", counts);
		data.put("next_cursor", end < matched.size() ? encodeCursor(end, conditions) : null);
		return data;
	}

	private static String normalize(String text) {
		return text == null ? "" : text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
	}

	/** 장소·한국어 감지 유형·조치 메모의 부분 일치. */
	private static boolean matches(Map<String, Object> record, String needle) {
		Type type = DetectionViews.type(record);
		String haystack = normalize(Json.str(record, "location")) + "\n" + normalize(type.label()) + "\n"
				+ normalize(Json.str(record, "note"));
		return haystack.contains(needle);
	}

	private static String encodeCursor(int offset, String conditions) {
		return Base64.getUrlEncoder().withoutPadding()
			.encodeToString((offset + ":" + conditions).getBytes(StandardCharsets.UTF_8));
	}

	private static int decodeCursor(String cursor, String conditions) {
		if (cursor == null || cursor.isEmpty()) {
			return 0;
		}
		try {
			String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(":", 2);
			int offset = Integer.parseInt(parts[0]);
			if (parts.length != 2 || !parts[1].equals(conditions) || offset < 0) {
				throw new ApiException(ResultCode.INVALID_CURSOR);
			}
			return offset;
		}
		catch (IllegalArgumentException ex) {
			throw new ApiException(ResultCode.INVALID_CURSOR);
		}
	}

	// ---------------------------------------------------------------- 상세

	public Map<String, Object> detail(String eventPublicId) {
		Map<String, Object> record = find(eventPublicId);
		return detailView(eventPublicId, record);
	}

	private Map<String, Object> find(String eventPublicId) {
		String internal = store.internalId(Kind.EVENT, eventPublicId)
			.orElseThrow(() -> new ApiException(ResultCode.DETECTION_NOT_FOUND));
		AiClient.Reply reply = ai.get("/api/analyses/{id}", internal);
		if (reply.status() == 404) {
			throw new ApiException(ResultCode.DETECTION_NOT_FOUND);
		}
		if (!reply.ok()) {
			throw new ApiException(ResultCode.SERVER_UNAVAILABLE);
		}
		return reply.body();
	}

	private Map<String, Object> detailView(String eventId, Map<String, Object> record) {
		Map<String, Object> analysis = Json.map(record, "analysis");
		Map<String, Object> live = Json.map(analysis, "live");
		Map<String, Object> view = new LinkedHashMap<>(views.summary(record));
		view.put("ai_description", description(analysis));
		view.put("ai_notice", "AI가 찾은 확인이 필요한 후보이며 사고 확정 판정이 아닙니다.");
		view.put("action", action(eventId, record));
		double detectedAt = live.get("source_time") instanceof Number n ? n.doubleValue() : 0;
		List<Map<String, Object>> scenes = new ArrayList<>();
		List<Map<String, Object>> frames = DetectionViews.frames(record);
		for (int i = 0; i < frames.size(); i++) {
			Double timestamp = Json.num(frames.get(i), "timestamp");
			Map<String, Object> scene = new LinkedHashMap<>();
			scene.put("scene_id", Integer.toString(i + 1));
			scene.put("order", i + 1);
			// 감지 시점 기준 상대 초. 감지 전 장면은 음수다.
			scene.put("relative_seconds", timestamp == null ? null : Math.round((timestamp - detectedAt) * 10) / 10.0);
			scene.put("image_url", DetectionViews.sceneImageUrl(eventId, i));
			scenes.add(scene);
		}
		view.put("scenes", scenes);
		return view;
	}

	private static String description(Map<String, Object> analysis) {
		Object description = analysis.get("description");
		if (description instanceof String text && !text.isBlank()) {
			return text;
		}
		if (description instanceof Map<?, ?>) {
			Map<String, Object> map = Json.map(description);
			String korean = Json.str(map, "korean");
			if (korean != null && !korean.isBlank()) {
				return korean;
			}
			String text = Json.str(map, "text");
			if (text != null && !text.isBlank()) {
				return text;
			}
		}
		String text = Json.str(analysis, "text");
		return text == null || text.isBlank() ? DEFAULT_DESCRIPTION : text;
	}

	/** 조치 행이 없으면 exists=false·미확인. 이전 버전 앱에서 저장한 상태·메모가 있으면 version 0으로 본다. */
	private Map<String, Object> action(String eventId, Map<String, Object> record) {
		Integer version = currentVersion(Json.str(record, "id"), record);
		ActionStatus status = DetectionViews.status(record);
		Map<String, Object> action = new LinkedHashMap<>();
		action.put("event_id", eventId);
		action.put("exists", version != null);
		action.put("status", status.name());
		action.put("status_label", status.label);
		action.put("memo", version == null ? "" : String.valueOf(Objects.requireNonNullElse(Json.str(record, "note"), "")));
		action.put("version", version);
		action.put("updated_at", version == null ? null : Json.str(record, "updated_at"));
		return action;
	}

	private Integer currentVersion(String internalId, Map<String, Object> record) {
		Integer version = store.actionVersion(internalId);
		if (version == null) {
			String note = Json.str(record, "note");
			boolean legacy = DetectionViews.status(record) != ActionStatus.UNREVIEWED || (note != null && !note.isEmpty());
			return legacy ? 0 : null;
		}
		return version;
	}

	// ---------------------------------------------------------------- 조치 저장

	public synchronized Map<String, Object> saveAction(String eventPublicId, Map<String, Object> body) {
		FieldErrors errors = new FieldErrors(body);
		String statusText = errors.requiredText("status", 20);
		ActionStatus status = statusText == null ? null : ActionStatus.parse(statusText);
		if (statusText != null && status == null) {
			errors.add("status", FieldErrors.INVALID_VALUE);
		}
		String memo = errors.optionalText("memo", 2000, "");
		Integer expected = null;
		if (body == null || !body.containsKey("expected_version")) {
			errors.add("expected_version", FieldErrors.REQUIRED);
		}
		else if (body.get("expected_version") != null) {
			expected = FieldErrors.integer(body.get("expected_version"));
			if (expected == null) {
				errors.add("expected_version", FieldErrors.INVALID_TYPE);
			}
			else if (expected < 0) {
				errors.add("expected_version", FieldErrors.INVALID_VALUE);
			}
		}
		errors.throwIfAny();

		Map<String, Object> record = find(eventPublicId);
		String internal = Json.str(record, "id");
		Integer current = currentVersion(internal, record);
		// 최초 저장은 expected_version=null, 이후는 마지막으로 읽은 version과 같아야 한다.
		if (!Objects.equals(current, expected)) {
			throw new ApiException(ResultCode.ACTION_VERSION_CONFLICT);
		}
		AiClient.Reply reply = ai.send(HttpMethod.PATCH, "/api/analyses/{id}",
				AiClient.json("status", status.aiValue, "note", memo), internal);
		if (reply.status() == 404) {
			throw new ApiException(ResultCode.DETECTION_NOT_FOUND);
		}
		if (!reply.ok()) {
			throw new ApiException(reply.status() >= 500 ? ResultCode.SERVER_UNAVAILABLE : ResultCode.VALIDATION_ERROR);
		}
		int next = current == null ? 0 : current + 1;
		store.saveActionVersion(internal, next);
		snapshots.recordsChanged();
		return action(eventPublicId, reply.body());
	}

	// ---------------------------------------------------------------- 근거 이미지

	public byte[] sceneImage(String eventPublicId, String sceneId) {
		Map<String, Object> record = find(eventPublicId);
		List<Map<String, Object>> frames = DetectionViews.frames(record);
		int index;
		try {
			index = Integer.parseInt(sceneId) - 1;
		}
		catch (NumberFormatException ex) {
			throw new ApiException(ResultCode.SCENE_NOT_FOUND);
		}
		if (index < 0 || index >= frames.size()) {
			throw new ApiException(ResultCode.SCENE_NOT_FOUND);
		}
		String name = Json.str(frames.get(index), "name");
		AiClient.Binary image;
		try {
			image = ai.getBinary("/api/media/{id}/{name}", Json.str(record, "id"), name);
		}
		catch (AiUnavailableException ex) {
			throw new ApiException(ResultCode.MEDIA_UNAVAILABLE);
		}
		if (image.status() == 404) {
			throw new ApiException(ResultCode.IMAGE_NOT_FOUND);
		}
		if (!image.ok()) {
			throw new ApiException(ResultCode.MEDIA_UNAVAILABLE);
		}
		return image.body();
	}

}

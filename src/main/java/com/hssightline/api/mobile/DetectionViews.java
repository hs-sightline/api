package com.hssightline.api.mobile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.hssightline.api.mobile.LocalStore.Kind;

import org.springframework.stereotype.Component;

/** AI 서비스 기록을 명세서의 감지 표현(유형·조치 상태·숫자 ID·장면)으로 바꾼다. */
@Component
public class DetectionViews {

	/** 명세서의 네 감지 유형. */
	public enum Type {

		FALL_SUSPECTED("낙상 의심 장면"), LONG_STAY("장기 체류 후보"), ZONE_PRESENCE("구역 내 사람 감지"),
		SCENE_ANALYSIS("장면 분석 기록");

		final String label;

		Type(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}

	}

	/** 조치 상태: AI 서비스 값 ↔ 명세서 값. */
	public enum ActionStatus {

		UNREVIEWED("unreviewed", "미확인"), IN_PROGRESS("attention", "확인 중"), RESOLVED("resolved", "처리 완료");

		final String aiValue;

		final String label;

		ActionStatus(String aiValue, String label) {
			this.aiValue = aiValue;
			this.label = label;
		}

		static ActionStatus fromAi(String value) {
			for (ActionStatus status : values()) {
				if (status.aiValue.equals(value)) {
					return status;
				}
			}
			return UNREVIEWED;
		}

		static ActionStatus parse(String value) {
			for (ActionStatus status : values()) {
				if (status.name().equals(value)) {
					return status;
				}
			}
			return null;
		}

	}

	private final LocalStore store;

	public DetectionViews(LocalStore store) {
		this.store = store;
	}

	public static Type type(Map<String, Object> record) {
		Map<String, Object> analysis = Json.map(record, "analysis");
		return typeOfKind(Json.str(analysis, "event_kind"), analysis.containsKey("live"));
	}

	public static Type typeOfKind(String kind, boolean live) {
		if ("fall_candidate".equals(kind)) {
			return Type.FALL_SUSPECTED;
		}
		if ("long_presence".equals(kind)) {
			return Type.LONG_STAY;
		}
		if ("zone_occupancy".equals(kind) || (kind == null && live)) {
			return Type.ZONE_PRESENCE;
		}
		return Type.SCENE_ANALYSIS;
	}

	public static ActionStatus status(Map<String, Object> record) {
		return ActionStatus.fromAi(Json.str(record, "status"));
	}

	public String eventId(Map<String, Object> record) {
		return store.publicId(Kind.EVENT, Json.str(record, "id"));
	}

	/** 관제 중 생긴 기록의 AI 세션 ID(hex). 업로드 분석 기록은 null. */
	public static String aiSessionId(Map<String, Object> record) {
		return Json.str(Json.map(Json.map(record, "analysis"), "live"), "session_id");
	}

	public String publicSessionId(Map<String, Object> record) {
		String session = aiSessionId(record);
		return session == null ? null : store.publicId(Kind.SESSION, session);
	}

	public static List<Map<String, Object>> frames(Map<String, Object> record) {
		return Json.list(Json.map(record, "analysis"), "frames");
	}

	public static String sceneImageUrl(String eventId, int index) {
		return "/api/mobile/detections/" + eventId + "/scenes/" + (index + 1) + "/image";
	}

	/** 목록 카드와 도우미 관련 기록에 쓰는 요약. */
	public Map<String, Object> summary(Map<String, Object> record) {
		String eventId = eventId(record);
		Type type = type(record);
		ActionStatus status = status(record);
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("event_id", eventId);
		item.put("type", type.name());
		item.put("type_label", type.label);
		item.put("location", Json.str(record, "location"));
		item.put("detected_at", Json.str(record, "created_at"));
		item.put("action_status", status.name());
		item.put("action_status_label", status.label);
		item.put("monitoring_session_id", publicSessionId(record));
		item.put("thumbnail_url", frames(record).isEmpty() ? null : sceneImageUrl(eventId, 0));
		return item;
	}

}

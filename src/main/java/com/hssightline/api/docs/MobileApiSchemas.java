package com.hssightline.api.docs;

import java.util.List;

import com.hssightline.api.mobile.DetectionViews.ActionStatus;
import com.hssightline.api.mobile.DetectionViews.Type;
import io.swagger.v3.oas.annotations.media.Schema;

/** 문서용 모델. 런타임의 Map 기반 검증·응답 동작은 변경하지 않는다. */
public final class MobileApiSchemas {
	private MobileApiSchemas() {}

	public static class Envelope<T> {
		@Schema(description = "성공 결과 코드. docs/result-codes.md 참고.") public String code;
		@Schema(description = "사용자 안내 문구") public String message;
		public T data;
	}
	public record Health(boolean ok, String service, String ai_service, boolean ai_reachable) {}
	public record AudioUpload(@Schema(type = "string", format = "binary", requiredMode = Schema.RequiredMode.REQUIRED, description = "WAV PCM 16bit·16kHz·mono, 최대 20초·1MiB") String file) {}
	public record FieldError(String field, String reason) {}
	public record ErrorResponse(
		@Schema(example = "VALIDATION_ERROR") String code,
		@Schema(example = "입력값을 확인해 주세요.") String message,
		@Schema(nullable = true) Object data, List<FieldError> details) {}

	public record CameraRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 50, example = "1층 복도") String camera_name,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 80, example = "중앙관 1층") String location,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 2048,
			description = "rtsp:// 또는 rtsps://. 실제 서버에서 접근 가능한 주소를 입력하세요.",
			example = "rtsp://192.168.0.10:554/stream") String rtsp_url) {}
	public record Roi(
		@Schema(minimum = "0", maximum = "100", example = "0") double left,
		@Schema(minimum = "0", maximum = "100", example = "0") double top,
		@Schema(minimum = "0", maximum = "100", example = "100") double right,
		@Schema(minimum = "0", maximum = "100", example = "100") double bottom) {}
	public record DetectionSettings(
		@Schema(defaultValue = "true") Boolean detect_falls,
		@Schema(defaultValue = "true") Boolean detect_presence,
		@Schema(allowableValues = {"15", "30", "60"}, defaultValue = "15") Integer presence_seconds,
		@Schema(description = "생략 시 전체 영역. left < right, top < bottom. 앱의 0~1 비율과 달리 0~100%.") Roi roi) {}
	public record StartRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "1001") String camera_id,
		DetectionSettings settings) {}
	public record ControlRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"PAUSE", "RESUME", "STOP"}, example = "PAUSE") String command) {}
	public record ActionRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) ActionStatus status,
		@Schema(maxLength = 2000, example = "현장 확인 후 안전 확보") String memo,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "0",
			description = "최초 저장은 null, 수정은 상세 조회의 action.version. 키 생략 불가.", example = "null") Integer expected_version) {}
	public record TurnRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 500, example = "확인할 감지 기록 알려줘") String question,
		@Schema(pattern = "[A-Za-z0-9-]{1,64}", example = "demo-turn-1",
			description = "재시도 시 같은 ID·본문 사용. 같은 ID에 다른 본문은 409.") String turn_id,
		@Schema(pattern = "\\d{1,18}", nullable = true, description = "선택한 감지 기록의 공개 ID") String selected_event_id) {}

	public record Counts(long unreviewed, long in_progress, long cameras) {}
	public record Metrics(@Schema(nullable = true) Long people_in_zone,
		@Schema(nullable = true) Double inference_ms, @Schema(nullable = true) Long session_detection_count) {}
	public record Monitoring(
		@Schema(allowableValues = {"IDLE", "PREPARING", "RUNNING", "PAUSED", "STOPPED", "ENDED", "FAILED"}) String status,
		@Schema(nullable = true, example = "1") String session_id,
		@Schema(nullable = true, example = "1001") String camera_id,
		String started_at, String ended_at, String end_reason, String last_error_code, String last_error_message,
		Long frame_number, String frame_captured_at, Metrics metrics) {}
	public record State(String connection, String server_instance_id, long detection_revision,
		String checked_at, Counts counts, Monitoring monitoring) {}
	public record Camera(String camera_id, String camera_name, String location,
		@Schema(allowableValues = {"DEMO", "RTSP"}) String type,
		String status, String status_label, String description, String current_session_id, String preview_asset_key) {}
	public record Cameras(List<Camera> items) {}
	public record CameraCreated(@Schema(example = "1001") String camera_id) {}
	public record SessionStarted(String session_id, String camera_id, String status, String started_at) {}
	public record DetectionSummary(String event_id, Type type, String type_label, String location,
		String detected_at, ActionStatus action_status, String action_status_label,
		String monitoring_session_id, String thumbnail_url) {}
	public record DetectionCounts(long all, long unreviewed, long in_progress, long resolved) {}
	public record DetectionPage(List<DetectionSummary> items, long total, DetectionCounts counts, String next_cursor) {}
	public record Action(String event_id, boolean exists, ActionStatus status, String status_label,
		String memo, @Schema(nullable = true) Integer version, String updated_at) {}
	public record Scene(String scene_id, int order, Double relative_seconds, String image_url) {}
	public record DetectionDetail(String event_id, Type type, String type_label, String location,
		String detected_at, ActionStatus action_status, String action_status_label,
		String monitoring_session_id, String thumbnail_url, String ai_description, String ai_notice,
		Action action, List<Scene> scenes) {}
	public record Conversation(String conversation_id, String created_at) {}
	public record RelatedDetection(String event_id, Type type, String type_label, String location,
		String detected_at, ActionStatus action_status) {}
	public record AssistantAction(
		@Schema(allowableValues = {"OPEN_DETECTION", "CONFIRM_ACTION_STATUS"}) String type,
		String event_id, ActionStatus status) {}
	public record Turn(String conversation_id, String turn_id, String question, String selected_event_id,
		@Schema(allowableValues = {"PROCESSING", "SUCCEEDED", "FAILED"}) String response_status,
		String answer, String failure_code, List<RelatedDetection> related_detections,
		List<AssistantAction> actions, String engine, String created_at, String completed_at) {}
	public record Transcription(String text, double audio_seconds, String engine) {}

	public static class StateResponse extends Envelope<State> {}
	public static class CamerasResponse extends Envelope<Cameras> {}
	public static class CameraCreatedResponse extends Envelope<CameraCreated> {}
	public static class SessionStartedResponse extends Envelope<SessionStarted> {}
	public static class MonitoringResponse extends Envelope<Monitoring> {}
	public static class DetectionsResponse extends Envelope<DetectionPage> {}
	public static class DetectionResponse extends Envelope<DetectionDetail> {}
	public static class ActionResponse extends Envelope<Action> {}
	public static class ConversationResponse extends Envelope<Conversation> {}
	public static class TurnResponse extends Envelope<Turn> {}
	public static class TranscriptionResponse extends Envelope<Transcription> {}
}

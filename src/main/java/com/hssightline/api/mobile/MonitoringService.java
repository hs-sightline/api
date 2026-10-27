package com.hssightline.api.mobile;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hssightline.api.ai.AiClient;
import com.hssightline.api.common.ApiException;
import com.hssightline.api.common.FieldErrors;
import com.hssightline.api.common.ResultCode;
import com.hssightline.api.mobile.DetectionViews.ActionStatus;
import com.hssightline.api.mobile.LocalStore.Kind;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

/**
 * 카메라 관리와 관제 세션(IF-01~IF-04). AI 서비스의 단일 모바일 관제(한 번에 카메라 1대)를
 * 명세서의 세션 자원으로 보여 주고, 종료된 세션의 종료·실패 사유를 기억한다.
 */
@Service
public class MonitoringService {

	private static final Logger log = LoggerFactory.getLogger(MonitoringService.class);

	private static final Map<String, String> DEMO_DESCRIPTIONS = Map.of(
			"demo-fall", "넘어지는 동작을 재연한 공개 영상입니다.",
			"demo-normal", "누워 있는 일상 동작을 담은 공개 영상입니다.");

	private static final Set<Integer> PRESENCE_SECONDS = Set.of(15, 30, 60);

	private static final int MAX_TRACKED_SESSIONS = 200;

	private final AiClient ai;

	private final AiSnapshots snapshots;

	private final LocalStore store;

	private final MobileProperties properties;

	private final String serverInstanceId = UUID.randomUUID().toString();

	/** AI 세션 ID(hex) → 세션 정보. 최근 세션만 기억한다. */
	private final Map<String, SessionInfo> sessions = new LinkedHashMap<>();

	public MonitoringService(AiClient ai, AiSnapshots snapshots, LocalStore store, MobileProperties properties) {
		this.ai = ai;
		this.snapshots = snapshots;
		this.store = store;
		this.properties = properties;
	}

	private static final class SessionInfo {

		final String aiId;

		final String publicId;

		final String cameraId;

		final Instant startedAt;

		String finalStatus;

		String endReason;

		ResultCode error;

		Instant endedAt;

		SessionInfo(String aiId, String publicId, String cameraId, Instant startedAt) {
			this.aiId = aiId;
			this.publicId = publicId;
			this.cameraId = cameraId;
			this.startedAt = startedAt;
		}

	}

	// ---------------------------------------------------------------- 상태

	public Map<String, Object> state(String sessionPublicId) {
		Map<String, Object> raw = snapshots.liveState();
		List<Map<String, Object>> records = snapshots.records();
		Map<String, Object> monitoring;
		synchronized (sessions) {
			observe(raw);
			if (sessionPublicId != null) {
				String aiId = store.internalId(Kind.SESSION, sessionPublicId)
					.orElseThrow(() -> new ApiException(ResultCode.SESSION_NOT_FOUND));
				SessionInfo info = sessions.get(aiId);
				if (info == null) {
					throw new ApiException(ResultCode.SESSION_NOT_FOUND);
				}
				monitoring = view(info, raw, records);
			}
			else {
				SessionInfo current = current(raw);
				monitoring = current == null ? idleView() : view(current, raw, records);
			}
		}
		long unreviewed = records.stream().filter(r -> DetectionViews.status(r) == ActionStatus.UNREVIEWED).count();
		long inProgress = records.stream().filter(r -> DetectionViews.status(r) == ActionStatus.IN_PROGRESS).count();
		Map<String, Object> counts = new LinkedHashMap<>();
		counts.put("unreviewed", unreviewed);
		counts.put("in_progress", inProgress);
		counts.put("cameras", snapshots.cameras().size());

		Map<String, Object> data = new LinkedHashMap<>();
		data.put("connection", "CONNECTED");
		data.put("server_instance_id", serverInstanceId);
		data.put("detection_revision", records.size());
		data.put("checked_at", Instant.now().toString());
		data.put("counts", counts);
		data.put("monitoring", monitoring);
		return data;
	}

	private Map<String, Object> idleView() {
		Map<String, Object> view = new LinkedHashMap<>();
		view.put("status", "IDLE");
		view.put("session_id", null);
		view.put("camera_id", null);
		view.put("metrics", emptyMetrics());
		return view;
	}

	private Map<String, Object> view(SessionInfo info, Map<String, Object> raw, List<Map<String, Object>> records) {
		boolean isCurrent = info.aiId.equals(Json.str(raw, "session_id")) && info.finalStatus == null;
		String status = isCurrent ? liveStatus(raw) : info.finalStatus;
		Map<String, Object> result = Json.map(raw, "result");
		Map<String, Object> view = new LinkedHashMap<>();
		view.put("status", status);
		view.put("session_id", info.publicId);
		view.put("camera_id", info.cameraId);
		view.put("started_at", info.startedAt.toString());
		view.put("ended_at", info.endedAt == null ? null : info.endedAt.toString());
		view.put("end_reason", info.endReason);
		view.put("last_error_code", info.error == null ? null : info.error.name());
		view.put("last_error_message", info.error == null ? null : info.error.message());
		view.put("frame_number", isCurrent ? Json.longValue(raw, "frame_seq") : null);
		view.put("frame_captured_at", isCurrent ? Json.str(result, "captured_at") : null);
		if (isCurrent && "RUNNING".equals(status) && !result.isEmpty()) {
			Map<String, Object> metrics = new LinkedHashMap<>();
			Double detector = Json.num(result, "inference_ms");
			Double pose = Json.num(result, "pose_ms");
			metrics.put("people_in_zone", Json.map(result, "rule").get("people_in_zone"));
			metrics.put("inference_ms", detector == null ? null : Math.round(detector + (pose == null ? 0 : pose)));
			metrics.put("session_detection_count",
					records.stream().filter(r -> info.aiId.equals(DetectionViews.aiSessionId(r))).count());
			view.put("metrics", metrics);
		}
		else {
			// 분석 전·일시정지·종료는 "—"로 표시하도록 null을 준다(0과 구분).
			view.put("metrics", emptyMetrics());
		}
		return view;
	}

	private static Map<String, Object> emptyMetrics() {
		Map<String, Object> metrics = new LinkedHashMap<>();
		metrics.put("people_in_zone", null);
		metrics.put("inference_ms", null);
		metrics.put("session_detection_count", null);
		return metrics;
	}

	private static String liveStatus(Map<String, Object> raw) {
		if (Json.bool(raw, "running")) {
			if (Json.bool(raw, "paused")) {
				return "PAUSED";
			}
			return Json.longValue(raw, "frame_seq") == 0 ? "PREPARING" : "RUNNING";
		}
		if (raw.get("error") != null) {
			return "FAILED";
		}
		return Json.bool(raw, "ended") ? "ENDED" : "STOPPED";
	}

	/** AI 서비스 상태를 보고 끝난 세션의 종료 사유를 기록한다. sessions 잠금 안에서 부른다. */
	private void observe(Map<String, Object> raw) {
		String currentId = Json.str(raw, "session_id");
		boolean running = Json.bool(raw, "running");
		if (currentId != null && !sessions.containsKey(currentId)) {
			// 기존 경로(/api/mobile/cameras/{id}/start)로 시작한 세션도 추적한다.
			String camera = Json.str(raw, "camera_id");
			track(new SessionInfo(currentId, store.publicId(Kind.SESSION, currentId),
					camera == null ? null : store.publicId(Kind.CAMERA, camera), Instant.now()));
		}
		for (SessionInfo info : sessions.values()) {
			if (info.finalStatus != null) {
				continue;
			}
			if (!info.aiId.equals(currentId)) {
				finish(info, "STOPPED", currentId == null ? "STOPPED" : "SWITCHED", null);
			}
			else if (!running) {
				Object error = raw.get("error");
				if (error != null) {
					finish(info, "FAILED", "ERROR", errorCode(error.toString(), Json.longValue(raw, "frame_seq")));
				}
				else if (Json.bool(raw, "ended")) {
					finish(info, "ENDED", "SOURCE_ENDED", null);
				}
				else {
					finish(info, "STOPPED", "USER_STOP", null);
				}
			}
		}
	}

	private static ResultCode errorCode(String detail, long frames) {
		if (detail.contains("연결할 수 없습니다") && frames == 0) {
			return ResultCode.CAMERA_CONNECTION_FAILED;
		}
		if (detail.contains("연결이 끊겼습니다") || detail.contains("연결할 수 없습니다")) {
			return ResultCode.FRAME_UNAVAILABLE;
		}
		return ResultCode.ANALYSIS_UNAVAILABLE;
	}

	private static void finish(SessionInfo info, String status, String reason, ResultCode error) {
		info.finalStatus = status;
		info.endReason = reason;
		info.error = error;
		info.endedAt = Instant.now();
	}

	private void track(SessionInfo info) {
		sessions.put(info.aiId, info);
		if (sessions.size() > MAX_TRACKED_SESSIONS) {
			Iterator<String> oldest = sessions.keySet().iterator();
			oldest.next();
			oldest.remove();
		}
	}

	private SessionInfo current(Map<String, Object> raw) {
		String currentId = Json.str(raw, "session_id");
		return currentId == null ? null : sessions.get(currentId);
	}

	// ---------------------------------------------------------------- 카메라

	public Map<String, Object> cameras() {
		Map<String, Object> raw = snapshots.liveState();
		List<Map<String, Object>> items = new ArrayList<>();
		synchronized (sessions) {
			observe(raw);
			for (Map<String, Object> camera : snapshots.cameras()) {
				items.add(cameraView(camera, raw));
			}
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("items", items);
		return data;
	}

	private Map<String, Object> cameraView(Map<String, Object> camera, Map<String, Object> raw) {
		String internalId = Json.str(camera, "id");
		boolean demo = "sample".equals(Json.str(camera, "kind"));
		boolean current = internalId.equals(Json.str(raw, "camera_id"));
		String status = switch (String.valueOf(Json.str(camera, "status"))) {
			case "live" -> current && Json.longValue(raw, "frame_seq") == 0 ? "PREPARING" : "RUNNING";
			case "paused" -> "PAUSED";
			case "error" -> "ERROR";
			default -> "IDLE";
		};
		String label = switch (status) {
			case "PREPARING" -> "영상 준비 중";
			case "RUNNING" -> "분석 중";
			case "PAUSED" -> "일시정지";
			case "ERROR" -> "연결 확인 필요";
			default -> "대기";
		};
		SessionInfo session = current ? current(raw) : null;
		Map<String, Object> view = new LinkedHashMap<>();
		view.put("camera_id", store.publicId(Kind.CAMERA, internalId));
		view.put("camera_name", Json.str(camera, "name"));
		view.put("location", Json.str(camera, "location"));
		view.put("type", demo ? "DEMO" : "RTSP");
		view.put("status", status);
		view.put("status_label", label);
		// RTSP 주소(자격증명이 들어 있을 수 있음)는 응답에 넣지 않는다.
		view.put("description", demo ? DEMO_DESCRIPTIONS.getOrDefault(internalId, "공개 재연 영상입니다.") : null);
		view.put("preview_asset_key", demo ? internalId : null);
		view.put("current_session_id",
				session != null && !"IDLE".equals(status) && session.finalStatus == null ? session.publicId : null);
		return view;
	}

	public String registerCamera(Map<String, Object> body) {
		FieldErrors errors = new FieldErrors(body);
		String name = errors.requiredText("camera_name", 50);
		String location = errors.requiredText("location", 80);
		String url = errors.requiredText("rtsp_url", 2048);
		URI uri = null;
		if (url != null) {
			uri = parseRtsp(url);
			if (uri == null) {
				errors.add("rtsp_url", FieldErrors.INVALID_FORMAT);
			}
		}
		errors.throwIfAny();
		if (!hostAllowed(uri)) {
			throw new ApiException(ResultCode.CAMERA_HOST_NOT_ALLOWED);
		}
		AiClient.Reply reply = ai.send(HttpMethod.POST, "/api/mobile/cameras",
				AiClient.json("name", name, "location", location, "kind", "rtsp", "source", url));
		if (!reply.ok()) {
			log.warn("AI camera registration failed: {} {}", reply.status(), reply.detail());
			throw new ApiException(reply.status() >= 500 ? ResultCode.SERVER_UNAVAILABLE : ResultCode.VALIDATION_ERROR);
		}
		snapshots.camerasChanged();
		return store.publicId(Kind.CAMERA, Json.str(reply.body(), "id"));
	}

	private static URI parseRtsp(String url) {
		if (url.chars().anyMatch(c -> Character.isWhitespace(c) || c < 32)) {
			return null;
		}
		try {
			URI uri = new URI(url);
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			if (!scheme.equals("rtsp") && !scheme.equals("rtsps") || uri.getHost() == null || uri.getFragment() != null) {
				return null;
			}
			return uri;
		}
		catch (Exception ex) {
			return null;
		}
	}

	private boolean hostAllowed(URI uri) {
		List<String> allowed = properties.allowedCameraHosts() == null ? List.of()
				: properties.allowedCameraHosts().stream()
					.map(entry -> entry.strip().toLowerCase(Locale.ROOT))
					.filter(entry -> !entry.isEmpty())
					.toList();
		if (allowed.isEmpty()) {
			return true;
		}
		String host = uri.getHost().toLowerCase(Locale.ROOT);
		int port = uri.getPort() == -1 ? 554 : uri.getPort();
		return allowed.stream().anyMatch(entry -> entry.equals(host) || entry.equals(host + ":" + port));
	}

	public void deleteCamera(String cameraPublicId) {
		String internalId = store.internalId(Kind.CAMERA, cameraPublicId)
			.orElseThrow(() -> new ApiException(ResultCode.CAMERA_NOT_FOUND));
		Map<String, Object> camera = findCamera(internalId)
			.orElseThrow(() -> new ApiException(ResultCode.CAMERA_NOT_FOUND));
		if ("sample".equals(Json.str(camera, "kind"))) {
			throw new ApiException(ResultCode.DEMO_CAMERA_DELETE_FORBIDDEN);
		}
		Map<String, Object> raw = snapshots.liveState();
		if (internalId.equals(Json.str(raw, "camera_id")) && Json.bool(raw, "running")) {
			throw new ApiException(ResultCode.CAMERA_IN_USE);
		}
		AiClient.Reply reply = ai.send(HttpMethod.DELETE, "/api/mobile/cameras/{id}", null, internalId);
		snapshots.camerasChanged();
		if (reply.status() == 404) {
			throw new ApiException(ResultCode.CAMERA_NOT_FOUND);
		}
		if (reply.status() == 400) {
			throw new ApiException(ResultCode.DEMO_CAMERA_DELETE_FORBIDDEN);
		}
		if (!reply.ok()) {
			throw new ApiException(ResultCode.SERVER_UNAVAILABLE);
		}
	}

	private Optional<Map<String, Object>> findCamera(String internalId) {
		snapshots.camerasChanged();
		return snapshots.cameras().stream().filter(c -> internalId.equals(Json.str(c, "id"))).findFirst();
	}

	// ---------------------------------------------------------------- 관제 세션

	public Map<String, Object> start(Map<String, Object> body) {
		FieldErrors errors = new FieldErrors(body);
		Map<String, Object> settings = Json.map(body == null ? null : body.get("settings"));
		if (body != null && body.get("settings") != null && !(body.get("settings") instanceof Map)) {
			errors.add("settings", FieldErrors.INVALID_TYPE);
		}
		// 관심 구역 오류는 일반 입력 오류보다 먼저 INVALID_ROI로 돌려준다.
		double[] roi = roi(settings.get("roi"));
		String cameraPublicId = errors.requiredText("camera_id", 18);
		boolean falls = errors.optionalBoolean(settings, "detect_falls", "settings.detect_falls", true);
		boolean presence = errors.optionalBoolean(settings, "detect_presence", "settings.detect_presence", true);
		int presenceSeconds = 15;
		Object rawSeconds = settings.get("presence_seconds");
		if (rawSeconds != null) {
			Integer seconds = FieldErrors.integer(rawSeconds);
			if (seconds == null) {
				errors.add("settings.presence_seconds", FieldErrors.INVALID_TYPE);
			}
			else if (!PRESENCE_SECONDS.contains(seconds)) {
				errors.add("settings.presence_seconds", FieldErrors.INVALID_VALUE);
			}
			else {
				presenceSeconds = seconds;
			}
		}
		errors.throwIfAny();

		String cameraId = store.internalId(Kind.CAMERA, cameraPublicId)
			.orElseThrow(() -> new ApiException(ResultCode.CAMERA_NOT_FOUND));
		findCamera(cameraId).orElseThrow(() -> new ApiException(ResultCode.CAMERA_NOT_FOUND));
		Map<String, Object> raw = snapshots.liveState();
		if (cameraId.equals(Json.str(raw, "camera_id")) && Json.bool(raw, "running")) {
			throw new ApiException(ResultCode.SESSION_ALREADY_ACTIVE);
		}
		Map<String, Object> config = AiClient.json(
				"roi", List.of(roi[0] / 100, roi[1] / 100, roi[2] / 100, roi[3] / 100),
				"dwell_seconds", 3, "min_people", 1,
				"detect_falls", falls, "detect_presence", presence, "presence_seconds", presenceSeconds);
		AiClient.Reply reply = ai.send(HttpMethod.POST, "/api/mobile/cameras/{id}/start", config, cameraId);
		if (!reply.ok()) {
			throw new ApiException(startError(reply));
		}
		snapshots.camerasChanged();
		String aiSession = Json.str(reply.body(), "session_id");
		SessionInfo info = new SessionInfo(aiSession, store.publicId(Kind.SESSION, aiSession), cameraPublicId,
				Instant.now());
		synchronized (sessions) {
			track(info);
			observe(reply.body());
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("session_id", info.publicId);
		data.put("camera_id", cameraPublicId);
		data.put("status", "PREPARING");
		data.put("started_at", info.startedAt.toString());
		return data;
	}

	private static ResultCode startError(AiClient.Reply reply) {
		String detail = reply.detail();
		return switch (reply.status()) {
			case 409 -> detail.contains("다른 화면") ? ResultCode.WEB_CONTROL_ACTIVE : ResultCode.SESSION_BUSY;
			case 503 -> ResultCode.SESSION_BUSY;
			case 404 -> detail.contains("카메라를") ? ResultCode.CAMERA_NOT_FOUND : ResultCode.ANALYSIS_UNAVAILABLE;
			case 422 -> {
				log.error("AI rejected the monitoring config: {}", reply.body());
				yield ResultCode.INTERNAL_ERROR;
			}
			default -> ResultCode.ANALYSIS_UNAVAILABLE;
		};
	}

	/** {left, top, right, bottom} 0~100. 없으면 영상 전체. 잘못되면 INVALID_ROI. */
	private static double[] roi(Object value) {
		if (value == null) {
			return new double[] { 0, 0, 100, 100 };
		}
		Map<String, Object> roi = Json.map(value);
		double[] edges = new double[4];
		String[] names = { "left", "top", "right", "bottom" };
		for (int i = 0; i < names.length; i++) {
			if (!(roi.get(names[i]) instanceof Number n) || !Double.isFinite(n.doubleValue())
					|| n.doubleValue() < 0 || n.doubleValue() > 100) {
				throw new ApiException(ResultCode.INVALID_ROI);
			}
			edges[i] = n.doubleValue();
		}
		if (edges[0] >= edges[2] || edges[1] >= edges[3]) {
			throw new ApiException(ResultCode.INVALID_ROI);
		}
		return edges;
	}

	public record ControlResult(ResultCode code, Map<String, Object> monitoring) {
	}

	public ControlResult control(String sessionPublicId, Map<String, Object> body) {
		FieldErrors errors = new FieldErrors(body);
		String command = errors.requiredText("command", 10);
		if (command != null && !Set.of("PAUSE", "RESUME", "STOP").contains(command)) {
			errors.add("command", FieldErrors.INVALID_VALUE);
		}
		errors.throwIfAny();
		String aiId = store.internalId(Kind.SESSION, sessionPublicId)
			.orElseThrow(() -> new ApiException(ResultCode.SESSION_NOT_FOUND));

		Map<String, Object> raw = snapshots.liveState();
		boolean isCurrent;
		boolean paused = Json.bool(raw, "paused");
		synchronized (sessions) {
			observe(raw);
			SessionInfo info = sessions.get(aiId);
			if (info == null) {
				throw new ApiException(ResultCode.SESSION_NOT_FOUND);
			}
			isCurrent = info.finalStatus == null;
		}
		if (!isCurrent) {
			// 종료된 세션에 STOP을 다시 보내면 오류 대신 SESSION_STOPPED를 돌려준다.
			if ("STOP".equals(command)) {
				return new ControlResult(ResultCode.SESSION_STOPPED, monitoringOf(aiId));
			}
			throw new ApiException(ResultCode.INVALID_SESSION_STATE);
		}
		ResultCode code;
		String path;
		switch (command) {
			case "PAUSE" -> {
				if (paused) {
					throw new ApiException(ResultCode.INVALID_SESSION_STATE);
				}
				code = ResultCode.SESSION_PAUSED;
				path = "/api/mobile/pause";
			}
			case "RESUME" -> {
				if (!paused) {
					throw new ApiException(ResultCode.INVALID_SESSION_STATE);
				}
				code = ResultCode.SESSION_RESUMED;
				path = "/api/mobile/resume";
			}
			default -> {
				code = ResultCode.SESSION_STOPPED;
				path = "/api/mobile/stop";
			}
		}
		AiClient.Reply reply = ai.send(HttpMethod.POST, path, null);
		if (!reply.ok()) {
			if (reply.status() == 409 || reply.status() == 410) {
				throw new ApiException(ResultCode.INVALID_SESSION_STATE);
			}
			throw new ApiException(reply.status() == 503 ? ResultCode.SESSION_BUSY : ResultCode.ANALYSIS_UNAVAILABLE);
		}
		snapshots.camerasChanged();
		synchronized (sessions) {
			observe(reply.body());
			SessionInfo info = sessions.get(aiId);
			if ("STOP".equals(command) && info != null && "STOPPED".equals(info.finalStatus)) {
				info.endReason = "USER_STOP";
			}
		}
		return new ControlResult(code, monitoringOf(aiId));
	}

	private Map<String, Object> monitoringOf(String aiId) {
		Map<String, Object> raw = snapshots.liveState();
		List<Map<String, Object>> records = snapshots.records();
		synchronized (sessions) {
			observe(raw);
			return view(sessions.get(aiId), raw, records);
		}
	}

	/** 최신 장면. null이면 아직 첫 장면이 준비되지 않았다(204 FRAME_PENDING). */
	public record Frame(byte[] jpeg, long number, String capturedAt) {
	}

	public Frame frame(String sessionPublicId) {
		String aiId = store.internalId(Kind.SESSION, sessionPublicId)
			.orElseThrow(() -> new ApiException(ResultCode.SESSION_NOT_FOUND));
		Map<String, Object> raw = snapshots.liveState();
		synchronized (sessions) {
			observe(raw);
			SessionInfo info = sessions.get(aiId);
			if (info == null) {
				throw new ApiException(ResultCode.SESSION_NOT_FOUND);
			}
			if (info.finalStatus != null) {
				// 실패한 세션은 실패 원인을, 정상 종료한 세션은 SESSION_ENDED를 돌려준다.
				throw new ApiException(info.error != null ? info.error : ResultCode.SESSION_ENDED);
			}
		}
		AiClient.Binary image = ai.getBinary("/api/mobile/frame.jpg");
		if (image.status() == 404) {
			return null;
		}
		if (!image.ok() || image.body().length == 0) {
			throw new ApiException(ResultCode.FRAME_UNAVAILABLE);
		}
		Map<String, Object> result = Json.map(raw, "result");
		long frameNumber = Json.longValue(raw, "frame_seq");
		byte[] jpeg = image.body();
		// 분석 중이고 분석 결과가 이 장면과 거의 같은 시점(2프레임 이내)일 때만 박스를 그린다.
		if (!Json.bool(raw, "paused") && !result.isEmpty() && Math.abs(Json.longValue(result, "seq") - frameNumber) <= 2) {
			jpeg = FrameAnnotator.draw(jpeg, Json.list(result, "detections"));
		}
		return new Frame(jpeg, frameNumber, Json.str(result, "captured_at"));
	}

	/** 도우미 질문에 넘길 현재 AI 관제 세션 ID(hex). 분석 중이 아니면 null. */
	public String currentAiSession() {
		Map<String, Object> raw = snapshots.liveState();
		return Json.bool(raw, "running") ? Json.str(raw, "session_id") : null;
	}

}

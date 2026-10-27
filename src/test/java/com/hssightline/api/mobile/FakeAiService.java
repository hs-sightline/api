package com.hssightline.api.mobile;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * 테스트용 가짜 AI 서비스. 실제 FastAPI(hs-sightline/ai)의 모바일·기록·도우미·음성 경로를
 * 최소한으로 흉내 낸다. 한 번에 카메라 1대만 관제하는 규칙도 같다.
 */
final class FakeAiService {

	static final String FALL_ID = "a".repeat(32);

	static final String PRESENCE_ID = "b".repeat(32);

	static final String UPLOAD_ID = "c".repeat(32);

	static final String LIVE_SESSION = "d".repeat(32);

	static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, (byte) 0xFF, (byte) 0xD9 };

	private final HttpServer server;

	final Map<String, Object> state = new LinkedHashMap<>();

	final List<Map<String, Object>> cameras = new ArrayList<>();

	final List<Map<String, Object>> records = new ArrayList<>();

	volatile String lastAssistantQuery = "";

	volatile int speechStatus = 200;

	FakeAiService() throws IOException {
		reset();
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", this::handle);
		server.start();
	}

	int port() {
		return server.getAddress().getPort();
	}

	void stop() {
		server.stop(0);
	}

	synchronized void reset() {
		state.clear();
		state.putAll(emptyState());
		cameras.clear();
		cameras.add(camera("demo-fall", "낙상 시연 카메라", "공개 재연 영상", "sample", "fall"));
		cameras.add(camera("demo-normal", "일상동작 시연 카메라", "공개 재연 영상", "sample", "normal"));
		records.clear();
		records.add(record(PRESENCE_ID, "주차장 입구", "2026-10-27T02:00:00+00:00", "attention", "현장 확인 요청",
				"long_presence", LIVE_SESSION, List.of(frame("frame-0.jpg", 30.0)), 30.0));
		records.add(record(FALL_ID, "1층 복도", "2026-10-27T01:00:00+00:00", "unreviewed", "", "fall_candidate",
				LIVE_SESSION, List.of(frame("frame-0.jpg", 10.0), frame("frame-1.jpg", 11.5), frame("missing.jpg", 12.0)),
				12.0));
		records.add(record(UPLOAD_ID, "생활실", "2026-10-27T00:30:00+00:00", "resolved", "점검 완료", null, null,
				List.of(frame("frame-0.jpg", 0.0)), null));
	}

	private static Map<String, Object> emptyState() {
		Map<String, Object> s = new LinkedHashMap<>();
		s.put("camera_id", null);
		s.put("session_id", null);
		s.put("running", false);
		s.put("paused", false);
		s.put("ended", false);
		s.put("error", null);
		s.put("frame_seq", 0);
		s.put("source_time", 0.0);
		s.put("result", null);
		return s;
	}

	private static Map<String, Object> camera(String id, String name, String location, String kind, String source) {
		Map<String, Object> c = new LinkedHashMap<>();
		c.put("id", id);
		c.put("name", name);
		c.put("location", location);
		c.put("kind", kind);
		c.put("source", source);
		return c;
	}

	private static Map<String, Object> frame(String name, double timestamp) {
		return Map.of("name", name, "timestamp", timestamp);
	}

	private static Map<String, Object> record(String id, String location, String createdAt, String status, String note,
			String kind, String session, List<Map<String, Object>> frames, Double sourceTime) {
		Map<String, Object> analysis = new LinkedHashMap<>();
		analysis.put("frames", frames);
		analysis.put("source", "original.jpg");
		analysis.put("text", location + "에서 감지된 후보입니다.");
		if (kind != null) {
			analysis.put("event_kind", kind);
		}
		if (session != null) {
			analysis.put("live", Map.of("session_id", session, "source_time", sourceTime, "config", Map.of("source", "file")));
		}
		Map<String, Object> r = new LinkedHashMap<>();
		r.put("id", id);
		r.put("filename", "영상 재생");
		r.put("location", location);
		r.put("created_at", createdAt);
		r.put("status", status);
		r.put("note", note);
		r.put("updated_at", createdAt);
		r.put("analysis", analysis);
		return r;
	}

	/** 관제가 첫 장면을 받은 상태로 만든다. */
	synchronized void deliverFrame() {
		state.put("frame_seq", 5);
		state.put("result", Map.of("inference_ms", 41.5, "pose_ms", 20.0, "captured_at", "2026-10-27T03:00:00+00:00",
				"rule", Map.of("people_in_zone", 2)));
	}

	/** RTSP 최초 연결 실패처럼 관제 작업이 실패한 상태로 만든다. */
	synchronized void failConnection() {
		state.put("running", false);
		state.put("paused", false);
		state.put("error", "영상을 연결할 수 없습니다. 카메라 주소와 네트워크를 확인해 주세요.");
	}

	private void handle(HttpExchange exchange) throws IOException {
		try {
			route(exchange);
		}
		catch (RuntimeException ex) {
			send(exchange, 500, Map.of("detail", String.valueOf(ex)));
		}
	}

	private synchronized void route(HttpExchange exchange) throws IOException {
		String method = exchange.getRequestMethod();
		String path = exchange.getRequestURI().getPath();
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		Matcher m;
		if (path.equals("/api/health")) {
			send(exchange, 200, Map.of("ok", true, "service", "ai"));
		}
		else if (path.equals("/api/mobile/state")) {
			send(exchange, 200, state);
		}
		else if (path.equals("/api/mobile/cameras") && method.equals("GET")) {
			List<Map<String, Object>> items = new ArrayList<>();
			for (Map<String, Object> c : cameras) {
				Map<String, Object> view = new LinkedHashMap<>(c);
				String status = "idle";
				if (c.get("id").equals(state.get("camera_id"))) {
					if (state.get("error") != null) {
						status = "error";
					}
					else if (Boolean.TRUE.equals(state.get("running"))) {
						status = Boolean.TRUE.equals(state.get("paused")) ? "paused" : "live";
					}
				}
				view.put("status", status);
				items.add(view);
			}
			send(exchange, 200, Map.of("items", items));
		}
		else if (path.equals("/api/mobile/cameras") && method.equals("POST")) {
			Map<String, Object> c = camera("camera-" + UUID.randomUUID().toString().replace("-", ""), field(body, "name"),
					field(body, "location"), "rtsp", field(body, "source"));
			cameras.add(c);
			Map<String, Object> view = new LinkedHashMap<>(c);
			view.put("status", "idle");
			send(exchange, 200, view);
		}
		else if ((m = Pattern.compile("/api/mobile/cameras/([^/]+)").matcher(path)).matches() && method.equals("DELETE")) {
			String id = m.group(1);
			if (id.startsWith("demo-")) {
				send(exchange, 400, Map.of("detail", "기본 시연 카메라는 삭제할 수 없습니다."));
			}
			else if (cameras.removeIf(c -> c.get("id").equals(id))) {
				send(exchange, 200, Map.of("deleted", true));
			}
			else {
				send(exchange, 404, Map.of("detail", "카메라를 찾을 수 없습니다."));
			}
		}
		else if ((m = Pattern.compile("/api/mobile/cameras/([^/]+)/start").matcher(path)).matches()) {
			String id = m.group(1);
			if (cameras.stream().noneMatch(c -> c.get("id").equals(id))) {
				send(exchange, 404, Map.of("detail", "카메라를 찾을 수 없습니다."));
				return;
			}
			if (!body.contains("\"roi\":[0.1,0.2,0.9,0.8]") && !body.contains("\"roi\":[0.0,0.0,1.0,1.0]")) {
				send(exchange, 422, Map.of("detail", "unexpected roi " + body));
				return;
			}
			state.clear();
			state.putAll(emptyState());
			state.put("camera_id", id);
			state.put("session_id", UUID.randomUUID().toString().replace("-", ""));
			state.put("running", true);
			send(exchange, 200, state);
		}
		else if (path.equals("/api/mobile/pause") || path.equals("/api/mobile/resume")) {
			if (!Boolean.TRUE.equals(state.get("running"))) {
				send(exchange, 409, Map.of("detail", "실행 중인 카메라가 없습니다."));
				return;
			}
			state.put("paused", path.endsWith("pause"));
			state.put("result", null);
			send(exchange, 200, state);
		}
		else if (path.equals("/api/mobile/stop")) {
			state.put("running", false);
			state.put("paused", false);
			send(exchange, 200, state);
		}
		else if (path.equals("/api/mobile/frame.jpg")) {
			if (((Number) state.get("frame_seq")).intValue() == 0) {
				send(exchange, 404, Map.of("detail", "새 장면을 기다리고 있습니다."));
			}
			else {
				sendBytes(exchange, 200, "image/jpeg", JPEG);
			}
		}
		else if (path.equals("/api/analyses")) {
			send(exchange, 200, Map.of("items", records));
		}
		else if ((m = Pattern.compile("/api/analyses/([^/]+)").matcher(path)).matches()) {
			String id = m.group(1);
			Map<String, Object> r = records.stream().filter(x -> x.get("id").equals(id)).findFirst().orElse(null);
			if (r == null) {
				send(exchange, 404, Map.of("detail", "기록을 찾을 수 없습니다."));
				return;
			}
			if (method.equals("PATCH")) {
				r.put("status", field(body, "status"));
				r.put("note", field(body, "note"));
				r.put("updated_at", "2026-10-27T04:00:00+00:00");
			}
			send(exchange, 200, r);
		}
		else if ((m = Pattern.compile("/api/media/([^/]+)/([^/]+)").matcher(path)).matches()) {
			if (m.group(2).equals("missing.jpg")) {
				send(exchange, 404, Map.of("detail", "파일을 찾을 수 없습니다."));
			}
			else {
				sendBytes(exchange, 200, "image/jpeg", JPEG);
			}
		}
		else if (path.equals("/api/assistant/query")) {
			lastAssistantQuery = body;
			if (body.contains("느린 질문")) {
				try {
					Thread.sleep(2500);
				}
				catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
			}
			Map<String, Object> related = Map.of("id", FALL_ID, "location", "1층 복도", "created_at",
					"2026-10-27T01:00:00+00:00", "status", "unreviewed", "kind", "fall_candidate", "label", "낙상 후보");
			send(exchange, 200, Map.of("question", field(body, "question"), "intent", "records",
					"answer", "오늘 낙상 후보는 1건입니다.", "records", List.of(related), "engine", "llm",
					"actions", List.of(Map.of("type", "open_record", "record_id", FALL_ID))));
		}
		else if (path.equals("/api/speech/transcribe")) {
			if (!body.contains("filename=\"speech.wav\"") || !body.contains("RIFF")) {
				send(exchange, 400, Map.of("detail", "음성 파일을 읽을 수 없습니다."));
			}
			else if (speechStatus != 200) {
				send(exchange, speechStatus, Map.of("detail", "인식 실패"));
			}
			else {
				send(exchange, 200, Map.of("text", " 오늘 낙상 후보 보여줘 ", "audio_seconds", 1.0, "engine", "Whisper base"));
			}
		}
		else {
			send(exchange, 404, Map.of("detail", "not found"));
		}
	}

	private static String field(String json, String name) {
		Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
		return m.find() ? m.group(1) : null;
	}

	private static void send(HttpExchange exchange, int status, Object body) throws IOException {
		sendBytes(exchange, status, "application/json", toJson(body).getBytes(StandardCharsets.UTF_8));
	}

	private static void sendBytes(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
		exchange.getResponseHeaders().add("Content-Type", type);
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	static String toJson(Object value) {
		if (value == null) {
			return "null";
		}
		if (value instanceof String s) {
			return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
		}
		if (value instanceof Number || value instanceof Boolean) {
			return value.toString();
		}
		if (value instanceof Map<?, ?> map) {
			StringBuilder out = new StringBuilder("{");
			for (Map.Entry<?, ?> e : map.entrySet()) {
				if (out.length() > 1) {
					out.append(',');
				}
				out.append(toJson(String.valueOf(e.getKey()))).append(':').append(toJson(e.getValue()));
			}
			return out.append('}').toString();
		}
		if (value instanceof List<?> list) {
			StringBuilder out = new StringBuilder("[");
			for (Object item : list) {
				if (out.length() > 1) {
					out.append(',');
				}
				out.append(toJson(item));
			}
			return out.append(']').toString();
		}
		throw new IllegalArgumentException(value.getClass().toString());
	}

}

package com.hssightline.api.mobile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** API 명세서의 /api/mobile/** 계약을 가짜 AI 서비스에 대해 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MobileApiTests {

	private static final FakeAiService fakeAi = start();

	private static final Path dataDir = tempDir();

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	@LocalServerPort
	private int port;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("sightline.ai.url", () -> "http://127.0.0.1:" + fakeAi.port());
		registry.add("sightline.mobile.data-dir", dataDir::toString);
		registry.add("sightline.mobile.cache-ttl", () -> "0ms");
		registry.add("sightline.mobile.assistant-wait", () -> "1s");
	}

	@AfterAll
	static void stopFakeAi() {
		fakeAi.stop();
	}

	@BeforeEach
	void resetFakeAi() {
		fakeAi.reset();
	}

	// ------------------------------------------------------------ 상태·카메라

	@Test
	@Order(1)
	void stateUsesCommonEnvelope() throws Exception {
		HttpResponse<String> res = get("/api/mobile/state");
		assertThat(res.statusCode()).isEqualTo(200);
		assertThat(res.body()).startsWith("{\"code\":\"STATE_FETCHED\",\"message\":\"서버와 관제 상태를 조회했어요.\",\"data\":{")
			.contains("\"connection\":\"CONNECTED\"", "\"detection_revision\":3", "\"status\":\"IDLE\"",
					"\"counts\":{\"unreviewed\":1,\"in_progress\":1,\"cameras\":2}", "\"server_instance_id\":\"")
			.doesNotContain("\"details\"");
	}

	@Test
	@Order(2)
	void camerasHaveNumericIdsAndNoStreamAddress() throws Exception {
		get("/api/mobile/cameras");
		post("/api/mobile/cameras", "{\"camera_name\":\"정문\",\"location\":\"정문 앞\",\"rtsp_url\":\"rtsp://admin:secret@10.0.0.5:554/live\"}");
		HttpResponse<String> res = get("/api/mobile/cameras");
		assertThat(res.statusCode()).isEqualTo(200);
		assertThat(res.body()).contains("\"code\":\"CAMERAS_FETCHED\"",
				"{\"camera_id\":\"1001\",\"camera_name\":\"낙상 시연 카메라\",\"location\":\"공개 재연 영상\",\"type\":\"DEMO\",\"status\":\"IDLE\"",
				"\"preview_asset_key\":\"demo-fall\"", "\"camera_id\":\"1002\"", "\"type\":\"RTSP\"")
			.doesNotContain("secret", "rtsp://");
	}

	@Test
	@Order(3)
	void cameraRegistrationValidatesFields() throws Exception {
		HttpResponse<String> empty = post("/api/mobile/cameras", "{}");
		assertThat(empty.statusCode()).isEqualTo(400);
		assertThat(empty.body()).contains("\"code\":\"VALIDATION_ERROR\"", "\"data\":null",
				"{\"field\":\"camera_name\",\"reason\":\"REQUIRED\"}", "{\"field\":\"rtsp_url\",\"reason\":\"REQUIRED\"}");

		String longName = "가".repeat(51);
		HttpResponse<String> invalid = post("/api/mobile/cameras",
				"{\"camera_name\":\"" + longName + "\",\"location\":\"  \",\"rtsp_url\":\"http://10.0.0.5/live\"}");
		assertThat(invalid.body()).contains("{\"field\":\"camera_name\",\"reason\":\"MAX_LENGTH\"}",
				"{\"field\":\"location\",\"reason\":\"REQUIRED\"}", "{\"field\":\"rtsp_url\",\"reason\":\"INVALID_FORMAT\"}");

		HttpResponse<String> wrongType = post("/api/mobile/cameras", "{\"camera_name\":3,\"location\":\"A\",\"rtsp_url\":\"rtsp://h/x\"}");
		assertThat(wrongType.body()).contains("{\"field\":\"camera_name\",\"reason\":\"INVALID_TYPE\"}");

		HttpResponse<String> broken = post("/api/mobile/cameras", "{not json");
		assertThat(broken.statusCode()).isEqualTo(400);
		assertThat(broken.body()).contains("\"code\":\"VALIDATION_ERROR\"");
	}

	@Test
	@Order(4)
	void registerAndDeleteCamera() throws Exception {
		HttpResponse<String> created = post("/api/mobile/cameras",
				"{\"camera_name\":\" 후문 \",\"location\":\"후문\",\"rtsp_url\":\"rtsps://10.0.0.9/stream\"}");
		assertThat(created.statusCode()).isEqualTo(201);
		assertThat(created.body()).contains("\"code\":\"CAMERA_CREATED\"", "\"message\":\"카메라를 등록했어요.\"");
		String cameraId = extract(created.body(), "camera_id");
		assertThat(get("/api/mobile/cameras").body()).contains("\"camera_id\":\"" + cameraId + "\",\"camera_name\":\"후문\"");

		HttpResponse<String> deleted = delete("/api/mobile/cameras/" + cameraId);
		assertThat(deleted.statusCode()).isEqualTo(204);
		assertThat(deleted.headers().firstValue("X-Result-Code")).hasValue("CAMERA_DELETED");
		assertThat(deleted.body()).isEmpty();

		HttpResponse<String> again = delete("/api/mobile/cameras/" + cameraId);
		assertThat(again.statusCode()).isEqualTo(404);
		assertThat(again.body()).contains("\"code\":\"CAMERA_NOT_FOUND\"");

		HttpResponse<String> demo = delete("/api/mobile/cameras/1001");
		assertThat(demo.statusCode()).isEqualTo(403);
		assertThat(demo.body()).contains("\"code\":\"DEMO_CAMERA_DELETE_FORBIDDEN\"");

		assertThat(delete("/api/mobile/cameras/abc").body()).contains("\"code\":\"CAMERA_NOT_FOUND\"");
	}

	// ------------------------------------------------------------ 관제 세션

	@Test
	@Order(5)
	void monitoringSessionLifecycle() throws Exception {
		HttpResponse<String> badRoi = post("/api/mobile/monitoring-sessions",
				"{\"camera_id\":\"1001\",\"settings\":{\"presence_seconds\":45,\"roi\":{\"left\":50,\"top\":0,\"right\":40,\"bottom\":100}}}");
		assertThat(badRoi.statusCode()).isEqualTo(400);
		assertThat(badRoi.body()).contains("\"code\":\"INVALID_ROI\"");

		HttpResponse<String> badSeconds = post("/api/mobile/monitoring-sessions",
				"{\"camera_id\":\"1001\",\"settings\":{\"presence_seconds\":45}}");
		assertThat(badSeconds.body()).contains("\"code\":\"VALIDATION_ERROR\"",
				"{\"field\":\"settings.presence_seconds\",\"reason\":\"INVALID_VALUE\"}");

		assertThat(post("/api/mobile/monitoring-sessions", "{\"camera_id\":\"9999\"}").body())
			.contains("\"code\":\"CAMERA_NOT_FOUND\"");

		HttpResponse<String> started = post("/api/mobile/monitoring-sessions",
				"{\"camera_id\":\"1001\",\"settings\":{\"detect_falls\":true,\"detect_presence\":true,\"presence_seconds\":30,"
						+ "\"roi\":{\"left\":10,\"top\":20,\"right\":90,\"bottom\":80}}}");
		assertThat(started.statusCode()).isEqualTo(201);
		assertThat(started.body()).contains("\"code\":\"SESSION_STARTED\"", "\"status\":\"PREPARING\"", "\"camera_id\":\"1001\"");
		String session = extract(started.body(), "session_id");

		HttpResponse<String> duplicate = post("/api/mobile/monitoring-sessions", "{\"camera_id\":\"1001\"}");
		assertThat(duplicate.statusCode()).isEqualTo(409);
		assertThat(duplicate.body()).contains("\"code\":\"SESSION_ALREADY_ACTIVE\"");

		assertThat(get("/api/mobile/state").body()).contains("\"status\":\"PREPARING\"", "\"session_id\":\"" + session + "\"",
				"\"people_in_zone\":null");
		HttpResponse<byte[]> pending = getBytes("/api/mobile/monitoring-sessions/" + session + "/frame");
		assertThat(pending.statusCode()).isEqualTo(204);
		assertThat(pending.headers().firstValue("X-Result-Code")).hasValue("FRAME_PENDING");

		fakeAi.deliverFrame();
		assertThat(get("/api/mobile/state").body()).contains("\"status\":\"RUNNING\"",
				"\"metrics\":{\"people_in_zone\":2,\"inference_ms\":62,\"session_detection_count\":0}",
				"\"frame_number\":5", "\"frame_captured_at\":\"2026-10-27T03:00:00+00:00\"");
		HttpResponse<byte[]> frame = getBytes("/api/mobile/monitoring-sessions/" + session + "/frame");
		assertThat(frame.statusCode()).isEqualTo(200);
		assertThat(frame.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("image/jpeg"));
		assertThat(frame.headers().firstValue("X-Result-Code")).hasValue("FRAME_FETCHED");
		assertThat(frame.headers().firstValue("X-Frame-Number")).hasValue("5");
		assertThat(frame.body()).isEqualTo(FakeAiService.JPEG);
		assertThat(get("/api/mobile/cameras").body()).contains("\"status\":\"RUNNING\",\"status_label\":\"분석 중\"",
				"\"current_session_id\":\"" + session + "\"");

		assertThat(patch(session, "RESUME").body()).contains("\"code\":\"INVALID_SESSION_STATE\"");
		assertThat(patch(session, "JUMP").body()).contains("{\"field\":\"command\",\"reason\":\"INVALID_VALUE\"}");
		HttpResponse<String> paused = patch(session, "PAUSE");
		assertThat(paused.statusCode()).isEqualTo(200);
		assertThat(paused.body()).contains("\"code\":\"SESSION_PAUSED\"", "\"status\":\"PAUSED\"", "\"people_in_zone\":null");
		assertThat(patch(session, "RESUME").body()).contains("\"code\":\"SESSION_RESUMED\"", "\"status\":\"RUNNING\"");

		HttpResponse<String> stopped = patch(session, "STOP");
		assertThat(stopped.body()).contains("\"code\":\"SESSION_STOPPED\"", "\"status\":\"STOPPED\"", "\"end_reason\":\"USER_STOP\"");
		assertThat(patch(session, "STOP").body()).contains("\"code\":\"SESSION_STOPPED\"");
		assertThat(patch(session, "PAUSE").body()).contains("\"code\":\"INVALID_SESSION_STATE\"");
		HttpResponse<byte[]> ended = getBytes("/api/mobile/monitoring-sessions/" + session + "/frame");
		assertThat(ended.statusCode()).isEqualTo(409);
		assertThat(new String(ended.body(), StandardCharsets.UTF_8)).contains("\"code\":\"SESSION_ENDED\"");
		assertThat(get("/api/mobile/state?session_id=" + session).body()).contains("\"status\":\"STOPPED\"");
		// 세션 ID 없이 조회해도 마지막 세션의 종료 상태를 보여 준다(실패·영상 끝 안내용).
		assertThat(get("/api/mobile/state").body()).contains("\"status\":\"STOPPED\"", "\"session_id\":\"" + session + "\"");

		assertThat(get("/api/mobile/state?session_id=999").statusCode()).isEqualTo(404);
		assertThat(patch("999", "STOP").body()).contains("\"code\":\"SESSION_NOT_FOUND\"");
	}

	@Test
	@Order(6)
	void connectionFailureIsReportedInStateAndFrame() throws Exception {
		String camera = extract(post("/api/mobile/cameras",
				"{\"camera_name\":\"창고\",\"location\":\"창고\",\"rtsp_url\":\"rtsp://10.0.0.7/live\"}").body(), "camera_id");
		String session = extract(post("/api/mobile/monitoring-sessions", "{\"camera_id\":\"" + camera + "\"}").body(),
				"session_id");

		HttpResponse<String> inUse = delete("/api/mobile/cameras/" + camera);
		assertThat(inUse.statusCode()).isEqualTo(409);
		assertThat(inUse.body()).contains("\"code\":\"CAMERA_IN_USE\"");

		fakeAi.failConnection();
		HttpResponse<String> state = get("/api/mobile/state");
		assertThat(state.statusCode()).isEqualTo(200);
		assertThat(state.body()).contains("\"status\":\"FAILED\"", "\"last_error_code\":\"CAMERA_CONNECTION_FAILED\"",
				"\"last_error_message\":\"영상을 연결할 수 없습니다. 카메라 주소와 네트워크를 확인해 주세요.\"");
		HttpResponse<byte[]> frame = getBytes("/api/mobile/monitoring-sessions/" + session + "/frame");
		assertThat(frame.statusCode()).isEqualTo(503);
		assertThat(new String(frame.body(), StandardCharsets.UTF_8)).contains("\"code\":\"CAMERA_CONNECTION_FAILED\"");
		assertThat(get("/api/mobile/cameras").body()).contains("\"status_label\":\"연결 확인 필요\"");
	}

	// ------------------------------------------------------------ 감지 기록

	@Test
	@Order(7)
	void detectionListSearchFilterAndPaging() throws Exception {
		HttpResponse<String> all = get("/api/mobile/detections");
		assertThat(all.statusCode()).isEqualTo(200);
		assertThat(all.body()).contains("\"code\":\"DETECTIONS_FETCHED\"", "\"total\":3",
				"\"counts\":{\"all\":3,\"unreviewed\":1,\"in_progress\":1,\"resolved\":1}", "\"next_cursor\":null");
		assertThat(all.body().indexOf("주차장 입구")).isLessThan(all.body().indexOf("1층 복도"));
		assertThat(all.body()).contains("\"type\":\"LONG_STAY\",\"type_label\":\"장기 체류 후보\"",
				"\"type\":\"FALL_SUSPECTED\",\"type_label\":\"낙상 의심 장면\"", "\"type\":\"SCENE_ANALYSIS\"",
				"\"action_status\":\"IN_PROGRESS\"");

		assertThat(get("/api/mobile/detections?status=UNREVIEWED").body()).contains("\"total\":1", "1층 복도");
		assertThat(get("/api/mobile/detections?query=" + enc("낙상")).body()).contains("\"total\":1", "1층 복도");
		assertThat(get("/api/mobile/detections?query=" + enc("점검")).body()).contains("\"total\":1", "생활실");
		HttpResponse<String> none = get("/api/mobile/detections?query=" + enc("복도") + "&status=RESOLVED");
		assertThat(none.body()).contains("\"items\":[]", "\"total\":0", "\"counts\":{\"all\":3,");

		HttpResponse<String> first = get("/api/mobile/detections?limit=2");
		String cursor = extract(first.body(), "next_cursor");
		assertThat(first.body()).contains("\"total\":3", "주차장 입구", "1층 복도").doesNotContain("생활실");
		HttpResponse<String> second = get("/api/mobile/detections?limit=2&cursor=" + cursor);
		assertThat(second.body()).contains("생활실", "\"next_cursor\":null").doesNotContain("주차장 입구");

		assertThat(get("/api/mobile/detections?limit=1&cursor=" + cursor).body()).contains("\"code\":\"INVALID_CURSOR\"");
		assertThat(get("/api/mobile/detections?cursor=bm9wZQ").body()).contains("\"code\":\"INVALID_CURSOR\"");
		assertThat(get("/api/mobile/detections?status=DONE").body()).contains("{\"field\":\"status\",\"reason\":\"INVALID_VALUE\"}");
		assertThat(get("/api/mobile/detections?limit=0").body()).contains("{\"field\":\"limit\",\"reason\":\"INVALID_VALUE\"}");
	}

	@Test
	@Order(8)
	void detectionDetailHasScenesAndAction() throws Exception {
		String fall = eventId("낙상");
		HttpResponse<String> detail = get("/api/mobile/detections/" + fall);
		assertThat(detail.statusCode()).isEqualTo(200);
		assertThat(detail.body()).contains("\"code\":\"DETECTION_FETCHED\"", "\"ai_description\":\"1층 복도에서 감지된 후보입니다.\"",
				"\"action\":{\"event_id\":\"" + fall + "\",\"exists\":false,\"status\":\"UNREVIEWED\"",
				"\"version\":null",
				"{\"scene_id\":\"1\",\"order\":1,\"relative_seconds\":-2.0,\"image_url\":\"/api/mobile/detections/" + fall
						+ "/scenes/1/image\"}",
				"\"relative_seconds\":-0.5", "\"relative_seconds\":0.0");

		String presence = eventId("주차장");
		assertThat(get("/api/mobile/detections/" + presence).body()).contains("\"exists\":true", "\"status\":\"IN_PROGRESS\"",
				"\"memo\":\"현장 확인 요청\"", "\"version\":0");

		HttpResponse<String> missing = get("/api/mobile/detections/99999");
		assertThat(missing.statusCode()).isEqualTo(404);
		assertThat(missing.body()).contains("\"code\":\"DETECTION_NOT_FOUND\"");
	}

	@Test
	@Order(9)
	void actionSaveUsesOptimisticVersion() throws Exception {
		String fall = eventId("낙상");
		String path = "/api/mobile/detections/" + fall + "/action";
		assertThat(put(path, "{\"status\":\"RESOLVED\",\"memo\":\"확인함\",\"expected_version\":0}").body())
			.contains("\"code\":\"ACTION_VERSION_CONFLICT\"");

		HttpResponse<String> first = put(path, "{\"status\":\"IN_PROGRESS\",\"memo\":\"현장 출동\",\"expected_version\":null}");
		assertThat(first.statusCode()).isEqualTo(200);
		assertThat(first.body()).contains("\"code\":\"ACTION_SAVED\"", "\"exists\":true", "\"status\":\"IN_PROGRESS\"",
				"\"memo\":\"현장 출동\"", "\"version\":0");
		assertThat(get("/api/mobile/state").body()).contains("\"counts\":{\"unreviewed\":0,\"in_progress\":2");

		HttpResponse<String> race = put(path, "{\"status\":\"RESOLVED\",\"memo\":\"\",\"expected_version\":null}");
		assertThat(race.statusCode()).isEqualTo(409);
		HttpResponse<String> second = put(path, "{\"status\":\"RESOLVED\",\"memo\":\"처리 끝\",\"expected_version\":0}");
		assertThat(second.body()).contains("\"status\":\"RESOLVED\"", "\"version\":1");
		assertThat(get("/api/mobile/detections/" + fall).body()).contains("\"memo\":\"처리 끝\"", "\"version\":1");

		assertThat(put(path, "{\"status\":\"RESOLVED\",\"memo\":\"" + "가".repeat(2001) + "\",\"expected_version\":1}").body())
			.contains("{\"field\":\"memo\",\"reason\":\"MAX_LENGTH\"}");
		assertThat(put(path, "{\"status\":\"DONE\",\"expected_version\":1}").body())
			.contains("{\"field\":\"status\",\"reason\":\"INVALID_VALUE\"}");
		assertThat(put(path, "{\"status\":\"RESOLVED\"}").body())
			.contains("{\"field\":\"expected_version\",\"reason\":\"REQUIRED\"}");
		assertThat(put(path, "{\"status\":\"RESOLVED\",\"expected_version\":\"1\"}").body())
			.contains("{\"field\":\"expected_version\",\"reason\":\"INVALID_TYPE\"}");
	}

	@Test
	@Order(10)
	void sceneImages() throws Exception {
		String fall = eventId("낙상");
		HttpResponse<byte[]> image = getBytes("/api/mobile/detections/" + fall + "/scenes/1/image");
		assertThat(image.statusCode()).isEqualTo(200);
		assertThat(image.headers().firstValue("X-Result-Code")).hasValue("SCENE_IMAGE_FETCHED");
		assertThat(image.body()).isEqualTo(FakeAiService.JPEG);

		assertThat(text(getBytes("/api/mobile/detections/" + fall + "/scenes/3/image"))).contains("\"code\":\"IMAGE_NOT_FOUND\"");
		HttpResponse<byte[]> noScene = getBytes("/api/mobile/detections/" + fall + "/scenes/9/image");
		assertThat(noScene.statusCode()).isEqualTo(404);
		assertThat(text(noScene)).contains("\"code\":\"SCENE_NOT_FOUND\"");
		assertThat(text(getBytes("/api/mobile/detections/" + fall + "/scenes/x/image"))).contains("\"code\":\"SCENE_NOT_FOUND\"");
	}

	// ------------------------------------------------------------ 도우미·음성

	@Test
	@Order(11)
	void assistantConversationKeepsTurnsIdempotent() throws Exception {
		String fall = eventId("낙상");
		HttpResponse<String> conversation = post("/api/mobile/assistant/conversations", "");
		assertThat(conversation.statusCode()).isEqualTo(201);
		assertThat(conversation.body()).contains("\"code\":\"CONVERSATION_CREATED\"");
		String turns = "/api/mobile/assistant/conversations/" + extract(conversation.body(), "conversation_id") + "/turns";

		String question = "{\"turn_id\":\"q-1\",\"question\":\"오늘 낙상 후보 보여줘\",\"selected_event_id\":\"" + fall + "\"}";
		HttpResponse<String> created = post(turns, question);
		assertThat(created.statusCode()).isEqualTo(201);
		assertThat(created.body()).contains("\"code\":\"ASSISTANT_TURN_CREATED\"", "\"response_status\":\"SUCCEEDED\"",
				"\"answer\":\"오늘 낙상 후보는 1건입니다.\"",
				"\"related_detections\":[{\"event_id\":\"" + fall + "\",\"type\":\"FALL_SUSPECTED\"",
				"\"actions\":[{\"type\":\"OPEN_DETECTION\",\"event_id\":\"" + fall + "\"}]");
		assertThat(fakeAi.lastAssistantQuery).contains("\"selected_id\":\"" + FakeAiService.FALL_ID + "\"");

		HttpResponse<String> repeated = post(turns, question);
		assertThat(repeated.statusCode()).isEqualTo(200);
		assertThat(repeated.body()).contains("\"code\":\"ASSISTANT_TURN_FETCHED\"", "\"turn_id\":\"q-1\"");
		HttpResponse<String> conflict = post(turns, "{\"turn_id\":\"q-1\",\"question\":\"다른 질문\"}");
		assertThat(conflict.statusCode()).isEqualTo(409);
		assertThat(conflict.body()).contains("\"code\":\"TURN_ID_CONFLICT\"");
		assertThat(get(turns + "/q-1").body()).contains("\"code\":\"ASSISTANT_TURN_FETCHED\"", "\"response_status\":\"SUCCEEDED\"");
		assertThat(get(turns + "/nope").body()).contains("\"code\":\"TURN_NOT_FOUND\"");

		assertThat(post(turns, "{\"question\":\"" + "가".repeat(501) + "\"}").body())
			.contains("{\"field\":\"question\",\"reason\":\"MAX_LENGTH\"}");
		assertThat(post("/api/mobile/assistant/conversations/999/turns", question).body())
			.contains("\"code\":\"CONVERSATION_NOT_FOUND\"");

		HttpResponse<String> slow = post(turns, "{\"turn_id\":\"q-2\",\"question\":\"느린 질문\"}");
		assertThat(slow.statusCode()).isEqualTo(201);
		assertThat(slow.body()).contains("\"response_status\":\"PROCESSING\"", "\"answer\":null");
		assertThat(post(turns, "{\"turn_id\":\"q-3\",\"question\":\"또 질문\"}").body()).contains("\"code\":\"CONVERSATION_BUSY\"");
		String result = "";
		for (int i = 0; i < 80 && !result.contains("SUCCEEDED"); i++) {
			Thread.sleep(100);
			result = get(turns + "/q-2").body();
		}
		assertThat(result).contains("\"response_status\":\"SUCCEEDED\"");
	}

	@Test
	@Order(12)
	void speechTranscriptionChecksAudioFormat() throws Exception {
		assertThat(upload(null).body()).contains("\"code\":\"EMPTY_AUDIO\"");
		assertThat(upload(new byte[0]).body()).contains("\"code\":\"EMPTY_AUDIO\"");
		HttpResponse<String> notWav = upload("hello".getBytes(StandardCharsets.UTF_8));
		assertThat(notWav.statusCode()).isEqualTo(415);
		assertThat(notWav.body()).contains("\"code\":\"UNSUPPORTED_AUDIO\"");
		assertThat(upload(wav(8000, 1.0)).body()).contains("\"code\":\"UNSUPPORTED_AUDIO\"");
		HttpResponse<String> tooLong = upload(wav(16000, 21.0));
		assertThat(tooLong.statusCode()).isEqualTo(400);
		assertThat(tooLong.body()).contains("\"code\":\"AUDIO_DURATION_EXCEEDED\"");
		HttpResponse<String> tooLarge = upload(new byte[1024 * 1024 + 1]);
		assertThat(tooLarge.statusCode()).isEqualTo(413);
		assertThat(tooLarge.body()).contains("\"code\":\"AUDIO_TOO_LARGE\"");

		HttpResponse<String> ok = upload(wav(16000, 1.0));
		assertThat(ok.statusCode()).isEqualTo(200);
		assertThat(ok.body()).contains("\"code\":\"SPEECH_TRANSCRIBED\"", "\"text\":\"오늘 낙상 후보 보여줘\"", "\"audio_seconds\":1.0");

		fakeAi.speechStatus = 422;
		assertThat(upload(wav(16000, 1.0)).body()).contains("\"code\":\"SPEECH_NOT_RECOGNIZED\"");
		fakeAi.speechStatus = 503;
		assertThat(upload(wav(16000, 1.0)).body()).contains("\"code\":\"STT_UNAVAILABLE\"");
		fakeAi.speechStatus = 200;
	}

	@Test
	@Order(13)
	void legacyPathsAreStillForwardedToAi() throws Exception {
		HttpResponse<String> analyses = get("/api/analyses");
		assertThat(analyses.statusCode()).isEqualTo(200);
		assertThat(analyses.body()).startsWith("{\"items\":[");
		assertThat(get("/api/mobile/frame.jpg").body()).contains("새 장면을 기다리고 있습니다.");
	}

	@Test
	@Order(14)
	void idMappingIsPersisted() throws Exception {
		assertThat(Files.readString(dataDir.resolve("mobile-api.properties"))).contains("id.camera\\:demo-fall=1001",
				"id.event\\:" + FakeAiService.FALL_ID + "=", "action." + FakeAiService.FALL_ID + "=1");
	}

	// ------------------------------------------------------------ helpers

	private String eventId(String query) throws Exception {
		return extract(get("/api/mobile/detections?query=" + enc(query)).body(), "event_id");
	}

	private static String extract(String json, String field) {
		Matcher m = Pattern.compile("\"" + field + "\":\"([^\"]+)\"").matcher(json);
		assertThat(m.find()).as("%s in %s", field, json).isTrue();
		return m.group(1);
	}

	private static String enc(String text) {
		return java.net.URLEncoder.encode(text, StandardCharsets.UTF_8);
	}

	private static String text(HttpResponse<byte[]> res) {
		return new String(res.body(), StandardCharsets.UTF_8);
	}

	private HttpResponse<String> get(String path) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(url(path)).GET());
	}

	private HttpResponse<byte[]> getBytes(String path) throws IOException, InterruptedException {
		return http.send(HttpRequest.newBuilder(url(path)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
	}

	private HttpResponse<String> post(String path, String json) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(url(path)).header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(json)));
	}

	private HttpResponse<String> put(String path, String json) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(url(path)).header("Content-Type", "application/json")
			.PUT(HttpRequest.BodyPublishers.ofString(json)));
	}

	private HttpResponse<String> patch(String session, String command) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(url("/api/mobile/monitoring-sessions/" + session))
			.header("Content-Type", "application/json")
			.method("PATCH", HttpRequest.BodyPublishers.ofString("{\"command\":\"" + command + "\"}")));
	}

	private HttpResponse<String> delete(String path) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(url(path)).DELETE());
	}

	private HttpResponse<String> upload(byte[] audio) throws IOException, InterruptedException {
		String boundary = "sightline-test-boundary";
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		if (audio != null) {
			body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\n"
					+ "Content-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			body.write(audio);
			body.write("\r\n".getBytes(StandardCharsets.UTF_8));
		}
		else {
			body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"other\"\r\n\r\nx\r\n")
				.getBytes(StandardCharsets.UTF_8));
		}
		body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
		return send(HttpRequest.newBuilder(url("/api/mobile/speech/transcriptions"))
			.header("Content-Type", "multipart/form-data; boundary=" + boundary)
			.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())));
	}

	/** PCM 16bit mono WAV. */
	static byte[] wav(int sampleRate, double seconds) {
		int dataBytes = (int) (sampleRate * seconds) * 2;
		ByteBuffer buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
		buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataBytes).put("WAVE".getBytes(StandardCharsets.US_ASCII));
		buffer.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
			.putInt(sampleRate).putInt(sampleRate * 2).putShort((short) 2).putShort((short) 16);
		buffer.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);
		return buffer.array();
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	private URI url(String path) {
		return URI.create("http://127.0.0.1:" + port + path);
	}

	private static FakeAiService start() {
		try {
			return new FakeAiService();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static Path tempDir() {
		try {
			return Files.createTempDirectory("sightline-api-test");
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}

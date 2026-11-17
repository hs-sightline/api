package com.hssightline.api.docs;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** AI 서비스 없이 실제 HTTP로 문서·Swagger 리소스와 생성된 계약을 검증한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiTests {
	@TempDir
	static Path dataDir;

	@LocalServerPort
	int port;

	private final HttpClient http = HttpClient.newHttpClient();
	private final JsonMapper json = JsonMapper.builder().build();

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("sightline.ai.url", () -> "http://127.0.0.1:1");
		registry.add("sightline.mobile.data-dir", () -> dataDir.toString());
	}

	@Test
	void uiAndAssetsAreServedWithDefaultStaticMappingsDisabled() throws Exception {
		HttpResponse<String> redirect = get("/swagger-ui.html");
		assertThat(redirect.statusCode()).isBetween(300, 399);
		assertThat(redirect.headers().firstValue("location")).hasValueSatisfying(value -> assertThat(value).contains("/swagger-ui/index.html"));
		assertThat(get("/swagger-ui/index.html").body()).contains("swagger-ui");
		assertThat(get("/swagger-ui/swagger-ui-bundle.js").statusCode()).isEqualTo(200);
		assertThat(get("/v3/api-docs/swagger-config").body()).contains("/v3/api-docs");
	}

	@Test
	void documentationIncludesAllMobileOperationsAndExcludesProxyAndWeb() throws Exception {
		HttpResponse<String> response = get("/v3/api-docs");
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode doc = json.readTree(response.body());
		JsonNode paths = doc.path("paths");
		assertThat(paths.size()).isEqualTo(15);
		assertThat(paths.has("/health")).isTrue();
		for (String path : List.of("/api/mobile/state", "/api/mobile/cameras", "/api/mobile/cameras/{cameraId}",
			"/api/mobile/monitoring-sessions", "/api/mobile/monitoring-sessions/{sessionId}",
			"/api/mobile/monitoring-sessions/{sessionId}/frame", "/api/mobile/detections",
			"/api/mobile/detections/{eventId}", "/api/mobile/detections/{eventId}/action",
			"/api/mobile/detections/{eventId}/scenes/{sceneId}/image", "/api/mobile/assistant/conversations",
			"/api/mobile/assistant/conversations/{conversationId}/turns",
			"/api/mobile/assistant/conversations/{conversationId}/turns/{turnId}")) {
			assertThat(paths.has(path)).as(path).isTrue();
		}
		assertThat(paths.has("/api/mobile/speech/transcriptions")).isTrue();
		assertThat(paths.has("/api/**")).isFalse();
		assertThat(paths.has("/")).isFalse();
		assertThat(doc.path("info").path("description").asText()).contains("M4A", "docs/result-codes.md")
			.doesNotContain("### 결과 코드", "| code | HTTP | message |", "ACTION_VERSION_CONFLICT");
	}

	@Test
	void mapsHaveTypedSchemasAndBinaryResponsesDoNotBecomeJson() throws Exception {
		JsonNode doc = json.readTree(get("/v3/api-docs").body());
		JsonNode paths = doc.path("paths");
		JsonNode schemas = doc.path("components").path("schemas");
		assertThat(schemas.path("StateResponse").path("properties").path("data").path("$ref").asText()).endsWith("/State");
		assertThat(schemas.path("ActionRequest").path("required").toString()).contains("expected_version", "status");
		assertThat(paths.path("/api/mobile/cameras").path("post").path("requestBody").path("content")
			.path("application/json").path("schema").path("$ref").asText()).endsWith("/CameraRequest");
		assertThat(paths.path("/api/mobile/speech/transcriptions").path("post").path("requestBody")
			.path("content").has("multipart/form-data")).isTrue();
		assertThat(schemas.path("AudioUpload").path("properties").path("file").path("format").asText()).isEqualTo("binary");
		JsonNode frame = paths.path("/api/mobile/monitoring-sessions/{sessionId}/frame").path("get").path("responses");
		assertThat(frame.path("200").path("content").has("image/jpeg")).isTrue();
		assertThat(frame.path("200").path("headers").has("X-Frame-Number")).isTrue();
		assertThat(frame.path("204").has("content")).isFalse();
		assertThat(paths.path("/api/mobile/cameras/{cameraId}").path("delete").path("responses").path("204").has("content")).isFalse();
		assertThat(paths.path("/api/mobile/assistant/conversations/{conversationId}/turns").path("post")
			.path("responses").has("200")).isTrue();
	}

	private HttpResponse<String> get(String path) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
	}
}

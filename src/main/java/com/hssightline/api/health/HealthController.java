package com.hssightline.api.health;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;

import com.hssightline.api.docs.MobileApiSchemas;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.hssightline.api.ai.AiServiceProperties;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** API 서비스 자체 상태와 AI 서비스 연결 여부. 앱의 /api/health는 AI 서비스로 전달된다. */
@Tag(name = "00 서비스 상태")
@RestController
public class HealthController {

	private final HttpClient client;

	private final AiServiceProperties properties;

	public HealthController(HttpClient aiHttpClient, AiServiceProperties properties) {
		this.client = aiHttpClient;
		this.properties = properties;
	}

	@GetMapping("/health")
	@Operation(summary = "Spring 및 AI 연결 상태", description = "AI 연결 실패여도 HTTP 200이며 ok·ai_reachable이 false입니다. 앱이 사용하는 /api/health와 다른 Spring 자체 경로입니다.")
	@ApiResponse(responseCode = "200", description = "서비스 연결 상태", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.Health.class)))
	public Map<String, Object> health() {
		boolean aiReachable = aiReachable();
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("ok", aiReachable);
		body.put("service", "api");
		body.put("ai_service", properties.url().toString());
		body.put("ai_reachable", aiReachable);
		return body;
	}

	private boolean aiReachable() {
		HttpRequest request = HttpRequest.newBuilder(properties.resolve("/api/health"))
			.timeout(properties.connectTimeout())
			.GET()
			.build();
		try {
			return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return false;
		}
		catch (Exception ex) {
			return false;
		}
	}

}

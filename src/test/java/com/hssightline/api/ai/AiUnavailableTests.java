package com.hssightline.api.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/** AI 서비스가 꺼져 있으면 앱이 읽는 {"detail": ...} 형식의 503을 돌려준다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "sightline.ai.url=http://127.0.0.1:1", "sightline.ai.connect-timeout=1s" })
class AiUnavailableTests {

	@LocalServerPort
	private int port;

	@Test
	void returnsServiceUnavailableWithDetail() throws Exception {
		HttpClient http = HttpClient.newHttpClient();
		HttpResponse<String> res = http.send(
				HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/health")).GET().build(),
				HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		assertThat(res.statusCode()).isEqualTo(503);
		assertThat(res.body()).contains(AiProxyController.UNAVAILABLE_DETAIL);
	}

	@Test
	void mobileApiReturnsServerUnavailableCode() throws Exception {
		HttpClient http = HttpClient.newHttpClient();
		HttpResponse<String> res = http.send(
				HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/mobile/state")).GET().build(),
				HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		assertThat(res.statusCode()).isEqualTo(503);
		assertThat(res.body()).contains("\"code\":\"SERVER_UNAVAILABLE\"", "\"data\":null");
	}

}

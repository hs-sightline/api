package com.hssightline.api;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 서버를 띄우고, 가짜 AI 서비스를 상대로 전달·상태·웹 화면을 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SightlineApiApplicationTests {

	private static final HttpServer fakeAi = startFakeAi();

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	@LocalServerPort
	private int port;

	@DynamicPropertySource
	static void aiUrl(DynamicPropertyRegistry registry) {
		registry.add("sightline.ai.url", () -> "http://127.0.0.1:" + fakeAi.getAddress().getPort());
	}

	@AfterAll
	static void stopFakeAi() {
		fakeAi.stop(0);
	}

	@Test
	void healthReportsAiConnection() throws Exception {
		HttpResponse<String> res = get("/health");
		assertThat(res.statusCode()).isEqualTo(200);
		assertThat(res.body()).contains("\"ai_reachable\":true");
		assertThat(res.headers().firstValue("X-Sightline-Service")).hasValue("api");
	}

	@Test
	void apiRequestIsForwardedWithStatusBodyAndQuery() throws Exception {
		HttpRequest req = HttpRequest.newBuilder(url("/api/echo?x=1"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"hello\"}"))
			.build();
		HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
		assertThat(res.statusCode()).isEqualTo(201);
		assertThat(res.body()).isEqualTo("{\"message\":\"hello\"}");
		assertThat(res.headers().firstValue("X-Query")).hasValue("x=1");
	}

	@Test
	void upstreamErrorStatusIsPassedThrough() throws Exception {
		HttpResponse<String> res = get("/api/missing");
		assertThat(res.statusCode()).isEqualTo(404);
		assertThat(res.body()).contains("not found");
	}

	@Test
	void webPrototypeIsServed() throws Exception {
		assertThat(get("/").body()).contains("Sightline");
		assertThat(get("/static/app.js").statusCode()).isEqualTo(200);
	}

	private HttpResponse<String> get(String path) throws IOException, InterruptedException {
		return http.send(HttpRequest.newBuilder(url(path)).GET().build(),
				HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	private URI url(String path) {
		return URI.create("http://127.0.0.1:" + port + path);
	}

	private static HttpServer startFakeAi() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", SightlineApiApplicationTests::handleAi);
			server.start();
			return server;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static void handleAi(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		byte[] body;
		int status;
		if (path.equals("/api/health")) {
			status = 200;
			body = "{\"ok\":true,\"service\":\"ai\"}".getBytes(StandardCharsets.UTF_8);
		}
		else if (path.equals("/api/echo")) {
			status = 201;
			body = exchange.getRequestBody().readAllBytes();
			exchange.getResponseHeaders().add("X-Query", String.valueOf(exchange.getRequestURI().getQuery()));
		}
		else {
			status = 404;
			body = "{\"detail\":\"not found\"}".getBytes(StandardCharsets.UTF_8);
		}
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

}

package com.hssightline.api.ai;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 아직 이 서비스로 옮기지 않은 /api/** 요청을 AI 서비스로 그대로 전달한다.
 * 모바일 앱과 웹 화면이 기존 주소를 그대로 쓸 수 있게 하는 호환 계층이다.
 * 이 서비스가 직접 처리하는 API를 만들면 더 구체적인 경로의 컨트롤러가 먼저 선택된다.
 */
@RestController
public class AiProxyController {

	// JDK HttpClient가 직접 정하는 헤더와 hop-by-hop 헤더는 넘기지 않는다.
	// accept-encoding을 빼서 AI 서비스가 압축하지 않은 본문을 돌려주게 한다.
	private static final Set<String> REQUEST_HEADERS_TO_DROP = Set.of(
			"connection", "content-length", "host", "origin", "transfer-encoding", "expect",
			"upgrade", "keep-alive", "te", "trailer", "http2-settings", "proxy-connection",
			"accept-encoding");

	private static final Set<String> RESPONSE_HEADERS_TO_DROP = Set.of(
			"connection", "content-length", "keep-alive", "proxy-authenticate",
			"proxy-authorization", "te", "trailer", "transfer-encoding", "upgrade");

	static final String UNAVAILABLE_DETAIL = "AI 분석 서버에 연결할 수 없습니다.";

	private final HttpClient client;

	private final AiServiceProperties properties;

	public AiProxyController(HttpClient aiHttpClient, AiServiceProperties properties) {
		this.client = aiHttpClient;
		this.properties = properties;
	}

	@RequestMapping("/api/**")
	public ResponseEntity<StreamingResponseBody> forward(HttpServletRequest request) throws IOException {
		String query = request.getQueryString();
		String target = request.getRequestURI() + (query == null ? "" : "?" + query);

		HttpRequest.Builder upstream = HttpRequest.newBuilder(properties.resolve(target))
			.timeout(properties.readTimeout());
		for (String name : Collections.list(request.getHeaderNames())) {
			if (REQUEST_HEADERS_TO_DROP.contains(name.toLowerCase(Locale.ROOT))) {
				continue;
			}
			for (String value : Collections.list(request.getHeaders(name))) {
				upstream.header(name, value);
			}
		}
		byte[] body = request.getInputStream().readAllBytes();
		upstream.method(request.getMethod(), body.length == 0
				? HttpRequest.BodyPublishers.noBody()
				: HttpRequest.BodyPublishers.ofByteArray(body));

		HttpResponse<InputStream> response;
		try {
			response = client.send(upstream.build(), HttpResponse.BodyHandlers.ofInputStream());
		}
		catch (IOException ex) {
			return unavailable();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return unavailable();
		}

		HttpHeaders headers = new HttpHeaders();
		response.headers().map().forEach((name, values) -> {
			if (!name.startsWith(":") && !RESPONSE_HEADERS_TO_DROP.contains(name.toLowerCase(Locale.ROOT))) {
				headers.addAll(name, values);
			}
		});
		StreamingResponseBody stream = out -> {
			try (InputStream in = response.body()) {
				in.transferTo(out);
			}
		};
		return ResponseEntity.status(response.statusCode()).headers(headers).body(stream);
	}

	private static ResponseEntity<StreamingResponseBody> unavailable() {
		// 모바일 앱은 FastAPI와 같은 {"detail": "..."} 형식에서 오류 문구를 읽는다.
		byte[] json = ("{\"detail\":\"" + UNAVAILABLE_DETAIL + "\"}").getBytes(StandardCharsets.UTF_8);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
			.contentType(MediaType.APPLICATION_JSON)
			.body(out -> out.write(json));
	}

}

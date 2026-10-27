package com.hssightline.api.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * FastAPI AI 서비스의 기존 API를 호출한다. 상태 코드를 예외로 바꾸지 않고 그대로 돌려줘
 * 호출한 쪽이 명세서의 오류 코드로 옮긴다. 연결 실패만 {@link AiUnavailableException}으로 던진다.
 */
@Component
public class AiClient {

	private static final ParameterizedTypeReference<Map<String, Object>> JSON_MAP = new ParameterizedTypeReference<>() {
	};

	private final RestClient rest;

	public AiClient(HttpClient aiHttpClient, AiServiceProperties properties) {
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(aiHttpClient);
		factory.setReadTimeout(properties.readTimeout());
		this.rest = RestClient.builder()
			.baseUrl(properties.url().toString().replaceAll("/+$", ""))
			.requestFactory(factory)
			.build();
	}

	/** AI 서비스 JSON 응답. 본문이 JSON이 아니면 빈 맵이다. */
	public record Reply(int status, Map<String, Object> body) {

		public boolean ok() {
			return status >= 200 && status < 300;
		}

		/** FastAPI의 {"detail": "..."} 오류 문구. 로그·분기용이며 사용자에게 그대로 보여 주지 않는다. */
		public String detail() {
			Object detail = body.get("detail");
			return detail instanceof String text ? text : "";
		}

	}

	public record Binary(int status, byte[] body, String contentType) {

		public boolean ok() {
			return status >= 200 && status < 300;
		}

	}

	public Reply get(String uri, Object... vars) {
		return call(() -> rest.get()
			.uri(uri, vars)
			.accept(MediaType.APPLICATION_JSON)
			.exchange((request, response) -> new Reply(response.getStatusCode().value(), readJson(response))));
	}

	public Reply send(HttpMethod method, String uri, Object json, Object... vars) {
		return call(() -> {
			RestClient.RequestBodySpec spec = rest.method(method).uri(uri, vars).accept(MediaType.APPLICATION_JSON);
			if (json != null) {
				spec.contentType(MediaType.APPLICATION_JSON).body(json);
			}
			return spec.exchange((request, response) -> new Reply(response.getStatusCode().value(), readJson(response)));
		});
	}

	public Binary getBinary(String uri, Object... vars) {
		return call(() -> rest.get().uri(uri, vars).exchange((request, response) -> {
			byte[] bytes = response.getBody().readAllBytes();
			MediaType type = response.getHeaders().getContentType();
			return new Binary(response.getStatusCode().value(), bytes, type == null ? "" : type.toString());
		}));
	}

	/** multipart/form-data의 file 파트 하나로 업로드한다. */
	public Reply postFile(String uri, String filename, byte[] bytes, MediaType partType) {
		ByteArrayResource resource = new ByteArrayResource(bytes) {
			@Override
			public String getFilename() {
				return filename;
			}
		};
		HttpHeaders partHeaders = new HttpHeaders();
		partHeaders.setContentType(partType);
		MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
		parts.add("file", new HttpEntity<>(resource, partHeaders));
		return call(() -> rest.post()
			.uri(uri)
			.contentType(MediaType.MULTIPART_FORM_DATA)
			.accept(MediaType.APPLICATION_JSON)
			.body(parts)
			.exchange((request, response) -> new Reply(response.getStatusCode().value(), readJson(response))));
	}

	private static Map<String, Object> readJson(RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse response) {
		try {
			Map<String, Object> body = response.bodyTo(JSON_MAP);
			return body == null ? Map.of() : body;
		}
		catch (RestClientException | UncheckedIOException ex) {
			// HTML 오류 페이지처럼 JSON이 아닌 본문은 상태 코드만 쓴다.
			return Map.of();
		}
	}

	private static <T> T call(Call<T> call) {
		try {
			return call.run();
		}
		catch (ResourceAccessException ex) {
			throw new AiUnavailableException(ex);
		}
		catch (IOException ex) {
			throw new AiUnavailableException(ex);
		}
	}

	@FunctionalInterface
	private interface Call<T> {

		T run() throws IOException;

	}

	/** JSON 맵을 순서를 지키며 만든다. */
	public static Map<String, Object> json(Object... keyValues) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			map.put((String) keyValues[i], keyValues[i + 1]);
		}
		return map;
	}

}

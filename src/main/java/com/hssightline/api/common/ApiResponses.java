package com.hssightline.api.common;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * 공통 응답 형식 {"code","message","data","details"}.
 * JPEG 성공 응답과 본문 없는 204는 JSON으로 감싸지 않고 X-Result-Code 헤더에 코드를 넣는다.
 */
public final class ApiResponses {

	public static final String RESULT_HEADER = "X-Result-Code";

	private ApiResponses() {
	}

	public static ResponseEntity<Map<String, Object>> of(ResultCode code, Object data) {
		return ResponseEntity.status(code.status()).contentType(MediaType.APPLICATION_JSON).body(body(code, data, null));
	}

	public static ResponseEntity<Map<String, Object>> error(ResultCode code, List<Map<String, String>> details) {
		return ResponseEntity.status(code.status())
			.contentType(MediaType.APPLICATION_JSON)
			.body(body(code, null, details == null || details.isEmpty() ? null : details));
	}

	public static ResponseEntity<Void> noContent(ResultCode code) {
		return ResponseEntity.status(code.status()).header(RESULT_HEADER, code.name()).build();
	}

	public static ResponseEntity<byte[]> jpeg(ResultCode code, byte[] image, HttpHeaders extra) {
		HttpHeaders headers = new HttpHeaders();
		if (extra != null) {
			headers.putAll(extra);
		}
		headers.set(RESULT_HEADER, code.name());
		headers.setCacheControl("no-store");
		headers.setContentType(MediaType.IMAGE_JPEG);
		return ResponseEntity.status(code.status()).headers(headers).body(image);
	}

	private static Map<String, Object> body(ResultCode code, Object data, List<Map<String, String>> details) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("code", code.name());
		body.put("message", code.message());
		body.put("data", data);
		if (details != null) {
			body.put("details", details);
		}
		return body;
	}

}

package com.hssightline.api.common;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 요청 본문 검사. 명세서의 reason(REQUIRED·INVALID_TYPE·INVALID_FORMAT·INVALID_VALUE·MAX_LENGTH)으로
 * 필드별 오류를 모은 뒤 한 번에 VALIDATION_ERROR로 던진다.
 */
public final class FieldErrors {

	public static final String REQUIRED = "REQUIRED";

	public static final String INVALID_TYPE = "INVALID_TYPE";

	public static final String INVALID_FORMAT = "INVALID_FORMAT";

	public static final String INVALID_VALUE = "INVALID_VALUE";

	public static final String MAX_LENGTH = "MAX_LENGTH";

	private final List<Map<String, String>> errors = new ArrayList<>();

	private final Map<String, Object> body;

	public FieldErrors(Map<String, Object> body) {
		this.body = body == null ? Map.of() : body;
	}

	public void add(String field, String reason) {
		errors.add(detail(field, reason));
	}

	/** 명세서 예시와 같은 순서({"field", "reason"})로 직렬화되도록 순서 있는 맵을 쓴다. */
	public static Map<String, String> detail(String field, String reason) {
		Map<String, String> detail = new LinkedHashMap<>();
		detail.put("field", field);
		detail.put("reason", reason);
		return detail;
	}

	public boolean has(String field) {
		return errors.stream().anyMatch(e -> e.get("field").equals(field));
	}

	/** 앞뒤 공백을 지운 필수 문자열. 없거나 잘못되면 null을 돌려주고 오류를 기록한다. */
	public String requiredText(String field, int maxLength) {
		Object value = body.get(field);
		if (value == null) {
			add(field, REQUIRED);
			return null;
		}
		if (!(value instanceof String text)) {
			add(field, INVALID_TYPE);
			return null;
		}
		String trimmed = text.strip();
		if (trimmed.isEmpty()) {
			add(field, REQUIRED);
			return null;
		}
		if (trimmed.length() > maxLength) {
			add(field, MAX_LENGTH);
			return null;
		}
		return trimmed;
	}

	/** 선택 문자열. 없으면 fallback. */
	public String optionalText(String field, int maxLength, String fallback) {
		Object value = body.get(field);
		if (value == null) {
			return fallback;
		}
		if (!(value instanceof String text)) {
			add(field, INVALID_TYPE);
			return fallback;
		}
		if (text.length() > maxLength) {
			add(field, MAX_LENGTH);
			return fallback;
		}
		return text;
	}

	public Boolean optionalBoolean(Map<String, Object> source, String field, String path, boolean fallback) {
		Object value = source.get(field);
		if (value == null) {
			return fallback;
		}
		if (value instanceof Boolean flag) {
			return flag;
		}
		add(path, INVALID_TYPE);
		return fallback;
	}

	/** 정수 값(JSON 숫자). 소수·문자열이면 INVALID_TYPE. */
	public static Integer integer(Object value) {
		if (value instanceof Integer i) {
			return i;
		}
		if (value instanceof Long l && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
			return l.intValue();
		}
		if (value instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())
				&& Math.abs(n.doubleValue()) <= Integer.MAX_VALUE) {
			return (int) n.doubleValue();
		}
		return null;
	}

	public Map<String, Object> body() {
		return body;
	}

	public void throwIfAny() {
		if (!errors.isEmpty()) {
			throw new ApiException(ResultCode.VALIDATION_ERROR, errors);
		}
	}

}

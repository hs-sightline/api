package com.hssightline.api.mobile;

import java.util.List;
import java.util.Map;

/** AI 서비스가 돌려준 JSON 맵에서 값을 안전하게 꺼낸다. */
final class Json {

	private Json() {
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> map(Object value) {
		return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
	}

	static Map<String, Object> map(Map<String, Object> source, String key) {
		return map(source.get(key));
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> list(Map<String, Object> source, String key) {
		Object value = source.get(key);
		if (!(value instanceof List<?> items)) {
			return List.of();
		}
		return items.stream().filter(Map.class::isInstance).map(item -> (Map<String, Object>) item).toList();
	}

	static String str(Map<String, Object> source, String key) {
		Object value = source.get(key);
		return value == null ? null : value.toString();
	}

	static boolean bool(Map<String, Object> source, String key) {
		return Boolean.TRUE.equals(source.get(key));
	}

	static Double num(Map<String, Object> source, String key) {
		return source.get(key) instanceof Number n ? n.doubleValue() : null;
	}

	static long longValue(Map<String, Object> source, String key) {
		return source.get(key) instanceof Number n ? n.longValue() : 0;
	}

}

package com.hssightline.api.common;

import java.util.List;
import java.util.Map;

/** 명세서의 오류 코드로 응답할 업무 오류. details는 입력 오류의 field·reason 목록이다. */
public class ApiException extends RuntimeException {

	private final ResultCode code;

	private final List<Map<String, String>> details;

	public ApiException(ResultCode code) {
		this(code, List.of());
	}

	public ApiException(ResultCode code, List<Map<String, String>> details) {
		super(code.name());
		this.code = code;
		this.details = List.copyOf(details);
	}

	public ResultCode code() {
		return code;
	}

	public List<Map<String, String>> details() {
		return details;
	}

}

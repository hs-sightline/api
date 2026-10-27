package com.hssightline.api.common;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hssightline.api.ai.AiUnavailableException;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;

/**
 * /api/mobile/** 컨트롤러의 오류를 공통 응답 형식으로 바꾼다.
 * AI 서비스로 그대로 전달하는 기존 /api/** 프록시에는 적용하지 않는다.
 */
@RestControllerAdvice(basePackages = "com.hssightline.api.mobile")
public class MobileExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(MobileExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<Map<String, Object>> api(ApiException ex) {
		return ApiResponses.error(ex.code(), ex.details());
	}

	@ExceptionHandler(AiUnavailableException.class)
	ResponseEntity<Map<String, Object>> aiUnavailable(AiUnavailableException ex) {
		return ApiResponses.error(ResultCode.SERVER_UNAVAILABLE, List.of());
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class,
			MethodArgumentTypeMismatchException.class, MultipartException.class })
	ResponseEntity<Map<String, Object>> unreadable(Exception ex) {
		return ApiResponses.error(ResultCode.VALIDATION_ERROR, List.of());
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	ResponseEntity<Map<String, Object>> missingParameter(MissingServletRequestParameterException ex) {
		return ApiResponses.error(ResultCode.VALIDATION_ERROR,
				List.of(FieldErrors.detail(ex.getParameterName(), FieldErrors.REQUIRED)));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<Map<String, Object>> unexpected(Exception ex) {
		log.error("Unexpected error in mobile API", ex);
		return ApiResponses.error(ResultCode.INTERNAL_ERROR, List.of());
	}

}

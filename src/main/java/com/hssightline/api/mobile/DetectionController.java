package com.hssightline.api.mobile;

import java.util.Map;

import com.hssightline.api.docs.MobileApiSchemas;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.hssightline.api.common.ApiResponses;
import com.hssightline.api.common.ResultCode;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 감지 기록·조치·근거 이미지 API (IF-05, IF-06). */
@Tag(name = "02 감지·조치")
@RestController
@RequestMapping("/api/mobile/detections")
public class DetectionController {

	private final DetectionService service;

	public DetectionController(DetectionService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "감지 기록 검색·페이지 조회", description = "장소·감지 유형·메모 검색. counts는 검색·상태·세션 조건과 무관한 전체 건수입니다. next_cursor를 동일한 조회 조건으로 전달하세요.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "감지 기록 검색·페이지 조회", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.DetectionsResponse.class))),
		@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR · INVALID_CURSOR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "404", description = "SESSION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> list(@RequestParam(required = false) String query,
			@io.swagger.v3.oas.annotations.Parameter(description = "조치 상태", schema = @Schema(allowableValues = {"ALL", "UNREVIEWED", "IN_PROGRESS", "RESOLVED"}, defaultValue = "ALL"))
			@RequestParam(required = false) String status,
			@RequestParam(name = "session_id", required = false) String sessionId,
			@io.swagger.v3.oas.annotations.Parameter(description = "페이지 크기", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
			@RequestParam(required = false) String limit, @RequestParam(required = false) String cursor) {
		return ApiResponses.of(ResultCode.DETECTIONS_FETCHED, service.list(query, status, sessionId, limit, cursor));
	}

	@GetMapping("/{eventId}")
	@Operation(summary = "감지 상세 조회", description = "AI 설명, 조치 version, 감지 전후 근거 장면을 반환합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "감지 상세 조회", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.DetectionResponse.class))),
		@ApiResponse(responseCode = "404", description = "DETECTION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> detail(@PathVariable String eventId) {
		return ApiResponses.of(ResultCode.DETECTION_FETCHED, service.detail(eventId));
	}

	@PutMapping("/{eventId}/action")
	@Operation(summary = "조치 상태·메모 저장", description = "최초 expected_version은 null. 수정 시 상세 조회의 version을 전달합니다. 충돌 시 상세를 다시 읽고 확인하세요.")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "application/json",
		schema = @Schema(implementation = MobileApiSchemas.ActionRequest.class), examples = @ExampleObject(value = "{\"status\":\"IN_PROGRESS\",\"memo\":\"현장 확인 중\",\"expected_version\":null}")))
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "조치 상태·메모 저장", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ActionResponse.class), examples = @ExampleObject(value = "{\"code\":\"ACTION_SAVED\",\"message\":\"조치 기록을 저장했어요.\",\"data\":{\"event_id\":\"1\",\"exists\":true,\"status\":\"IN_PROGRESS\",\"status_label\":\"확인 중\",\"memo\":\"현장 확인 중\",\"version\":0,\"updated_at\":\"2026-11-17T02:00:00Z\"}}"))),
		@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "404", description = "DETECTION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "409", description = "ACTION_VERSION_CONFLICT", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> saveAction(@PathVariable String eventId,
			@RequestBody(required = false) Map<String, Object> body) {
		return ApiResponses.of(ResultCode.ACTION_SAVED, service.saveAction(eventId, body));
	}

	@GetMapping("/{eventId}/scenes/{sceneId}/image")
	@Operation(summary = "감지 근거 장면 JPEG", description = "sceneId는 감지 상세의 scenes[].scene_id를 사용합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "감지 근거 장면 JPEG", content = @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")), headers = {@Header(name = "X-Result-Code", schema = @Schema(type = "string"))}),
		@ApiResponse(responseCode = "404", description = "DETECTION_NOT_FOUND · SCENE_NOT_FOUND · IMAGE_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<byte[]> sceneImage(@PathVariable String eventId, @PathVariable String sceneId) {
		return ApiResponses.jpeg(ResultCode.SCENE_IMAGE_FETCHED, service.sceneImage(eventId, sceneId), null);
	}

}

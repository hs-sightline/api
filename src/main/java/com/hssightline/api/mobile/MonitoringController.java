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

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 상태·카메라·관제 세션 API (IF-01~IF-04). */
@Tag(name = "01 관제·카메라")
@RestController
@RequestMapping("/api/mobile")
public class MonitoringController {

	private final MonitoringService service;

	public MonitoringController(MonitoringService service) {
		this.service = service;
	}

	@GetMapping("/state")
	@Operation(summary = "서버·관제 상태 조회", description = "홈 집계와 관제 상태. 관제 중 450ms, 대기 시 2.5초 간격으로 앱이 조회합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "서버·관제 상태 조회", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.StateResponse.class), examples = @ExampleObject(value = "{\"code\":\"STATE_FETCHED\",\"message\":\"서버와 관제 상태를 조회했어요.\",\"data\":{\"connection\":\"CONNECTED\",\"server_instance_id\":\"demo-instance\",\"detection_revision\":0,\"checked_at\":\"2026-11-17T02:00:00Z\",\"counts\":{\"unreviewed\":0,\"in_progress\":0,\"cameras\":2},\"monitoring\":{\"status\":\"IDLE\",\"session_id\":null,\"camera_id\":null,\"metrics\":{\"people_in_zone\":null,\"inference_ms\":null,\"session_detection_count\":null}}}}"))),
		@ApiResponse(responseCode = "404", description = "SESSION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> state(@RequestParam(name = "session_id", required = false) String sessionId) {
		return ApiResponses.of(ResultCode.STATE_FETCHED, service.state(blankToNull(sessionId)));
	}

	@GetMapping("/cameras")
	@Operation(summary = "카메라 목록 조회", description = "시연·RTSP 카메라와 상태를 반환합니다. RTSP 원본 주소는 노출하지 않습니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "카메라 목록 조회", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.CamerasResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> cameras() {
		return ApiResponses.of(ResultCode.CAMERAS_FETCHED, service.cameras());
	}

	@PostMapping("/cameras")
	@Operation(summary = "RTSP 카메라 등록", description = "등록은 스트림 연결 성공을 보장하지 않습니다. 분석 시작 후 연결 상태를 확인합니다.")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "application/json",
		schema = @Schema(implementation = MobileApiSchemas.CameraRequest.class), examples = @ExampleObject(value = "{\"camera_name\":\"1층 복도\",\"location\":\"중앙관 1층\",\"rtsp_url\":\"rtsp://192.168.0.10:554/stream\"}")))
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "201", description = "RTSP 카메라 등록", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.CameraCreatedResponse.class), examples = @ExampleObject(value = "{\"code\":\"CAMERA_CREATED\",\"message\":\"카메라를 등록했어요.\",\"data\":{\"camera_id\":\"1003\"}}"))),
		@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "403", description = "CAMERA_HOST_NOT_ALLOWED", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> registerCamera(@RequestBody(required = false) Map<String, Object> body) {
		return ApiResponses.of(ResultCode.CAMERA_CREATED, Map.of("camera_id", service.registerCamera(body)));
	}

	@DeleteMapping("/cameras/{cameraId}")
	@Operation(summary = "카메라 삭제", description = "시연 카메라와 현재 관제 중인 카메라는 삭제할 수 없습니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "204", description = "카메라 삭제", content = @Content, headers = {@Header(name = "X-Result-Code", schema = @Schema(type = "string"))}),
		@ApiResponse(responseCode = "403", description = "DEMO_CAMERA_DELETE_FORBIDDEN", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "404", description = "CAMERA_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "409", description = "CAMERA_IN_USE", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Void> deleteCamera(@PathVariable String cameraId) {
		service.deleteCamera(cameraId);
		return ApiResponses.noContent(ResultCode.CAMERA_DELETED);
	}

	@PostMapping("/monitoring-sessions")
	@Operation(summary = "관제 시작", description = "감지 설정은 이번 분석에 적용합니다. 카메라 ID는 목록 조회에서 얻습니다.")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "application/json",
		schema = @Schema(implementation = MobileApiSchemas.StartRequest.class), examples = @ExampleObject(value = "{\"camera_id\":\"1001\",\"settings\":{\"detect_falls\":true,\"detect_presence\":true,\"presence_seconds\":15,\"roi\":{\"left\":0,\"top\":0,\"right\":100,\"bottom\":100}}}")))
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "201", description = "관제 시작", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.SessionStartedResponse.class))),
		@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR · INVALID_ROI", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "404", description = "CAMERA_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "409", description = "WEB_CONTROL_ACTIVE · SESSION_ALREADY_ACTIVE · SESSION_BUSY", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> start(@RequestBody(required = false) Map<String, Object> body) {
		return ApiResponses.of(ResultCode.SESSION_STARTED, service.start(body));
	}

	@PatchMapping("/monitoring-sessions/{sessionId}")
	@Operation(summary = "관제 일시정지·재개·종료", description = "command로 PAUSE, RESUME, STOP을 전달합니다.")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "application/json",
		schema = @Schema(implementation = MobileApiSchemas.ControlRequest.class), examples = @ExampleObject(value = "{\"command\":\"PAUSE\"}")))
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "관제 일시정지·재개·종료", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.MonitoringResponse.class))),
		@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "404", description = "SESSION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "409", description = "INVALID_SESSION_STATE · SESSION_ENDED", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> control(@PathVariable String sessionId,
			@RequestBody(required = false) Map<String, Object> body) {
		MonitoringService.ControlResult result = service.control(sessionId, body);
		return ApiResponses.of(result.code(), result.monitoring());
	}

	@GetMapping("/monitoring-sessions/{sessionId}/frame")
	@Operation(summary = "현재 관제 장면 JPEG", description = "감지 박스는 서버가 그립니다. 아직 장면이 없으면 204입니다. 종료된 관제는 오류를 반환합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "현재 관제 장면 JPEG", content = @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")), headers = {@Header(name = "X-Result-Code", schema = @Schema(type = "string")), @Header(name = "X-Frame-Number", schema = @Schema(type = "integer", format = "int64")), @Header(name = "X-Captured-At", schema = @Schema(type = "string", format = "date-time"))}),
		@ApiResponse(responseCode = "204", description = "FRAME_PENDING: 첫 장면 준비 중", content = @Content, headers = @Header(name = "X-Result-Code", schema = @Schema(type = "string"))),
		@ApiResponse(responseCode = "404", description = "SESSION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "409", description = "SESSION_ENDED", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<?> frame(@PathVariable String sessionId) {
		MonitoringService.Frame frame = service.frame(sessionId);
		if (frame == null) {
			return ApiResponses.noContent(ResultCode.FRAME_PENDING);
		}
		HttpHeaders headers = new HttpHeaders();
		headers.set("X-Frame-Number", Long.toString(frame.number()));
		if (frame.capturedAt() != null) {
			headers.set("X-Captured-At", frame.capturedAt());
		}
		return ApiResponses.jpeg(ResultCode.FRAME_FETCHED, frame.jpeg(), headers);
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

}

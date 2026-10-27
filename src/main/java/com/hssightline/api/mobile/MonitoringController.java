package com.hssightline.api.mobile;

import java.util.Map;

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
@RestController
@RequestMapping("/api/mobile")
public class MonitoringController {

	private final MonitoringService service;

	public MonitoringController(MonitoringService service) {
		this.service = service;
	}

	@GetMapping("/state")
	public ResponseEntity<Map<String, Object>> state(@RequestParam(name = "session_id", required = false) String sessionId) {
		return ApiResponses.of(ResultCode.STATE_FETCHED, service.state(blankToNull(sessionId)));
	}

	@GetMapping("/cameras")
	public ResponseEntity<Map<String, Object>> cameras() {
		return ApiResponses.of(ResultCode.CAMERAS_FETCHED, service.cameras());
	}

	@PostMapping("/cameras")
	public ResponseEntity<Map<String, Object>> registerCamera(@RequestBody(required = false) Map<String, Object> body) {
		return ApiResponses.of(ResultCode.CAMERA_CREATED, Map.of("camera_id", service.registerCamera(body)));
	}

	@DeleteMapping("/cameras/{cameraId}")
	public ResponseEntity<Void> deleteCamera(@PathVariable String cameraId) {
		service.deleteCamera(cameraId);
		return ApiResponses.noContent(ResultCode.CAMERA_DELETED);
	}

	@PostMapping("/monitoring-sessions")
	public ResponseEntity<Map<String, Object>> start(@RequestBody(required = false) Map<String, Object> body) {
		return ApiResponses.of(ResultCode.SESSION_STARTED, service.start(body));
	}

	@PatchMapping("/monitoring-sessions/{sessionId}")
	public ResponseEntity<Map<String, Object>> control(@PathVariable String sessionId,
			@RequestBody(required = false) Map<String, Object> body) {
		MonitoringService.ControlResult result = service.control(sessionId, body);
		return ApiResponses.of(result.code(), result.monitoring());
	}

	@GetMapping("/monitoring-sessions/{sessionId}/frame")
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

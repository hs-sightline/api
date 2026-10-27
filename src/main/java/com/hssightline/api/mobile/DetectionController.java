package com.hssightline.api.mobile;

import java.util.Map;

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
@RestController
@RequestMapping("/api/mobile/detections")
public class DetectionController {

	private final DetectionService service;

	public DetectionController(DetectionService service) {
		this.service = service;
	}

	@GetMapping
	public ResponseEntity<Map<String, Object>> list(@RequestParam(required = false) String query,
			@RequestParam(required = false) String status,
			@RequestParam(name = "session_id", required = false) String sessionId,
			@RequestParam(required = false) String limit, @RequestParam(required = false) String cursor) {
		return ApiResponses.of(ResultCode.DETECTIONS_FETCHED, service.list(query, status, sessionId, limit, cursor));
	}

	@GetMapping("/{eventId}")
	public ResponseEntity<Map<String, Object>> detail(@PathVariable String eventId) {
		return ApiResponses.of(ResultCode.DETECTION_FETCHED, service.detail(eventId));
	}

	@PutMapping("/{eventId}/action")
	public ResponseEntity<Map<String, Object>> saveAction(@PathVariable String eventId,
			@RequestBody(required = false) Map<String, Object> body) {
		return ApiResponses.of(ResultCode.ACTION_SAVED, service.saveAction(eventId, body));
	}

	@GetMapping("/{eventId}/scenes/{sceneId}/image")
	public ResponseEntity<byte[]> sceneImage(@PathVariable String eventId, @PathVariable String sceneId) {
		return ApiResponses.jpeg(ResultCode.SCENE_IMAGE_FETCHED, service.sceneImage(eventId, sceneId), null);
	}

}

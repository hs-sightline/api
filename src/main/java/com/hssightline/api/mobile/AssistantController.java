package com.hssightline.api.mobile;

import java.io.IOException;
import java.util.Map;

import com.hssightline.api.docs.MobileApiSchemas;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.hssightline.api.common.ApiException;
import com.hssightline.api.common.ApiResponses;
import com.hssightline.api.common.ResultCode;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 도우미 대화와 음성 인식 API (IF-07, IF-08). 답변 읽기는 Android 기기 TTS가 맡는다. */
@Tag(name = "03 도우미·음성")
@RestController
@RequestMapping("/api/mobile")
public class AssistantController {

	private final AssistantService assistant;

	private final SpeechService speech;

	public AssistantController(AssistantService assistant, SpeechService speech) {
		this.assistant = assistant;
		this.speech = speech;
	}

	@PostMapping("/assistant/conversations")
	@Operation(summary = "음성 도우미 대화 생성", description = "대화는 메모리에 저장되어 Spring 재시작 시 사라집니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "201", description = "음성 도우미 대화 생성", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ConversationResponse.class), examples = @ExampleObject(value = "{\"code\":\"CONVERSATION_CREATED\",\"message\":\"대화를 시작했어요.\",\"data\":{\"conversation_id\":\"1\",\"created_at\":\"2026-11-17T02:00:00Z\"}}"))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> createConversation() {
		return ApiResponses.of(ResultCode.CONVERSATION_CREATED, assistant.createConversation());
	}

	@PostMapping("/assistant/conversations/{conversationId}/turns")
	@Operation(summary = "질문 제출", description = "기본 최대 25초 대기. PROCESSING이면 같은 turn_id로 GET 조회합니다. 같은 ID·같은 본문 재요청은 200으로 기존 결과를 반환합니다.")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "application/json",
		schema = @Schema(implementation = MobileApiSchemas.TurnRequest.class), examples = @ExampleObject(value = "{\"turn_id\":\"demo-turn-1\",\"question\":\"확인할 감지 기록 알려줘\"}")))
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "201", description = "질문 제출", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.TurnResponse.class), examples = @ExampleObject(value = "{\"code\":\"ASSISTANT_TURN_CREATED\",\"message\":\"질문 처리 결과를 저장했어요.\",\"data\":{\"conversation_id\":\"1\",\"turn_id\":\"demo-turn-1\",\"question\":\"확인할 감지 기록 알려줘\",\"selected_event_id\":null,\"response_status\":\"PROCESSING\",\"answer\":null,\"failure_code\":null,\"related_detections\":[],\"actions\":[],\"engine\":null,\"created_at\":\"2026-11-17T02:00:00Z\",\"completed_at\":null}}"))),
		@ApiResponse(responseCode = "200", description = "같은 turn_id·본문의 기존 결과", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.TurnResponse.class))),
		@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "404", description = "CONVERSATION_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "409", description = "TURN_ID_CONFLICT · CONVERSATION_BUSY", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> ask(@PathVariable String conversationId,
			@RequestBody(required = false) Map<String, Object> body) {
		AssistantService.TurnResult result = assistant.ask(conversationId, body);
		return ApiResponses.of(result.created() ? ResultCode.ASSISTANT_TURN_CREATED : ResultCode.ASSISTANT_TURN_FETCHED,
				result.data());
	}

	@GetMapping("/assistant/conversations/{conversationId}/turns/{turnId}")
	@Operation(summary = "질문 처리 결과 조회", description = "response_status는 PROCESSING, SUCCEEDED, FAILED. 기본 처리 제한은 60초이며 실패 원인은 failure_code입니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "질문 처리 결과 조회", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.TurnResponse.class))),
		@ApiResponse(responseCode = "404", description = "CONVERSATION_NOT_FOUND · TURN_NOT_FOUND", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> turn(@PathVariable String conversationId, @PathVariable String turnId) {
		return ApiResponses.of(ResultCode.ASSISTANT_TURN_FETCHED, assistant.turn(conversationId, turnId));
	}

	@PostMapping("/speech/transcriptions")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(mediaType = "multipart/form-data",
		schema = @Schema(implementation = MobileApiSchemas.AudioUpload.class)))
	@Operation(summary = "WAV 음성 인식", description = "WAV PCM 16bit·16kHz·mono, 최대 20초·1MiB. 현재 앱의 M4A 녹음은 기존 /api/speech/transcribe 경로를 사용합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponses({
		@ApiResponse(responseCode = "200", description = "WAV 음성 인식", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.TranscriptionResponse.class))),
		@ApiResponse(responseCode = "400", description = "EMPTY_AUDIO · AUDIO_DURATION_EXCEEDED · VALIDATION_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "413", description = "AUDIO_TOO_LARGE", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "415", description = "UNSUPPORTED_AUDIO", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "422", description = "SPEECH_NOT_RECOGNIZED", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class))),
		@ApiResponse(responseCode = "503", description = "SERVER_UNAVAILABLE 또는 기능별 사용 불가 코드", content = @Content(mediaType = "application/json", schema = @Schema(implementation = MobileApiSchemas.ErrorResponse.class)))
	})
	public ResponseEntity<Map<String, Object>> transcribe(@RequestPart(name = "file", required = false) MultipartFile file)
			throws IOException {
		if (file == null || file.isEmpty()) {
			throw new ApiException(ResultCode.EMPTY_AUDIO);
		}
		if (file.getSize() > SpeechService.MAX_BYTES) {
			throw new ApiException(ResultCode.AUDIO_TOO_LARGE);
		}
		return ApiResponses.of(ResultCode.SPEECH_TRANSCRIBED, speech.transcribe(file.getBytes()));
	}

}

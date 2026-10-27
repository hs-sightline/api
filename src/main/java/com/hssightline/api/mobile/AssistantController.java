package com.hssightline.api.mobile;

import java.io.IOException;
import java.util.Map;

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
	public ResponseEntity<Map<String, Object>> createConversation() {
		return ApiResponses.of(ResultCode.CONVERSATION_CREATED, assistant.createConversation());
	}

	@PostMapping("/assistant/conversations/{conversationId}/turns")
	public ResponseEntity<Map<String, Object>> ask(@PathVariable String conversationId,
			@RequestBody(required = false) Map<String, Object> body) {
		AssistantService.TurnResult result = assistant.ask(conversationId, body);
		return ApiResponses.of(result.created() ? ResultCode.ASSISTANT_TURN_CREATED : ResultCode.ASSISTANT_TURN_FETCHED,
				result.data());
	}

	@GetMapping("/assistant/conversations/{conversationId}/turns/{turnId}")
	public ResponseEntity<Map<String, Object>> turn(@PathVariable String conversationId, @PathVariable String turnId) {
		return ApiResponses.of(ResultCode.ASSISTANT_TURN_FETCHED, assistant.turn(conversationId, turnId));
	}

	@PostMapping("/speech/transcriptions")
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

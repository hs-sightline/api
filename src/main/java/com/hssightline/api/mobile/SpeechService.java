package com.hssightline.api.mobile;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.Map;

import com.hssightline.api.ai.AiClient;
import com.hssightline.api.ai.AiUnavailableException;
import com.hssightline.api.common.ApiException;
import com.hssightline.api.common.ResultCode;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

/**
 * 음성 인식(IF-07). 교환 규격(WAV PCM 16bit·16kHz·mono, 최대 20초·1MiB)을 이 서비스에서 먼저 검사한 뒤
 * AI 서비스의 Whisper 인식으로 넘긴다. 원본 음성은 저장하지 않는다.
 */
@Service
public class SpeechService {

	static final int MAX_BYTES = 1024 * 1024;

	static final double MAX_SECONDS = 20.0;

	private final AiClient ai;

	public SpeechService(AiClient ai) {
		this.ai = ai;
	}

	public Map<String, Object> transcribe(byte[] audio) {
		if (audio == null || audio.length == 0) {
			throw new ApiException(ResultCode.EMPTY_AUDIO);
		}
		if (audio.length > MAX_BYTES) {
			throw new ApiException(ResultCode.AUDIO_TOO_LARGE);
		}
		double seconds = wavSeconds(audio);
		if (seconds <= 0) {
			throw new ApiException(ResultCode.EMPTY_AUDIO);
		}
		if (seconds > MAX_SECONDS + 0.05) {
			throw new ApiException(ResultCode.AUDIO_DURATION_EXCEEDED);
		}
		AiClient.Reply reply;
		try {
			reply = ai.postFile("/api/speech/transcribe", "speech.wav", audio, MediaType.parseMediaType("audio/wav"));
		}
		catch (AiUnavailableException ex) {
			throw new ApiException(ResultCode.STT_UNAVAILABLE);
		}
		if (!reply.ok()) {
			throw new ApiException(switch (reply.status()) {
				case 422 -> ResultCode.SPEECH_NOT_RECOGNIZED;
				case 413 -> ResultCode.AUDIO_DURATION_EXCEEDED;
				case 400 -> ResultCode.UNSUPPORTED_AUDIO;
				default -> ResultCode.STT_UNAVAILABLE;
			});
		}
		String text = Json.str(reply.body(), "text");
		if (text == null || text.isBlank()) {
			throw new ApiException(ResultCode.SPEECH_NOT_RECOGNIZED);
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("text", text.strip());
		data.put("audio_seconds", Math.round(seconds * 10) / 10.0);
		data.put("engine", Json.str(reply.body(), "engine"));
		return data;
	}

	/** RIFF/WAVE 헤더를 읽어 길이(초)를 돌려준다. 규격이 다르면 UNSUPPORTED_AUDIO. */
	static double wavSeconds(byte[] audio) {
		ByteBuffer buffer = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN);
		if (audio.length < 12 || !ascii(audio, 0, "RIFF") || !ascii(audio, 8, "WAVE")) {
			throw new ApiException(ResultCode.UNSUPPORTED_AUDIO);
		}
		boolean formatOk = false;
		int position = 12;
		while (position + 8 <= audio.length) {
			String id = new String(audio, position, 4, java.nio.charset.StandardCharsets.US_ASCII);
			long size = Integer.toUnsignedLong(buffer.getInt(position + 4));
			int body = position + 8;
			if (id.equals("fmt ")) {
				if (size < 16 || body + 16 > audio.length) {
					throw new ApiException(ResultCode.UNSUPPORTED_AUDIO);
				}
				int format = Short.toUnsignedInt(buffer.getShort(body));
				int channels = Short.toUnsignedInt(buffer.getShort(body + 2));
				int rate = buffer.getInt(body + 4);
				int bits = Short.toUnsignedInt(buffer.getShort(body + 14));
				if (format != 1 || channels != 1 || rate != 16000 || bits != 16) {
					throw new ApiException(ResultCode.UNSUPPORTED_AUDIO);
				}
				formatOk = true;
			}
			else if (id.equals("data")) {
				if (!formatOk) {
					throw new ApiException(ResultCode.UNSUPPORTED_AUDIO);
				}
				// 녹음 중단으로 헤더 크기가 실제보다 크게 남는 경우가 있어 실제 바이트 수와 비교한다.
				long bytes = Math.min(size, audio.length - (long) body);
				return bytes / (16000.0 * 2);
			}
			position = (int) Math.min(Integer.MAX_VALUE, body + size + (size & 1));
		}
		throw new ApiException(ResultCode.UNSUPPORTED_AUDIO);
	}

	private static boolean ascii(byte[] bytes, int offset, String text) {
		for (int i = 0; i < text.length(); i++) {
			if (bytes[offset + i] != text.charAt(i)) {
				return false;
			}
		}
		return true;
	}

}

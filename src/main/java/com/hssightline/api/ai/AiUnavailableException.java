package com.hssightline.api.ai;

/** AI 서비스에 연결하지 못했거나 응답을 받지 못했다. */
public class AiUnavailableException extends RuntimeException {

	public AiUnavailableException(Throwable cause) {
		super("AI service unavailable", cause);
	}

}

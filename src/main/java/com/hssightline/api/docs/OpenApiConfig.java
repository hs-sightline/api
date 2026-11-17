package com.hssightline.api.docs;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 문서 생성은 AI 서버나 로컬 저장소에 접근하지 않는다. */
@Configuration
public class OpenApiConfig {

	@Bean
	OpenAPI sightlineOpenApi() {
		return new OpenAPI().info(new Info().title("Sightline Mobile API").version("v1")
			.description("""
				로컬 시연용 Spring API. 앱·웹 → Spring(:8765) → AI(:8770) 순서로 연결합니다.
				문서 열람에는 AI 서버가 필요 없지만, 관제·감지·음성 요청 실행에는 AI 서버가 필요합니다.
				
				JSON 응답은 `code`, `message`, `data`이며 입력 오류에는 `details`가 추가됩니다.
				JPEG 및 204 응답은 JSON 본문 대신 `X-Result-Code` 헤더를 사용합니다.
				공개 ID는 숫자 문자열, 시각은 UTC ISO 8601입니다. ID는 목록 조회 결과를 사용하세요.
				대화는 메모리에 있어 Spring 재시작 시 사라집니다. 인증은 현재 구현되어 있지 않습니다.
				
				기존 `/api/**` AI 전달 경로와 웹 화면은 이 문서의 자동 생성 대상에서 제외합니다.
				앱은 M4A 녹음을 `/api/speech/transcribe`로, 답변 읽기를 `/api/speech/synthesize`로 요청합니다.
				아래 모바일 음성 API는 WAV PCM 16bit·16kHz·mono 전용이므로 M4A를 보낼 수 없습니다.
				
				결과 코드 전체 목록은 저장소의 `docs/result-codes.md`를 참고하세요.
				"""));
	}

}

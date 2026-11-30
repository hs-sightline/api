# Sightline API

## 팀 소개

한성대학교 산학협력프로젝트 **7분반 7팀 멋쟁이토마토**입니다.

| 이름 | 담당 |
|---|---|
| 진성원 | 프론트엔드 |
| 허현 | 프론트엔드 |
| 홍주영 | 백엔드 |
| 조윤지 | 팀장, 프로젝트 관리, 백엔드 |
| 유상완 | 백엔드 |

## 프로젝트 소개

**Sightline**은 시설 관리자가 영상에서 생성된 낙상·장기 체류 등의 감지 후보와
근거 장면을 확인하고, 조치 상태와 메모를 기록하는 관제 프로젝트입니다.
모바일 앱, 공개 API와 웹 화면, 영상·음성 AI 서비스를 나누어 관리합니다.
현장 음성 구조 요청의 보드 시연과 학습 자료는 개발문서에 정리했습니다.
AI 결과는 관리자가 확인할 후보 정보로 제공합니다.

| 저장소 | 역할 |
|---|---|
| [api](https://github.com/hs-sightline/api) | Spring Boot 공개 API, 웹 화면, 개발문서 6종 |
| [ai](https://github.com/hs-sightline/ai) | FastAPI 영상·자세·음성 분석, 기능 호출 학습 자료 |
| [mobile](https://github.com/hs-sightline/mobile) | React Native·Expo Android 관제 앱 |

## 최종 제출 문서와 버전

- [개발문서 6종 목록](https://github.com/hs-sightline/api/tree/main/docs/final)
- 제출 브랜치: `main`
- 제출 태그: `final-submission-2026-v2`
- 문서의 시험 환경과 현재 소스 구성 차이는 [문서 기준 안내](https://github.com/hs-sightline/api/tree/main/docs/final#문서와-소스의-기준)를 확인하세요.

모바일 앱과 웹 화면이 접속하는 공개 백엔드 API입니다. **Spring Boot 4.1 · Java 21 · Gradle**로 만들었습니다.
기본 포트는 `8765`이고, 분석·음성·LLM 요청은 FastAPI AI 서비스([`hs-sightline/ai`](https://github.com/hs-sightline/ai))로 전달합니다.

## 역할 분리

| 저장소 | 기술 | 맡는 일 |
|---|---|---|
| `api` (이 저장소) | Spring Boot | 앱·웹의 단일 진입점, 사용자·시설·카메라·사건 기록·인증 API |
| `ai` | FastAPI | 영상 분석, 음성 인식, sLLM 기능 호출, LLM 학습 |
| `mobile` | React Native | Android 앱 |

API 명세서의 모바일 계약(`/api/mobile/**`)은 이 서비스가 직접 처리합니다. 공통 응답 형식과 커스텀
결과 코드를 적용하고, 내부적으로는 AI 서비스의 기존 API를 호출하는 어댑터입니다. 그 밖의 `/api/**` 요청은
지금처럼 AI 서비스로 그대로 전달합니다(`AiProxyController`). 같은 경로의 컨트롤러가 있으면 그쪽이 먼저
선택되므로, 남은 API도 하나씩 이 서비스로 옮겨 오면 됩니다.

## 실행

JDK 21 이상이 필요합니다. JDK 21이 없으면 Gradle이 첫 빌드 때 자동으로 받습니다.
먼저 `ai` 서비스를 `127.0.0.1:8770`에서 실행한 뒤:

```bash
./gradlew bootRun          # Windows: gradlew.bat bootRun 또는 start.cmd
```

- API 및 웹: http://127.0.0.1:8765
- API 자체 상태: http://127.0.0.1:8765/health
- AI 서비스 상태(전달): http://127.0.0.1:8765/api/health
- Actuator: http://127.0.0.1:8765/actuator/health

AI 서비스 주소나 포트를 바꾸려면 환경 변수 `AI_SERVICE_URL`, `PORT`를 씁니다(`.env.example` 참고).
숫자 ID 매핑과 조치 version은 `SIGHTLINE_DATA_DIR`(기본 `data/`)의 `mobile-api.properties`에 저장합니다.
카메라 등록을 특정 호스트로 제한하려면 `ALLOWED_CAMERA_HOSTS`에 `host` 또는 `host:port`를 쉼표로 적습니다.

## Swagger UI (로컬 시연)

Spring Boot 4.1에 맞는 springdoc-openapi 3.2.0을 사용합니다.

```bash
./gradlew bootRun
```

- Swagger UI: http://127.0.0.1:8765/swagger-ui.html
- OpenAPI JSON: http://127.0.0.1:8765/v3/api-docs
- OpenAPI YAML: http://127.0.0.1:8765/v3/api-docs.yaml

문서 자체는 AI 서비스 없이 열 수 있습니다. 실제 카메라·관제·감지·음성 요청을 실행하려면
AI 서비스를 먼저 켜세요. DB를 새로 설치할 필요는 없습니다. 기존 AI SQLite와 Spring의
`data/mobile-api.properties`를 그대로 사용합니다.

문서 범위는 Spring이 직접 처리하는 `/api/mobile/**`와 `/health`입니다. 웹 화면과
범용 `/api/**` 전달 컨트롤러는 제외합니다. 요청 필수값·예시, 중첩 응답 모델,
JPEG·204 헤더와 WAV 파일 업로드 규격을 확인할 수 있습니다.
결과 코드 전체 목록은 [결과 코드 문서](docs/result-codes.md)에 별도로 정리했습니다.

시연 순서:

1. `GET /health`에서 `ai_reachable` 확인 → `GET /api/mobile/cameras`에서 카메라 ID 확인.
2. `POST /api/mobile/monitoring-sessions`에 해당 ID와 감지 설정 전달.
3. 상태·프레임 조회 후 감지 목록 → 상세 → 근거 이미지 확인.
4. 조치 저장 시 최초 `expected_version`은 `null`, 수정 시 상세의 `action.version` 사용.
5. 도우미 대화 생성 → 질문 제출. `PROCESSING`이면 같은 `turn_id`로 결과 조회.

Swagger의 `Try it out`은 실제 관제와 저장 데이터를 변경할 수 있습니다. 예시 ID 대신
직접 조회한 ID를 넣으세요. 감지 설정은 기기에 저장했다가 관제 시작 시 전달하는 현재 방식입니다.

모바일 음성 인식 경로는 WAV PCM 16bit·16kHz·mono, 20초·1MiB 전용입니다. 현재 앱의
M4A 녹음은 기존 `POST /api/speech/transcribe`, 음성 출력은 `POST /api/speech/synthesize`로
전달됩니다. 이번 작업은 문서화이며 음성 형식 지원이나 기존 저장·동시성 동작을 변경하지 않습니다.

문서 모델은 `docs/MobileApiSchemas.java`에 있습니다. 런타임이 Map 기반이므로 API 필드를
바꿀 때는 문서 모델도 함께 갱신하세요. `OpenApiTests`가 AI 서비스 없이 Swagger 리소스,
문서 범위, 주요 요청·응답 모델과 바이너리 응답을 검증합니다.

## 모바일 API (API 명세서)

모든 JSON 응답은 `{"code", "message", "data", "details"}` 형식입니다. 앱은 메시지가 아니라 `code`로
분기합니다. JPEG와 204 응답은 본문 대신 `X-Result-Code` 헤더에 코드를 담습니다. 식별자는 모두 숫자
문자열이고 시각은 UTC ISO 8601입니다.

| Method | URL | 성공 코드 | 내부 처리 |
|---|---|---|---|
| GET | `/api/mobile/state?session_id=` | `STATE_FETCHED` | AI `/api/mobile/state`, `/api/analyses`, `/api/mobile/cameras` 조합 |
| GET | `/api/mobile/cameras` | `CAMERAS_FETCHED` | AI 카메라 목록. RTSP 주소는 응답에 넣지 않음 |
| POST | `/api/mobile/cameras` | `CAMERA_CREATED` | 이름 50자·장소 80자·주소 2048자, `rtsp://`·`rtsps://`만 허용 |
| DELETE | `/api/mobile/cameras/{camera_id}` | `CAMERA_DELETED`(204) | 시연 카메라 403, 관제 중 409 |
| POST | `/api/mobile/monitoring-sessions` | `SESSION_STARTED` | 관심 구역(0~100%)을 비율로 바꿔 AI 관제 시작 |
| PATCH | `/api/mobile/monitoring-sessions/{session_id}` | `SESSION_PAUSED`·`RESUMED`·`STOPPED` | `command`=`PAUSE`·`RESUME`·`STOP` |
| GET | `/api/mobile/monitoring-sessions/{session_id}/frame` | `FRAME_FETCHED`·`FRAME_PENDING`(204) | 감지 박스를 그린 최신 JPEG, `X-Frame-Number`·`X-Captured-At` 헤더 |
| GET | `/api/mobile/detections` | `DETECTIONS_FETCHED` | `query`·`status`·`session_id`·`limit`·`cursor`, `total`과 전체 상태별 `counts` |
| GET | `/api/mobile/detections/{event_id}` | `DETECTION_FETCHED` | AI 설명·조치(`exists`·`version`)·장면(상대 초·이미지 URL) |
| PUT | `/api/mobile/detections/{event_id}/action` | `ACTION_SAVED` | `status`·`memo`(2000자)·`expected_version`, 불일치 시 409 |
| GET | `/api/mobile/detections/{event_id}/scenes/{scene_id}/image` | `SCENE_IMAGE_FETCHED` | 근거 장면 JPEG |
| POST | `/api/mobile/assistant/conversations` | `CONVERSATION_CREATED` | 메모리에 대화 생성 |
| POST | `/api/mobile/assistant/conversations/{id}/turns` | `ASSISTANT_TURN_CREATED`·`FETCHED` | AI `/api/assistant/query`(sLLM 또는 규칙). 같은 `turn_id`·본문은 기존 결과 |
| GET | `/api/mobile/assistant/conversations/{id}/turns/{turn_id}` | `ASSISTANT_TURN_FETCHED` | 응답 지연 시 결과 확인. 60초 넘으면 `FAILED` |
| POST | `/api/mobile/speech/transcriptions` | `SPEECH_TRANSCRIBED` | multipart `file`. WAV PCM 16bit·16kHz·mono, 20초·1MiB 검사 후 AI Whisper |

오류 코드는 명세서 표 그대로입니다(`src/main/java/com/hssightline/api/common/ResultCode.java`).
관제 실패(RTSP 최초 연결 실패, 장면 수신 실패)는 상태 조회의 `monitoring.last_error_code`로 전달합니다.

### 상태 응답 예시

```json
{
  "code": "STATE_FETCHED",
  "message": "서버와 관제 상태를 조회했어요.",
  "data": {
    "connection": "CONNECTED",
    "server_instance_id": "…",
    "detection_revision": 12,
    "counts": { "unreviewed": 3, "in_progress": 1, "cameras": 4 },
    "monitoring": {
      "status": "RUNNING",
      "session_id": "7", "camera_id": "1001",
      "started_at": "2026-10-27T03:00:00Z",
      "frame_number": 128, "frame_captured_at": "2026-10-27T03:00:51Z",
      "end_reason": null, "last_error_code": null, "last_error_message": null,
      "metrics": { "people_in_zone": 1, "inference_ms": 62, "session_detection_count": 0 }
    }
  }
}
```

`monitoring.status`는 `IDLE`·`PREPARING`·`RUNNING`·`PAUSED`·`STOPPED`·`ENDED`(시연 영상 끝)·`FAILED`입니다.
분석 전·일시정지·종료 상태의 지표는 `null`이며 앱은 "—"로 표시합니다. `detection_revision`이나
`server_instance_id`가 바뀌면 앱이 감지 목록을 다시 읽습니다.

### 앱 전환 시 주의

`GET·POST /api/mobile/cameras`, `DELETE /api/mobile/cameras/{id}`, `GET /api/mobile/state`는 기존 앱과
경로가 같고 응답 형식이 바뀝니다. 모바일 앱의 `src/api.ts`를 명세서 형식(`data` 안의 값, 숫자 ID)으로 함께
바꿔야 합니다. 기존의 `/api/mobile/cameras/{id}/start`, `/api/mobile/{pause|resume|stop}`,
`/api/mobile/frame.jpg`, `/api/analyses`, `/api/assistant/query`, `/api/speech/transcribe`는 그대로
AI 서비스로 전달되므로 앱을 한 번에 바꾸지 않아도 됩니다.

### 아직 이 서비스로 옮기지 않은 것

- 감지 기록·조치 원본은 AI 서비스의 SQLite에 있습니다. 이 서비스는 숫자 ID 매핑과 조치 version만 저장합니다.
- 도우미 대화는 메모리에만 있어 서버를 다시 시작하면 사라집니다(앱은 새 대화를 만들면 됩니다).
- 인증·권한, HTTPS는 아직 없습니다. 실운영 전에 추가해야 합니다.

## 구조

```
src/main/java/com/hssightline/api
├── SightlineApiApplication.java
├── ai/       AI 서비스 연결 설정, /api/** 전달, AI 호출 클라이언트
├── common/   공통 응답 형식·결과 코드·오류 처리
├── mobile/   API 명세서의 /api/mobile/** (상태·카메라·관제·감지·조치·도우미·음성)
├── health/   GET /health
└── web/      웹 프로토타입(/, /static/**)과 보안 헤더
src/main/resources
├── application.yml
└── web/      웹 프로토타입 정적 파일
```

## 테스트

```bash
./gradlew test
```

가짜 AI 서버를 띄워 요청 전달, 상태 확인, 웹 화면, AI 서비스가 꺼졌을 때의 503 응답을 확인합니다.
`MobileApiTests`는 명세서의 엔드포인트마다 성공 코드와 주요 오류 코드(입력 오류, 관심 구역 오류, 세션 상태,
조치 version 충돌, 커서, 음성 규격 등)를 확인합니다.

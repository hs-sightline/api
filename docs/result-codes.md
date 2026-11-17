# API 결과 코드

Spring 모바일 API의 `code`, HTTP 상태, 사용자 안내 문구를 정리합니다.
기준 구현: [ResultCode.java](../src/main/java/com/hssightline/api/common/ResultCode.java). 코드 추가·변경 시 이 문서도 함께 갱신하세요.

## 응답 규칙

- JSON 응답은 `code`, `message`, `data`를 포함합니다. 입력 오류에는 `details`가 추가될 수 있습니다.
- 앱은 변경될 수 있는 `message` 대신 `code`로 분기합니다.
- JPEG와 본문 없는 204 응답은 `X-Result-Code` 헤더에 코드를 담습니다. 표의 `—`는 빈 안내 문구입니다.
- 기존 AI 전달 경로(`/api/speech/**` 등)는 이 공통 응답 규격을 따르지 않을 수 있습니다.

```json
{"code":"VALIDATION_ERROR","message":"입력값을 확인해 주세요.","data":null,"details":[{"field":"camera_name","reason":"REQUIRED"}]}
```

## 성공

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `STATE_FETCHED` | 200 | 서버와 관제 상태를 조회했어요. |
| `CAMERAS_FETCHED` | 200 | 카메라 목록을 조회했어요. |
| `CAMERA_CREATED` | 201 | 카메라를 등록했어요. |
| `CAMERA_DELETED` | 204 | — |
| `SESSION_STARTED` | 201 | 분석 시작 요청을 접수했어요. |
| `SESSION_PAUSED` | 200 | 분석을 일시정지했어요. |
| `SESSION_RESUMED` | 200 | 분석을 재개했어요. |
| `SESSION_STOPPED` | 200 | 관제를 종료했어요. |
| `FRAME_FETCHED` | 200 | — |
| `FRAME_PENDING` | 204 | — |
| `DETECTIONS_FETCHED` | 200 | 감지 기록을 조회했어요. |
| `DETECTION_FETCHED` | 200 | 감지 상세를 조회했어요. |
| `ACTION_SAVED` | 200 | 조치 기록을 저장했어요. |
| `SCENE_IMAGE_FETCHED` | 200 | — |
| `CONVERSATION_CREATED` | 201 | 대화를 시작했어요. |
| `ASSISTANT_TURN_CREATED` | 201 | 질문 처리 결과를 저장했어요. |
| `ASSISTANT_TURN_FETCHED` | 200 | 질문 처리 결과를 조회했어요. |
| `SPEECH_TRANSCRIBED` | 200 | 음성을 텍스트로 변환했어요. |

## 공통 오류

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `VALIDATION_ERROR` | 400 | 입력값을 확인해 주세요. |
| `INVALID_ROI` | 400 | 관심 구역의 범위와 경계 순서를 확인해 주세요. |
| `INVALID_CURSOR` | 400 | 목록을 처음부터 다시 불러와 주세요. |
| `INTERNAL_ERROR` | 500 | 요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요. |
| `SERVER_UNAVAILABLE` | 503 | 분석 서버 상태를 확인해 주세요. |

## 카메라

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `CAMERA_NOT_FOUND` | 404 | 카메라를 찾을 수 없어요. |
| `DEMO_CAMERA_DELETE_FORBIDDEN` | 403 | 시연 카메라는 삭제할 수 없어요. |
| `CAMERA_HOST_NOT_ALLOWED` | 403 | 허용된 카메라 주소를 입력해 주세요. |
| `CAMERA_CONNECTION_FAILED` | 503 | 영상을 연결할 수 없습니다. 카메라 주소와 네트워크를 확인해 주세요. |
| `CAMERA_IN_USE` | 409 | 관제를 종료한 뒤 카메라를 삭제해 주세요. |

## 관제 및 영상

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `SESSION_NOT_FOUND` | 404 | 관제 세션을 찾을 수 없어요. |
| `WEB_CONTROL_ACTIVE` | 409 | 브라우저 관제를 먼저 종료해 주세요. |
| `SESSION_ALREADY_ACTIVE` | 409 | 이미 해당 카메라를 관제하고 있어요. |
| `SESSION_BUSY` | 409 | 관제 전환이 진행 중이에요. 잠시 후 다시 시도해 주세요. |
| `INVALID_SESSION_STATE` | 409 | 관제 상태가 변경되었어요. 다시 확인해 주세요. |
| `SESSION_ENDED` | 409 | 종료된 관제예요. 분석을 다시 시작해 주세요. |
| `ANALYSIS_UNAVAILABLE` | 503 | 영상 분석 기능을 사용할 수 없어요. |
| `FRAME_UNAVAILABLE` | 503 | 현재 영상 장면을 불러오지 못했어요. |

## 감지 기록 및 조치

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `DETECTION_NOT_FOUND` | 404 | 감지 기록을 찾을 수 없어요. |
| `SCENE_NOT_FOUND` | 404 | 근거 장면을 찾을 수 없어요. |
| `IMAGE_NOT_FOUND` | 404 | 저장된 이미지를 찾을 수 없어요. |
| `ACTION_VERSION_CONFLICT` | 409 | 다른 변경사항이 있어요. 최신 조치 기록을 확인해 주세요. |
| `MEDIA_UNAVAILABLE` | 503 | 장면을 불러오지 못했어요. 잠시 후 다시 시도해 주세요. |

## 도우미

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `CONVERSATION_NOT_FOUND` | 404 | 대화를 찾을 수 없어요. 새 대화를 시작해 주세요. |
| `TURN_NOT_FOUND` | 404 | 질문 처리 결과를 찾을 수 없어요. |
| `TURN_ID_CONFLICT` | 409 | 기존 질문과 요청 내용이 달라요. |
| `CONVERSATION_BUSY` | 409 | 이전 질문의 답변을 기다려 주세요. |
| `ASSISTANT_UNAVAILABLE` | 503 | 도우미 기능을 사용할 수 없어요. |

## 음성

| 코드 | HTTP | 안내 문구 |
|---|---|---|
| `EMPTY_AUDIO` | 400 | 녹음된 음성이 없어요. 다시 녹음해 주세요. |
| `AUDIO_DURATION_EXCEEDED` | 400 | 음성은 20초 이내로 녹음해 주세요. |
| `AUDIO_TOO_LARGE` | 413 | 음성 파일 용량이 너무 커요. 다시 녹음해 주세요. |
| `UNSUPPORTED_AUDIO` | 415 | 지원하지 않는 음성 형식이에요. |
| `SPEECH_NOT_RECOGNIZED` | 422 | 말씀하신 내용을 인식하지 못했어요. 다시 말해 주세요. |
| `STT_UNAVAILABLE` | 503 | 음성 인식 기능을 사용할 수 없어요. 직접 입력해 주세요. |

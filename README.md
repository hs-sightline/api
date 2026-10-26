# Sightline API

모바일 앱과 웹 화면이 접속하는 공개 백엔드 API입니다. **Spring Boot 4.1 · Java 21 · Gradle**로 만들었습니다.
기본 포트는 `8765`이고, 분석·음성·LLM 요청은 FastAPI AI 서비스([`hs-sightline/ai`](https://github.com/hs-sightline/ai))로 전달합니다.

## 역할 분리

| 저장소 | 기술 | 맡는 일 |
|---|---|---|
| `api` (이 저장소) | Spring Boot | 앱·웹의 단일 진입점, 사용자·시설·카메라·사건 기록·인증 API |
| `ai` | FastAPI | 영상 분석, 음성 인식, sLLM 기능 호출, LLM 학습 |
| `mobile` | React Native | Android 앱 |

지금은 기존 앱과 호환되도록 `/api/**` 요청을 AI 서비스로 그대로 전달합니다
(`AiProxyController`). 이 서비스에서 같은 경로의 컨트롤러를 만들면 그 API가 먼저 처리되므로,
사건 기록·인증 API를 하나씩 옮겨 오면 됩니다.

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

## 구조

```
src/main/java/com/hssightline/api
├── SightlineApiApplication.java
├── ai/       AI 서비스 연결 설정과 /api/** 전달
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

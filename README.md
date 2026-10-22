# Sightline API

> 기존 `Seongwon20/sightline`의 `aa29495` 상태에서 서비스를 분리했습니다.

모바일 앱과 웹 화면이 접속하는 공개 API 서비스입니다. 기본 포트는 `8765`이며,
AI 분석 요청은 `AI_SERVICE_URL`로 설정한 `sightline-ai` 서비스에 HTTP로 전달합니다.

## 역할

- 모바일·웹의 단일 API 진입점
- 웹 프로토타입 정적 파일 제공
- AI 서비스 상태 확인 및 요청 전달
- 이후 사용자, 시설, 카메라, 사건 기록, 인증 API의 소유 서비스

현재 첫 분리 단계에서는 기존 클라이언트 호환성을 위해 `/api/*` 요청을 AI 서비스에
전달합니다. 저장소와 프로세스 경계를 먼저 만든 뒤, 데이터·인증 API를 이 서비스로
순차 이전합니다.

## 실행

먼저 `sightline-ai`를 `127.0.0.1:8770`에서 실행한 뒤 다음 명령을 사용합니다.

```bash
python3.12 -m venv .venv
source .venv/bin/activate
python -m pip install -r requirements.txt
python launch.py
```

Windows에서는 가상환경 활성화 명령만 `.venv\\Scripts\\activate`로 바꾸면 됩니다.

- API 및 웹: http://127.0.0.1:8765
- API 자체 상태: http://127.0.0.1:8765/health
- AI 호환 상태: http://127.0.0.1:8765/api/health

## 테스트

```bash
python -m unittest discover -s tests -q
```

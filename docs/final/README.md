# Sightline 최종 제출 개발문서 6종

한성대학교 모바일시스템응용프로젝트 7분반 7팀 **멋쟁이토마토**의 최종 제출 개발문서입니다.
제공받은 PDF 원본을 내용 변경 없이 보관하며, 파일명만 링크와 정렬을 위해 통일했습니다.

| 번호 | 문서 |
|---|---|
| 1 | [요구사항 정의서](01-requirements.pdf) |
| 2 | [아키텍처 설계서](02-architecture.pdf) |
| 3 | [API 및 인터페이스 정의서](03-api-interfaces.pdf) |
| 4 | [모델 설계 및 최적화 문서](04-model-optimization.pdf) |
| 5 | [테스트계획서 및 결과보고서](05-test-plan-results.pdf) |
| 6 | [배포및통합가이드](06-deployment-integration.pdf) |

원본 파일명과 SHA-256은 [manifest.json](manifest.json)에 기록했습니다.

## 문서와 소스의 기준

문서 6종은 제출받은 각 문서의 작성 시점과 시험 환경을 기준으로 합니다.
일부 문서는 QCS6490 보드와 단일 FastAPI 서버의 통합 시연 구성을 기술하며,
이 저장소의 main은 Spring Boot API와 별도 FastAPI AI 서비스를 사용하는 분리 구성입니다.
실행 경로와 응답 형식은 각 저장소 README 및 실제 소스를 함께 확인하세요.
PDF에 기록된 보드 시험 결과는 문서 작성 당시의 결과이며 이 태그에서 재시험했다는 의미가 아닙니다.

## 저장소와 제출 기준

- [API와 웹](https://github.com/hs-sightline/api)
- [AI 서비스](https://github.com/hs-sightline/ai)
- [Android 앱](https://github.com/hs-sightline/mobile)
- 제출 브랜치: 세 저장소 모두 `main`
- 제출 태그: 세 저장소 모두 `final-submission-2026-v4`

대용량 기본 모델, 실행 중 생성되는 데이터, 장치 인증정보와 팀 대외비 자료는 이 문서 묶음에 포함하지 않습니다.

# 강의 플랫폼 백엔드

> 평가 과제용 MVP — 강의 등록 + 수강 신청 + 선착순 정원 보장 + 멱등성 처리.

---

## 실행 순서

| 순 | 명령 | 결과 |
|---|------|------|
| 1 | `java -version` | 21 LTS 확인 |
| 2 | `./gradlew build` | 빌드 + Spotless + 전체 테스트 통과 |
| 3 | `./gradlew bootRun` | 8080 포트 기동 (샘플 데이터 자동 로드) |
| 4 | `http://localhost:8080/h2-console` | H2 콘솔 접속 (`jdbc:h2:mem:coursedb`, sa, no password) |
| 5 | `http://localhost:8080/swagger-ui.html` | **Swagger UI 라이브 테스트** (4개 API 즉석 호출) |
| 6 | `./gradlew test` | 단위 + 슬라이스 + 통합 + 동시성 + 멱등성 테스트 전체 |

상세 절차·트러블슈팅·5분 시연 시퀀스 → **[docs/run.md](./docs/run.md)**

> **API 명세의 단일 출처(SoT)는 [docs/api-spec.md](./docs/api-spec.md)** 입니다. Swagger UI는 라이브 테스트 surface로만 제공됩니다 — 시나리오 ID·동시성/멱등성 정책 등 상세는 마크다운 docs를 참조하세요.

---

## docs 폴더 구조

| 파일 | 내용 |
|------|------|
| [prd.md](./docs/prd.md) | 기능·비기능 요구사항, 평가 기준 |
| [architecture.md](./docs/architecture.md) | 시스템 구조·레이어·인증 |
| [concurrency.md](./docs/concurrency.md) | 정원 보장(조건부 UPDATE) + 멱등성 정책 |
| [erd.md](./docs/erd.md) | 데이터 모델·인덱스·제약 |
| [api-spec.md](./docs/api-spec.md) | 4개 API 명세 + 에러 카탈로그 |
| [testing.md](./docs/testing.md) | 테스트 전략 + Gherkin 시나리오 + 매핑 표 |
| [run.md](./docs/run.md) | 실행 절차·시연 시퀀스 |
| [rules/](./docs/rules/) | 문서·코딩·Git 워크플로·리뷰 룰 |

`phases/` 폴더는 구현 단계별 작업 명세 (harness 워크플로우 산출물).

---

## ⚠️ 평가용 한정

본 프로젝트는 평가 과제 MVP이며 운영 환경 사용 금지:

- `X-User-Id` 헤더 간이 인증 (운영은 JWT 등 토큰 기반 필요)
- H2 In-memory DB (재기동 시 데이터 소실)
- `ddl-auto=create-drop` (스키마 자동 생성)
- `data.sql` 자동 로드 (시연 편의용 샘플 데이터)

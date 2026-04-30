# 리뷰 체크리스트

> PRD §10 평가 기준과 본 프로젝트 산출물의 매핑.
> 코드/문서 작업 완료 시 본 체크리스트로 자체 검증한다.

---

## 1. PRD §10 평가 기준 ↔ 산출물 매핑

| PRD 평가 기준 | 충족 위치 |
|--------------|----------|
| 애플리케이션이 정상 실행되는가 | [`run.md`](../run.md) 따라 실행 → API 응답 확인 |
| 모든 요구사항이 구현되었는가 | [`testing.md §13.3`](../testing.md) PRD ↔ 시나리오 매핑 |
| 예외 상황이 충분히 고려되었는가 | [`testing.md §9~12`](../testing.md) Gherkin 시나리오 카탈로그 |
| 설계가 간결하고 효율적인가 | [`architecture.md`](../architecture.md), [`concurrency.md`](../concurrency.md)의 채택안/대안/사유 3단 |
| API 스펙이 명확한가 | [`api-spec.md`](../api-spec.md) — 공통 정책 + 케이스 표 + 시퀀스 다이어그램 |
| 테스트 코드가 작성되어 있는가 | [`testing.md §13.2`](../testing.md) 시나리오 ↔ 테스트 메서드 1:1 매핑 |
| 문서화 수준이 충분한가 | `docs/` 전체, [`CLAUDE.md`](../../CLAUDE.md), `docs/rules/` |
| 추가 기능 구현 (가산점) | [`concurrency.md §3`](../concurrency.md) 멱등성, `idempotency_keys` 테이블 |

---

## 2. 코드 PR 머지 전 체크

- [ ] 빌드·테스트 통과 (`./gradlew build`)
- [ ] Spotless 통과 (`./gradlew spotlessCheck`)
- [ ] 새 기능에 대응하는 시나리오 ID가 [`testing.md`](../testing.md)에 등록됨
- [ ] 시나리오 ID가 PR 본문에 명시됨
- [ ] 신규 에러 코드가 [`api-spec.md §3`](../api-spec.md) 카탈로그에 추가됨 (해당 시)
- [ ] DB 스키마 변경 시 [`erd.md`](../erd.md) 갱신 (해당 시)
- [ ] 동시성/멱등성 영향 변경 시 [`concurrency.md`](../concurrency.md) 검토

---

## 3. 문서 작업 체크

- [ ] [`documentation.md`](./documentation.md) 룰 준수
  - Mermaid 다이어그램
  - 결정 사항 3단 기술 (채택안/대안/사유)
  - 외부 인용 시 출처 링크
- [ ] 단일 출처 원칙 — 정보가 여러 문서에 중복되지 않음
- [ ] cross-reference 링크가 모두 유효함

---

## 4. 평가 시연 사전 검증

- [ ] [`run.md`](../run.md) 절차로 0부터 실행 가능 확인
- [ ] H2 콘솔 접속 확인
- [ ] 4개 API 모두 샘플 요청 응답 확인
  - 회원 가입
  - 강의 등록
  - 강의 목록 조회 (3가지 정렬)
  - 수강 신청 (단건 + 다건 + 멱등키 재요청)
- [ ] 동시성 테스트 1회 실행 — `./gradlew test --tests "*ConcurrencyTest"`
- [ ] 정합성 검증 통과 — `SC-ENROLL-INTEGRITY-01`

---

## 5. 관련 문서

- [문서화 룰](./documentation.md)
- [코딩 컨벤션](./coding.md)
- [Git 워크플로우](./git-workflow.md)
- [PRD §10](../prd.md)

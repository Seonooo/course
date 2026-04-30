# Step 8 — 마무리: README, 샘플 데이터, 시연 검증

## 의존 컨텍스트
- `docs/run.md` §1~9 (전체)
- `docs/rules/review-checklist.md` §4 시연 사전 검증
- `docs/prd.md` §6.5 문서화 요구사항
- 메모리: `평가 과제용 MVP — 운영 시스템 아님`

## 작업

### 1. `README.md` (프로젝트 루트) — 지도형

**원칙**: 평가자가 30초 안에 전체 구조 + 실행 진입점을 파악할 수 있도록 한다. 마케팅·가치 어필 X. **단일 출처 원칙 — 다른 문서 내용을 복제하지 않고 링크**.

#### 구조

```markdown
# 강의 플랫폼 백엔드

> 평가 과제용 MVP — 강의 등록 + 수강 신청 + 선착순 정원 보장 + 멱등성 처리.

---

## 실행 순서

| 순 | 명령 | 결과 |
|---|------|------|
| 1 | `java -version` | 21 LTS 확인 |
| 2 | `./gradlew build` | 빌드 + Spotless + 테스트 통과 |
| 3 | `./gradlew bootRun` | 8080 포트 기동 |
| 4 | `http://localhost:8080/h2-console` | H2 콘솔 접속 |
| 5 | `./gradlew test` | 전체 테스트 (단위·슬라이스·통합·동시성) |

상세 절차·트러블슈팅·5분 시연 시퀀스 → **[docs/run.md](./docs/run.md)**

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
- `X-User-Id` 헤더 간이 인증 (운영은 JWT 필요)
- H2 In-memory DB (재기동 시 데이터 소실)
- `ddl-auto=create-drop` (스키마 자동 생성)
```

→ 위 구조 그대로. 4개 섹션만, 단일 화면에 들어옴.

### 2. 샘플 데이터 — `src/main/resources/data.sql` (선택)

수동 검증/시연용 최소 데이터:

```sql
-- 강사 1명
INSERT INTO users (name, email, phone, password_hash, user_type, created_at)
VALUES ('김강사', 'inst1@example.com', '010-1111-1111',
        '{bcrypt-hash-of-Pass12}', 'INSTRUCTOR', CURRENT_TIMESTAMP);

-- 수강생 1명
INSERT INTO users (name, email, phone, password_hash, user_type, created_at)
VALUES ('이수강', 'stu1@example.com', '010-2222-2222',
        '{bcrypt-hash-of-Pass12}', 'STUDENT', CURRENT_TIMESTAMP);

-- 강의 2개
INSERT INTO courses (title, max_capacity, price, enrollment_count, instructor_id, created_at)
VALUES ('스프링 입문', 10, 50000, 0, 1, CURRENT_TIMESTAMP),
       ('JPA 마스터하기', 20, 80000, 0, 1, CURRENT_TIMESTAMP);
```

> 운영용이 아닌 시연/수동 검증 편의용. `application.yml`에서 `spring.sql.init.mode: always` 설정.

### 3. `run.md` 검증 — 절차 그대로 실행 가능한지

본 step에서 **`run.md` §1~9를 처음부터 끝까지 그대로 실행**해서 모든 단계가 동작하는지 확인.

체크리스트:
- [ ] `java -version` → 21
- [ ] `./gradlew clean build` 통과
- [ ] `./gradlew bootRun` 8080 기동
- [ ] H2 콘솔 접속 (`http://localhost:8080/h2-console`)
- [ ] §5의 모든 cURL 예제 실행 → 명세대로 응답
  - 회원 가입 (강사·수강생)
  - 강의 등록
  - 강의 목록 조회 (recent / popular / rate)
  - 수강 신청 (단건·다건·멱등키 재요청)
- [ ] `./gradlew test` 전체 통과
- [ ] §9의 5분 시연 시퀀스 그대로 동작
- [ ] §8 트러블슈팅 항목 (포트 충돌·JDK 미스매치)이 실제로 발생할 시 가이드대로 해결됨

run.md 본문에 누락·오류 있으면 본 step에서 보완 수정.

### 4. 평가 시연 사전 검증 — `review-checklist.md §4`

- [ ] `run.md` 절차로 0부터 실행 가능
- [ ] 4개 API 모두 샘플 응답 확인
- [ ] 동시성 테스트 1회 실행 통과
- [ ] 정합성 검증 (`SC-ENROLL-INTEGRITY-01`) 통과

### 5. 최종 산출물 트리 검증

다음 파일·폴더가 모두 존재하고 의도대로 작성되었는지 확인:

```
course/
├── README.md                       ← 본 step에서 작성
├── CLAUDE.md
├── .github/pull_request_template.md
├── .claude/commands/harness.md
├── docs/
│   ├── prd.md
│   ├── architecture.md
│   ├── concurrency.md
│   ├── erd.md
│   ├── api-spec.md
│   ├── testing.md
│   ├── run.md
│   └── rules/
│       ├── documentation.md
│       ├── coding.md
│       ├── git-workflow.md
│       └── review-checklist.md
├── phases/
│   ├── index.json
│   └── course-mvp-backend/
│       ├── index.json
│       └── step0.md ~ step8.md
├── scripts/execute.py
├── src/                            ← 구현 (step0~7 결과)
├── build.gradle.kts
├── settings.gradle.kts
└── .gitignore
```

### 6. (선택) cross-reference 검증

```bash
# docs/ 내 dead link 검출 (수동 grep으로 충분)
# 모든 .md 파일에서 ./xxx.md 참조가 실제 존재하는지 확인
```

## AC

```bash
./gradlew clean build
./gradlew spotlessCheck
./gradlew test  # 전체 회귀
```

수동 검증:
- [ ] README.md 최상위에 4섹션 (헤더/실행/구조/주의) 모두 존재
- [ ] data.sql 적용 시 bootRun → 강의 2개 + 회원 2명 자동 로드
- [ ] run.md §9 5분 시연 시퀀스가 그대로 동작
- [ ] review-checklist.md §4 모든 항목 체크 가능

## 검증 절차

1. `./gradlew clean build` — 빌드·Spotless·전체 테스트 통과
2. `./gradlew bootRun` — 기동 확인
3. README.md 시각 검토 — 30초 내 전체 구조 파악 가능 여부
4. run.md §9 5분 시퀀스 그대로 따라 실행
5. (선택) git log — 모든 step의 commit이 일관된 형식인지 확인

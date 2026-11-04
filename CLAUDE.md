# Day's eye 서버 — Claude Code 작업 지침

시각장애인용 DAISY 도서 제작 서비스의 백엔드(Spring Boot) 저장소다. 앱(Flutter)과 웹(React)이 이 서버의 REST API를 호출하고, AI 워커(Python, 별도 저장소)는 DB의 jobs 테이블을 통해 서버와 연결된다.

## 기준 문서 (코드보다 우선)

| 문서 | 내용 | 용도 |
| --- | --- | --- |
| `docs/api/openapi.yaml` | API 명세 (OpenAPI 3.1, 38개 엔드포인트) | **구현의 계약.** 경로, 요청·응답 스키마, 오류 코드, 처리 규칙(description)을 그대로 따른다 |
| `docs/api/ALL_APIS.md` | 같은 명세를 읽기 쉽게 정리한 문서 | 공통 규칙·오류 코드 목록·API별 Memo를 빠르게 볼 때 |
| `docs/erd/days_eye_erd.dbml` | ERD (15개 테이블). 각 테이블 Note에 Flyway에서 추가할 제약이 적혀 있음 | **DB 스키마의 기준.** 컬럼 이름·타입·enum 값을 바꾸지 않는다 |
| `docs/infra/인프라_변경_정리.md` | 운영 환경 (EC2 docker compose, RDS, S3, CloudFront) | 설정 파일·compose 작성 시 참고 |

명세와 코드가 다르면 **코드를 고친다.** 명세를 바꿔야 한다고 판단되면 바꾸지 말고 이유를 적어 사용자에게 묻는다.

## 기술 스택과 고정된 설정

- Java 21, Spring Boot 3.x (SNAPSHOT·M 버전 금지), Gradle(Groovy), 패키징 Jar, 설정은 `application.yml`
- 패키지: `com.dayseye.server`
- 의존성: Spring Web, Validation, Spring Data JPA, MySQL Driver, Flyway, Spring Security, Lombok, springdoc-openapi, JWT(jjwt), AWS SDK v2 (S3), Spring Mail, Testcontainers
- DB: MySQL 8 (로컬은 docker compose, 운영은 RDS). ORM은 JPA지만 **스키마는 Flyway가 만든다.** `ddl-auto`는 `validate`만 허용
- 파일 저장: S3 (로컬은 MinIO, AWS SDK의 endpoint 설정만 다름)
- 프로필: `local`(docker compose MySQL + MinIO, 메일은 로그 출력), `prod`(RDS, S3, Gmail SMTP). 운영 값은 전부 환경변수 `${...}`로 받고 기본값 없음 → 빠지면 시작 실패
- 운영 환경(확정): EC2 1대 + docker compose(api, worker-ocr, worker-proof, worker-daisy), CloudFront 기본 도메인이 HTTPS 진입점(`/api/*` → EC2 80, `/*` → S3 웹 버킷), RDS Single-AZ, S3 2개(서비스 파일·웹), EC2 IAM Role로 S3 접근, SSH는 팀 IP만. 외부 모니터링 서비스 없이 서버 로그 파일(30일 회전)과 `/health` 상태 확인 스크립트 사용. 자세한 내용은 `docs/infra/인프라_변경_정리.md`
- 워커(OCR·교열·DAISY)는 별도 Python 저장소. OCR은 외부 OCR API, 교열은 외부 LLM API를 호출한다. 이 저장소는 서버(Spring)만 다룬다

## 패키지 구조 (도메인별)

```
com.dayseye.server
├── common          공통 응답·오류, 예외 핸들러, 보안(JWT 필터), 설정, 유틸
├── auth            인증 (가입, 로그인, 소셜, 토큰, 계정 복구)
├── user            사용자 (내 정보, 비밀번호)
├── project         프로젝트
├── page            페이지, 사진, 텍스트 버전
├── review          검수 (판정, 정정)
├── production      제작 (검증 완료, 메타데이터, 변환, 승인, 내보내기)
├── job             작업 큐 (등록, 타임아웃 복구 스케줄러)
├── notification    메일 발송
└── admin           관리자
```

각 도메인 안은 `controller / dto / service / domain(entity) / repository`. Controller는 요청 검증과 변환만, 규칙은 Service에, DB 접근은 Repository에.

## 반드시 지킬 규칙 (openapi.yaml 공통 규칙 16개의 요약)

1. 기본 경로 `/api/v1`. 경로는 명세와 글자 단위로 같아야 한다
2. 성공 응답은 감싸지 않고 데이터 그대로. 최상위는 항상 JSON 객체. **응답 필드는 값이 없어도 빼지 않고 null** (Jackson `Include.NON_NULL` 금지), 빈 목록은 `[]`
3. 실패 응답은 `{ code, message, fields: [{field, reason}] }` 하나로 통일. 전역 `@RestControllerAdvice`에서 처리. 오류 코드와 메시지는 `openapi.yaml`의 `x-error-codes` 목록 그대로 (코드에서 enum으로 관리)
4. JSON은 camelCase, id는 숫자(Long), 시각은 ISO-8601 + 시간대(`OffsetDateTime`, 서울 시간대)
5. 인증: `Authorization: Bearer 액세스토큰`(JWT, 30분). 리프레시 토큰은 14일, DB에는 **SHA-256 해시만** 저장, 재발급마다 새로 발급(회전), 로그아웃·비밀번호 변경 시 폐기
6. 권한: NONE / LOGIN(미승인 포함) / PRODUCER / FINAL_REVIEWER / ADMIN. 미승인(approval_status=PENDING)은 `GET /users/me`, `PUT /users/me/password`, `POST /auth/logout`만 가능, 그 외 403 `NOT_APPROVED`. 권한 검사는 항상 서버에서
7. 비밀번호는 BCrypt. 로그인 5회 연속 실패 시 10분 잠금(423). 비밀번호·토큰·코드 원문은 로그에 남기지 않음
8. 상태(프로젝트·페이지·작업)는 정해진 순서로만 바뀐다. 수정 API로는 못 바꾸고 단계 API로만. 상태 전이 표는 `docs/api/ALL_APIS.md`와 ERD Note 참고
9. 동시 수정: `baseVersion`이 최신이 아니면 409 `VERSION_CONFLICT` + 최신본
10. 삭제는 실제 삭제가 아니라 `projects.deleted_at` 기록(삭제 표시). 삭제된 프로젝트와 하위는 모든 API에서 404
11. 파일은 S3에만, DB에는 키만. S3 키 규칙은 ERD 상단 Note. 이미지 응답은 5분 presigned URL
12. 작업 등록은 **원인이 된 저장과 같은 트랜잭션**에서 (`jobs` INSERT). 워커용 API는 없다 (워커는 DB 직접 접근)
13. 로그는 요청마다 요청 ID(MDC)를 붙인 JSON 형식

## DB 규칙 (Flyway `V1__init.sql`)

- `docs/erd/days_eye_erd.dbml`의 테이블·컬럼·enum을 그대로. enum은 MySQL ENUM이 아니라 `VARCHAR(30)` + 코드 enum
- ERD Note에 적힌 추가 제약을 **반드시** 포함:
  - `page_images` UNIQUE(id, page_id) + 복합 외래키: `pages(current_image_id, id)`, `page_texts(image_id, page_id)`, `jobs(image_id, page_id)` → `page_images(id, page_id)`
  - `jobs.active_key` 생성 컬럼 + UNIQUE (중복 등록 방지), CHECK(OCR/PROOFREAD는 page_id·image_id 필수, METADATA/HWP_EXPORT는 둘 다 null)
  - `metadata_versions` UNIQUE(id, project_id) + `book_files(metadata_version_id, project_id)` 복합 외래키
- 첫 ADMIN 계정은 `V2__seed_admin.sql`로 삽입 (비밀번호는 환경변수로 받은 BCrypt 해시)
- API용·워커용 DB 계정 분리는 운영 단계 작업 (로컬은 root로 충분)

## 작업 순서 (한 번에 한 단계씩, 각 단계 끝에 실행·확인)

| 단계 | 내용 | 완료 기준 |
| --- | --- | --- |
| 1 | 프로젝트 골격 + 로컬 환경 | `docker compose up -d` 후 `./gradlew bootRun`으로 `GET /api/v1/health` 200. Flyway V1 적용되어 15개 테이블 생성 |
| 2 | 공통 모듈 | 오류 응답 형식·예외 핸들러·오류 코드 enum, JWT 발급·검증 필터, 권한(승인) 게이트, 요청 ID 로깅, springdoc(`/swagger-ui.html`), S3 클라이언트(MinIO), 메일 발송 인터페이스(local=로그) |
| 3 | 인증·사용자 API 11개 | Swagger에서 가입 → 로그인 → 내 정보 → 토큰 갱신 → 로그아웃이 명세대로. 잠금·중복·코드 만료 오류 코드 확인 |
| 4 | 프로젝트 API 6개 | 생성 → 목록(검색·정렬·진행률) → 상세 → 수정(status 보내면 400) → 삭제(삭제 표시) → 표지 업로드(MinIO) |
| 5 | 페이지·검수 API 7개 + 작업 큐 | 업로드 시 pages·page_images·jobs가 한 트랜잭션, 같은 순번 409, 타임아웃 복구 스케줄러, 임시 워커 스크립트로 한 바퀴 |
| 6 | 제작·관리자 API 13개 | 검증 완료 조건 검사, 메타데이터 버전, 승인·내보내기, 가입 승인, 작업 재처리 |

지금 범위는 **1~4단계**다. 5단계부터는 사용자가 따로 지시할 때 시작한다.

## 각 단계에서 하는 검증

- 단위 테스트: 상태 전이, 권한 게이트, 토큰 회전, 작업 등록 규칙 (JUnit 5)
- 통합 테스트: Testcontainers(MySQL)로 API 호출 → DB 확인. 최소한 "가입→로그인→프로젝트 생성" 한 흐름
- 명세 대조: 구현한 엔드포인트의 경로·상태 코드·응답 필드가 `openapi.yaml`과 같은지 springdoc 출력(`/v3/api-docs`)과 비교. 다르면 코드를 고친다
- 명세 검사 도구: `npm install && npm run api:check` (명세 자체의 일관성 검사. 코드가 아니라 문서 검사). Python 의존성(pyyaml)은 `.venv`에 설치하고 `source .venv/bin/activate` 후 실행

## 운영 환경에서만 켜지는 것 (prod 프로필)

- CloudFront Origin 사용자 지정 헤더 검증 필터: 헤더 값이 환경변수와 다르면 403 (local에서는 비활성)
- 서비스별 로그는 docker json-file 드라이버 + 회전 설정(compose에 logging 옵션), 상태 확인은 서버 cron이 `/health`를 1분마다 호출해 3회 연속 실패 시 메일
- `docker-compose.prod.yml`: RDS·S3·SMTP 값은 환경변수, 컨테이너 `restart: always`

## 하지 말 것

- 명세에 없는 엔드포인트·필드를 임의로 추가하지 않는다 (필요하면 먼저 묻는다)
- `ddl-auto=update`, Lombok `@Data`를 엔티티에 쓰기, 컨트롤러에서 Repository 직접 호출, 비밀값 하드코딩, `.env`·키 파일 커밋
- 한 단계의 완료 기준을 확인하기 전에 다음 단계로 넘어가지 않는다

## 커밋 규칙

- 커밋은 중요 기능 단위로 조금 크게 묶어 작업하면서 쌓아 간다. 단계 끝에 한 번에 몰아서 올리지 않는다. 메시지는 `feat(auth): 로그인·토큰 재발급 API` 형식 (한글 설명 가능)
- `main`·`develop`에 직접 커밋하지 않는다. `develop`에서 `feature/<단계>` 브랜치를 만들고 → `develop`으로 PR
- `develop` → `main`은 마일스톤(배포) 시점에 PR로만
- PR은 사용자가 직접 만든다. 브랜치를 push한 뒤 PR 제목·본문만 추천한다
- 커밋 메시지·PR 본문에 AI 도구 이름(Co-Authored-By 등)을 넣지 않는다

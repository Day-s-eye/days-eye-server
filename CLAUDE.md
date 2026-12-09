# Day's eye 서버 — Claude Code 작업 지침

시각장애인용 DAISY 도서 제작 서비스의 백엔드(Spring Boot) 저장소다. 앱(Flutter)과 웹(React)이 이 서버의 REST API를 호출하고, AI 워커(Python, 별도 저장소)는 DB의 jobs 테이블을 통해 서버와 연결된다.

## 기준 문서 (코드보다 우선)

| 문서 | 내용 | 용도 |
| --- | --- | --- |
| `docs/api/openapi.yaml` | API 명세 (OpenAPI 3.1, 58개 엔드포인트) | **구현의 계약.** 경로, 요청·응답 스키마, 오류 코드, 처리 규칙(description)을 그대로 따른다 |
| `docs/api/endpoints.yaml` | API별 권한·사용처(앱/웹)·요구사항 매핑 | Notion 표의 원본 |
| `docs/api/ALL_APIS.md` | 같은 명세를 읽기 쉽게 정리한 문서 (자동 생성) | 공통 규칙·오류 코드 목록·API별 Memo를 빠르게 볼 때 |
| `docs/erd/days_eye_erd.dbml` | ERD (17개 테이블). 각 테이블 Note에 Flyway에서 추가할 제약이 적혀 있음 | **DB 스키마의 기준.** 컬럼 이름·타입·enum 값을 바꾸지 않는다 |
| `docs/infra/인프라_변경_정리.md` | 운영 환경 (EC2 docker compose, RDS, S3, CloudFront) | 설정 파일·compose 작성 시 참고 |
| `docs/infra/배포_가이드.md`, `deploy/` | AWS 콘솔에서 만드는 순서·설정값, EC2 설치·배포·되돌리기·상태 확인 스크립트 | 운영 설정(.env 이름, CloudFront 헤더 등)을 바꾸면 가이드도 같이 고친다 |
| `docs/review/` | 명세 검수 보고서와 처리 현황 | 5단계 이후에 정할 항목. 해당 단계 시작 전에 다시 본다 |
| `docs/api/도서_검색_설계.md` | 국립중앙도서관 Open API·LLM(인하대 BAZE 게이트웨이) 도서 검색 설계 (`/catalog/...`) | **설계만.** 키를 받은 뒤 명세에 넣고 구현. LLM은 서버·워커 모두 이 게이트웨이를 쓴다 |
| `docs/api/변경_안내_2026-11-27.md` | 여러 권·회원 탈퇴·역할 변경 안내 (앱·웹·워커 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-01.md` | 설정 화면 API(이름 수정·역할 변경) 안내 (웹 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-02.md` | 사진 잘라내기·이동·삭제, 책 프로젝트 이동, 도서 검색 안내 (앱·웹·AI 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-02_업로드_재전송.md` | 업로드 재전송 식별(clientRef) 안내 (앱 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-02_승인해제_재촬영취소.md` | 승인 해제 API, 재촬영 요청 되돌리기, 삽화 생략 `value` 안내 (웹 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-02_낱말_신뢰도.md` | 쪽 상세의 OCR 낱말 신뢰도(wordConfidences)와 웹 표시 기준 (웹·AI 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-03_구글_애플_로그인.md` | 구글·애플 로그인, Android 애플 결과 전달, 소셜 계정 탈퇴 안내 (앱·웹 공유용) | 손으로 쓴 공유 문서 |
| `docs/api/변경_안내_2026-12-09.md` | 웹 요청(server-handoff) 대응: 쪽별 구조 확인, 블록 종류 추가, 구조 checks, 교열 marks, 완료 후 다시 열기, 표지 삭제 (웹·AI 공유용) | 손으로 쓴 공유 문서 |
| `docs/worker/작업_큐_계약.md` | 서버 ↔ AI 워커 작업 큐 규칙 (선점·하트비트·완료·실패 보고 SQL, 결과 형식) | AI 팀에 공유. 작업 큐 코드를 바꾸면 같이 고친다 |

명세와 코드가 다르면 **코드를 고친다.** 명세를 바꿔야 한다고 판단되면 바꾸지 말고 이유를 적어 사용자에게 묻는다.
상세설계서(PDF, 저장소 밖)와 저장소 문서가 다르면 **저장소 문서가 최신**이다 (2026-11-04 팀 합의, 차이 목록은 인프라 문서 6절).

### 명세 관리 (원본은 저장소, Notion·ERDCloud는 보기용 사본)

- 원본: `openapi.yaml`, `endpoints.yaml`, `days_eye_erd.dbml`, Flyway 마이그레이션. 여기만 고친다
- 생성물 (손으로 고치지 않고 명령으로 다시 만들어 함께 커밋):
  - `npm run api:notion` → `docs/api/notion/` (Notion용 API별 md·CSV) + `docs/api/ALL_APIS.md`
  - `npm run erd:sql` → `docs/erd/days_eye_erd_erdcloud.sql` (ERDCloud 가져오기용)
- 명세를 바꾸면: 원본 수정 → `npm run api:check` 통과 → 생성물 다시 만들기 → 같은 PR에 커밋. Notion·ERDCloud 반영은 사용자가 머지 후에 한다
- Notion 비교: Notion을 "Markdown & CSV, 하위 페이지 포함"으로 내보내 `api_notion/`(커밋 금지)에 풀고 `npm run api:notion-diff`. Notion에만 있는 내용이 나오면 원본으로 옮길지 사용자에게 묻는다

## 기술 스택과 고정된 설정

- Java 21, Spring Boot 4.1.x (현재 4.1.2, SNAPSHOT·M·RC 금지. 3.5는 2026-06-30에 무료 지원 종료라 쓰지 않음), Gradle(Groovy), 패키징 Jar, 설정은 `application.yml`
- 패키지: `com.dayseye.server`
- 의존성: Spring Web, Validation, Spring Data JPA, MySQL Driver, Flyway, Spring Security, Lombok, springdoc-openapi, JWT(jjwt), AWS SDK v2 (S3), Spring Mail, Testcontainers
- DB: MySQL 8.4 LTS (로컬은 docker compose `mysql:8.4`, 운영은 RDS MySQL 8.4. 8.0은 RDS 표준 지원이 2026-07-31에 끝나 추가 요금). ORM은 JPA지만 **스키마는 Flyway가 만든다.** `ddl-auto`는 `validate`만 허용
- 파일 저장: S3 (로컬은 RustFS, AWS SDK의 endpoint 설정만 다름). 공식 MinIO 이미지 배포가 중단되어 2026-11-04에 RustFS로 결정, docker compose에는 2단계(S3 클라이언트)에서 추가. 버킷은 AWS CLI 컨테이너로 만들고 path-style 주소를 쓴다
- 프로필: `local`(docker compose MySQL + RustFS, 메일은 로그 출력), `prod`(RDS, S3, Gmail SMTP). 운영 값은 전부 환경변수 `${...}`로 받고 기본값 없음 → 빠지면 시작 실패. 운영 EC2에서는 `.env` 파일(권한 600, git 제외)로 넣는다 (SSM 사용 안 함)
- 운영 환경(확정): EC2 1대 + docker compose(api, worker-ocr, worker-proof, worker-daisy), CloudFront 기본 도메인이 HTTPS 진입점(`/api/*` → EC2 80, `/*` → S3 웹 버킷), RDS Single-AZ, S3 2개(서비스 파일·웹), EC2 IAM Role로 S3 접근, SSH는 팀 IP만. 외부 모니터링 서비스 없이 서버 로그 파일(30일 회전)과 `/health` 상태 확인 스크립트 사용. 자세한 내용은 `docs/infra/인프라_변경_정리.md`
- 워커(OCR·교열·DAISY)는 별도 Python 저장소. OCR은 외부 OCR API, 교열은 외부 LLM API를 호출한다. 이 저장소는 서버(Spring)만 다룬다

## 패키지 구조 (도메인별)

```
com.dayseye.server
├── common          공통 응답·오류, 예외 핸들러, 보안(JWT 필터), 설정, 유틸
├── auth            인증 (가입, 로그인, 토큰, 계정 복구, 구글·애플 로그인)
├── user            사용자 (내 정보, 비밀번호)
├── project         프로젝트 (여러 권의 묶음)
├── book            책 (도서 정보·진행 상태, 책 단위 공통 확인 BookAccess)
├── catalog         도서 검색 (국립중앙도서관 Open API, DB 저장 없음)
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
4. JSON은 camelCase, id는 숫자(Long), 시각은 ISO-8601 + 시간대(`OffsetDateTime`, 서울 시간대로 응답). **DB에는 UTC로 저장** (JDBC 연결 시간대 UTC, 서버 JVM도 UTC: `main()`·bootRun·test). 엔티티 시각은 UTC `LocalDateTime`(`UtcTime.now(clock)`), 응답에서만 `UtcTime.toSeoul()`
5. 인증: `Authorization: Bearer 액세스토큰`(JWT, 30분). 리프레시 토큰은 14일, DB에는 **SHA-256 해시만** 저장, 재발급마다 새로 발급(회전), 로그아웃·비밀번호 변경·재설정·가입 반려 시 폐기
6. 권한: NONE / LOGIN(미승인 포함) / PRODUCER(기관 담당자) / ADMIN(데이즈아이 운영자). 역할은 2개 (2026-11-24 관장 FINAL_REVIEWER를 제작 담당자에 합침). 미승인(approval_status=PENDING)은 `GET /users/me`, `DELETE /users/me`(탈퇴), `PUT /users/me/password`, `POST /auth/logout`만 가능, 그 외 403 `NOT_APPROVED`. 반려(REJECTED)는 인증이 필요한 모든 API에서 403 `ACCOUNT_REJECTED`. 탈퇴한 사용자의 남은 액세스 토큰은 401 `UNAUTHORIZED`. 승인 상태·역할은 JWT에 넣지 않고 요청마다 DB에서 읽는다. 권한 검사는 항상 서버에서
7. 비밀번호는 BCrypt. 로그인·비밀번호 변경에서 비밀번호를 5회 연속 틀리면 10분 잠금(5번째 응답부터 423). 비밀번호·토큰·코드 원문은 로그에 남기지 않음
8. 상태(프로젝트·페이지·작업)는 정해진 순서로만 바뀐다. 수정 API로는 못 바꾸고 단계 API로만. 아래 "상태 전이" 절 참고
9. 동시 수정: `baseVersion`이 최신이 아니면 409 `VERSION_CONFLICT` + 최신본
10. 삭제는 실제 삭제가 아니라 `projects.deleted_at`·`books.deleted_at` 기록(삭제 표시). 삭제된 프로젝트·책과 하위는 모든 API에서 404
11. 파일은 S3에만, DB에는 키만. S3 키 규칙은 ERD 상단 Note. 이미지 응답은 5분 presigned URL
12. 작업 등록은 **원인이 된 저장과 같은 트랜잭션**에서 (`jobs` INSERT). 워커용 API는 없다 (워커는 DB 직접 접근)
13. 로그는 요청마다 요청 ID(MDC)를 붙인 JSON 형식

## 상태 전이 (각 API description과 ERD Note에서 모은 것. 워커·스케줄러 부분은 2026-11-18 확정, 워커 규칙은 `docs/worker/작업_큐_계약.md`)

책 (`books.status`, 2026-11-27부터 프로젝트가 아니라 책마다. 프로젝트에는 상태가 없음)

| 현재 | 다음 | 누가 | 언제 |
| --- | --- | --- | --- |
| (추가) | CAPTURING | API createBook | 프로젝트 주인이 책 추가 |
| CAPTURING | METADATA_RUNNING | API completeVerification | 검증 완료 조건 통과, METADATA 작업 등록 (같은 트랜잭션) |
| METADATA_RUNNING | METADATA_REVIEW | 워커 | 메타데이터 생성 성공 |
| METADATA_RUNNING | (그대로) | - | 메타데이터 실패. 관리자가 retryJob으로 재처리 |
| METADATA_REVIEW | CONVERTING | API buildBook | HWP_EXPORT 작업 등록 (같은 트랜잭션) |
| CONVERTING | FINAL_REVIEW | 워커 | 변환 성공, 완성 파일 저장 |
| CONVERTING | METADATA_REVIEW | 스케줄러 | 변환 작업 FAILED 확정. 제작 담당자가 buildBook으로 재시도 |
| FINAL_REVIEW | COMPLETED | API approveBook (주인) | 확인한 파일 버전이 최신일 때 |
| FINAL_REVIEW | METADATA_REVIEW | API returnToReview (주인) | 최종 확인 중 고칠 곳 발견. 본문 없음, 메일 없음 |
| COMPLETED | METADATA_REVIEW | API reopenBook (주인) | 완료 후 고칠 곳 발견 (2026-12-09). 이유는 로그, 메일 없음. 예전 파일·승인 기록 보존 |

페이지 (`pages.status`)

| 현재 | 다음 | 누가 | 언제 |
| --- | --- | --- | --- |
| (업로드) | UPLOADED | API uploadPage | 사진 v1 저장, OCR 작업 등록 (같은 트랜잭션) |
| UPLOADED | OCR_DONE | 워커 | OCR 성공, 교열 작업 등록 |
| OCR_DONE | PROOF_DONE | 워커 | 교열 성공 |
| OCR_DONE | PROOF_DONE | 스케줄러 | 교열 작업 FAILED 확정 시 OCR 결과를 넘기고 proof_skipped=true (메일 없음) |
| PROOF_DONE, VERIFIED, RETAKE_REQUESTED | VERIFIED / RETAKE_REQUESTED / CORRECTION_PENDING | API reviewPage | 판정 O / X_PHOTO / X_TEXT (VERIFIED는 판정 변경, RETAKE_REQUESTED는 재촬영 요청 되돌리기) |
| CORRECTION_PENDING | PROOF_DONE | API correctPageText | HUMAN 텍스트 저장 (PROOF_DONE에서 정정하면 상태 그대로) |
| 모든 상태 | UPLOADED | API replacePageImage | 재촬영. 진행 중 작업 CANCELED, 판정 초기화, OCR 재등록 |

작업 (`jobs.status`)

| 현재 | 다음 | 누가 | 언제 |
| --- | --- | --- | --- |
| (등록) | PENDING | API (원인 저장과 같은 트랜잭션) | 업로드·재촬영·검증 완료·변환 요청 |
| PENDING | RUNNING | 워커 | 선점 (attempts+1, job_attempts 1행) |
| RUNNING | DONE | 워커 | 완료 보고 (아직 자기 작업일 때만) |
| RUNNING | PENDING | 워커 / 스케줄러 | 실패 보고(available_at 뒤로) / 하트비트 끊김 복구 |
| PENDING | FAILED | 스케줄러 | attempts >= max_attempts. 후처리(교열 건너뜀, 변환 실패는 프로젝트 복귀, 페이지 updated_at 갱신, 프로젝트별 실패 메일 1통) |
| PENDING, RUNNING | CANCELED | API deleteProject, replacePageImage | 열린 job_attempts도 CANCELED로 닫음 |
| FAILED | PENDING | API retryJob (관리자) | 대상이 아직 그 작업을 기다릴 때, attempts 0으로 |

## 확정된 구현 결정 (2026-11-04, 명세에도 반영)

- 동시성: 같은 아이디·이메일 동시 가입은 DB 중복 제약 오류를 409로 변환. 로그인 실패 횟수·인증 코드 시도 횟수는 DB에서 직접 +1(또는 행 잠금). 리프레시 토큰 폐기·인증 코드 사용·가입 승인/반려는 조건부 UPDATE로 영향받은 행이 1개일 때만 성공. 단계 API는 프로젝트 → 책 행 잠금 + `jobs.active_key` UNIQUE로 중복 등록 차단. 프로젝트·책 PATCH는 나중 요청이 이김(명세에 baseVersion 없음)
- 메일: `notification_logs`에 받는 사람마다 1행, 트랜잭션 커밋 후 비동기 발송, 실패하면 바로 최대 3회 재시도 후 SENT/FAILED. 재시도 스케줄러 없음. 가입 승인 요청은 승인된 ADMIN 전원에게
- 인증 코드: 틀린 입력 5회까지 `CODE_MISMATCH`, 그 뒤로는 맞아도 `CODE_ATTEMPTS_EXCEEDED`. 코드 없음·이미 사용은 `CODE_MISMATCH`, 10분 지나면 `CODE_EXPIRED`. 비밀번호 재설정의 새 비밀번호 규칙은 입력 검증에서 먼저 확인(코드 시도 횟수를 세지 않음)
- 이메일은 앞뒤 공백을 지우고 소문자로 저장·비교
- 모르는 필드 거부(400 `INVALID_INPUT`)는 명세에 `additionalProperties: false`인 요청만. PATCH는 "안 보냄"과 "null"을 구분
- 정의되지 않은 경로·메서드(405 포함)는 404 `NOT_FOUND`
- `currentJob`: 가장 최근 책 단위 작업이 PENDING·RUNNING·FAILED면 보여 주고 DONE이면 null
- CORS는 local 프로필에서만 연다 (운영은 CloudFront로 같은 주소). 허용 주소는 `app.cors.allowed-origins` (기본 localhost:5173, 3000)
- 첫 관리자 계정의 아이디·이메일·비밀번호 해시는 모두 환경변수
- 소셜 로그인(`socialLogin`, `socialSignup`)은 1차 구현에서 보류했다가 2026-12-03에 구현 (아래 절). `NO_LOCAL_ACCOUNT` 검사는 그대로
- 잠금 순서: 프로젝트 아래(책·페이지·작업·메타데이터 등)를 바꾸는 모든 API는 먼저 `SELECT … FROM projects WHERE id=? AND deleted_at IS NULL FOR UPDATE`. 잠금 순서는 projects → books → pages → jobs로 고정 (FOR SHARE로 시작하지 않는다). 워커·복구 스케줄러는 projects를 잠그지 않고 books → jobs, pages → jobs
- 요청 제한: 비로그인 인증 API(signup, login, email-codes, find-id, reset-password)는 같은 IP 분당 20회(API마다 따로 셈, 서버 메모리, 설정값 `app.rate-limit`). 본문을 읽기 전에 세므로 입력이 틀린 요청도 포함. 인증 코드는 같은 이메일 최근 24시간 10회. IP는 `X-Forwarded-For`의 마지막 값(CloudFront가 붙인 값)
- 비밀번호는 ASCII 33~126만 허용 (BCrypt 72바이트 한계). 로그인·현재 비밀번호 확인에서 규칙 밖 입력은 BCrypt를 돌리지 않고 불일치로 처리. 없는 아이디도 더미 BCrypt 비교를 한 번 돌린다
- 기관 범위: 1차는 단일 기관 전제 (관리자는 전체 프로젝트, 제작 담당자는 자기 프로젝트만)
- 작업 재처리(retryJob): attempts는 그대로, `max_attempts = attempts + 3` (0으로 초기화하면 job_attempts 중복으로 큐가 멈춤)
- Swagger: `/api/swagger-ui.html`, `/api/v3/api-docs` (운영에서도 CloudFront `/api/*`로 접근)

## 확정된 구현 결정 (2026-11-18, 5단계 시작 시)

- 워커 완료 보고: 선점 때 attempts+1이 시도 번호. 하트비트·완료·실패 보고는 `status='RUNNING' AND worker_id=? AND attempts=시도 번호`일 때만 반영(늦게 온 보고는 버림). 결과 저장·상태 변경·다음 작업 등록·DONE은 한 트랜잭션, 잠금은 pages → jobs. 워커는 FAILED로 바꾸지 않고 스케줄러가 확정한다. 전문은 `docs/worker/작업_큐_계약.md`
- 변환 완료(BUILD_DONE) 메일: 워커가 완료 트랜잭션에서 `notification_logs`에 PENDING 행만 남기고 서버가 주기적으로 가져가 보낸다(6단계). 작업 실패(JOB_FAILED) 메일은 서버 스케줄러가 보내며 받는 사람은 프로젝트 주인 + 승인된 관리자, 스케줄러 한 번에 프로젝트당 1통
- 글자가 없는 쪽(그림·빈 면)은 빈 텍스트 허용 (정정 content minLength 0)
- 삭제된 프로젝트의 작업은 재처리 불가(404), 관리자 통계에서 제외 (6단계)
- 폴링(updatedSince)은 serverTime을 DB 시각으로 주고 10초 겹쳐서 돌려준다 (커밋이 늦게 끝난 변경을 놓치지 않게)
- 썸네일은 서버가 만든다 (jpg, 긴 변 480px). 머리에서 크기만 먼저 읽어 1억 화소 초과는 400, 줄여 가며 읽어 메모리를 적게 쓴다. 원본 키는 올린 형식의 확장자(`original.jpg|png`)

## 확정된 구현 결정 (2026-11-24, 역할 단순화)

- 역할은 PRODUCER(기관 담당자)와 ADMIN(데이즈아이 운영자) 2개. 점자도서관에서 데이지 도서를 만드는 사람이 보통 1~2명이라 기관 담당자 한 명이 입력·검수·초안 생성·최종 승인을 모두 맡는다. 사람별 업무 배정은 이후 과제
- 기존 FINAL_REVIEWER 계정은 `V3__merge_final_reviewer_into_producer.sql`에서 PRODUCER로 바꿈. 가입 승인에서 FINAL_REVIEWER를 보내면 400
- 최종 승인(final-approve)·되돌리기(return)는 프로젝트 주인만. 되돌리기는 요청 본문 없음·메일 없음 (자기 자신에게 보낼 필요가 없음). `notification_type`의 REVIEW_REQUEST는 지금 쓰지 않지만 enum 값은 남겨 둠
- 보기 권한(상세·페이지·메타데이터·내보내기)은 주인 + 관리자. 제작 담당자끼리는 서로의 프로젝트를 보지도 이어서 작업하지도 않는다 (사람마다 자기 책만 맡음, 사용자 확인)
- 한 프로젝트에 여러 도서를 담는 구조와 회원 탈퇴는 2026-11-27에 구현 (아래 절)

## 확정된 구현 결정 (2026-11-27, 한 프로젝트에 여러 권·회원 탈퇴)

- 프로젝트 = 여러 권의 묶음(이름·주인·삭제만). 촬영·검수·메타데이터·변환·최종 승인·내보내기와 상태는 책(`books`)마다. 주인은 프로젝트 주인 하나 (책에는 따로 없음)
- API: `/projects`(목록·생성·상세·이름 수정·삭제), `/projects/{projectId}/books`(추가·목록), `/books/{bookId}`(상세·수정·삭제·표지), 페이지·제작 API는 `/books/{bookId}/...`. 페이지 하나는 그대로 `/pages/{pageId}`
- 프로젝트 삭제는 안의 책 전부(완료된 책이 있으면 관리자만), 책 삭제는 그 책만(완료된 책은 관리자만). 둘 다 대기·진행 중 작업 취소
- `V4__books_and_withdrawal.sql`: 기존 프로젝트마다 같은 id의 책 1권을 만들어 옮기고, pages·jobs·metadata_versions·book_files·notification_logs는 값 그대로 컬럼 이름만 `book_id`로. 새 S3 키는 `books/{bookId}/...` (예전 파일은 DB에 저장된 `projects/...` 키 그대로)
- 작업 실패 메일은 책당 1통. 관리자 작업 목록에 `bookId`·`bookTitle`, 통계는 `booksByStatus`
- 회원 탈퇴 `DELETE /users/me`: 비밀번호로 본인 확인(로그인 실패와 합산). 진행 중인 책은 삭제 표시·작업 취소, 완료된 책은 남김(관리자가 계속 봄), 남은 책이 없는 프로젝트는 삭제 표시. 계정은 행을 남기고 익명화(이름 '탈퇴한 사용자', 이메일 `withdrawn-{id}@deleted.invalid`, 소속 null, `withdrawn_at`), 로그인 수단·소셜 연결·인증 코드 기록 삭제, 리프레시 토큰 폐기, 메일 기록 주소 익명화(보내지 않은 메일은 FAILED). 같은 아이디·이메일로 바로 다시 가입 가능. 승인된 관리자가 본인뿐이면 409 `LAST_ADMIN`. 탈퇴한 사용자는 관리자 목록·통계·메일 받는 사람에서 빠지고 승인·반려도 404
- AI 워커 계약이 바뀜 (`docs/worker/작업_큐_계약.md` 맨 위): `book_id`, `books → jobs` 잠금, `UPDATE books SET status`, S3 `books/...`. 배포 전에 AI 팀에 공유

## 확정된 구현 결정 (2026-12-01, 웹 설정 화면)

- 추가: `PATCH /users/me`(이름만, 앞뒤 공백 제거, 승인된 사용자만), `PUT /admin/users/{userId}/role`(관리자 지정·해제), `GET /admin/users?role=`. 비밀번호 변경은 기존 API를 웹에서도 사용
- 역할 변경: 승인된 사용자만(아니면 409 INVALID_STATE, 없거나 탈퇴 404). 승인된 관리자 행을 id 순으로 잠근 뒤 대상 행 잠금(탈퇴와 같은 순서). 마지막 관리자를 내리면 409 LAST_ADMIN(메시지를 탈퇴·역할 변경 공용으로 바꿈). 완료되지 않은 책이 있는 제작 담당자는 관리자로 못 올림(주인 전용 작업이 멈추므로). 메일 없음, 다음 요청부터 적용
- 웹 설정 화면의 알림 끄기·재촬영 알림·승인 규칙·내려받기 설정·소셜 연결은 서버에 만들지 않고 웹에서 숨김 (사용자 결정). 알림 설정이 필요해지면 그때 DB 변경과 함께

## 확정된 구현 결정 (2026-12-02, 사진 편집·책 이동·도서 검색)

- 앱 사진 상세의 "잘라내기"는 새 API 없이 앱이 자른 사진을 재촬영 API(`PUT /pages/{pageId}/image`)로 보낸다 (사진 v+1, 원본·이전 텍스트는 이력, OCR 다시). 자르기와 재촬영을 서버에서 구분하지 않는다
- 사진 이동 `POST /pages/{pageId}/move {targetBookId}`: 주인만, 두 책 모두 CAPTURING. 받을 책 맨 뒤 순번(최대+1)으로, 원래 책 뒤 순번은 당김. 상태·판정·이력은 따라가고 S3 파일은 그대로(키에 예전 책 id가 남음). 대기·진행 중 작업은 취소 후 받을 책으로 같은 내용 재등록, 끝난 작업 기록도 받을 책으로(`jobs.book_id` 변경). 잠금: 두 책의 프로젝트 id 순 → 책 id 순 → 페이지 → 작업
- 사진 삭제 `DELETE /pages/{pageId}`: 주인만, CAPTURING. **실제 삭제** (페이지·모든 버전 사진·텍스트·작업·시도 이력. 프로젝트·책의 삭제 표시 규칙과 다름: 촬영 단계의 잘못 찍은 사진이라 이력 불필요). 뒤 순번 당김, S3 파일은 커밋 후 삭제
- 순번 당기기는 `UPDATE … ORDER BY seq`(UNIQUE(book_id, seq) 충돌 방지). 이동·삭제 뒤 변경분 폴링(updatedSince)에는 빠진 페이지가 안 나오므로 앱·웹은 전체 목록을 다시 부른다. 앱은 업로드 대기열이 빈 책에서만 이동·삭제
- 책 이동 `POST /projects/{projectId}/books/move {bookIds}`: 주인만(받을 프로젝트·옮길 책 모두), 진행 상태 무관, 전부 또는 하나도 안 옮김, 이미 거기 있는 책은 그대로. 잠금: 관련 프로젝트 id 순 → 책 id 순
- 책·페이지가 다른 곳으로 옮겨질 수 있으므로 `BookAccess.lock`·`PageAccess`는 잠근 뒤 소속이 바뀌었으면 409 INVALID_STATE
- 워커 계약 변경: 완료 보고 때 페이지 행이 없으면(삭제) 버리고, 책 id는 잠근 `pages.book_id`에서 읽는다 (`docs/worker/작업_큐_계약.md` 맨 위). AI 팀에 공유
- 도서 검색 `/catalog/books`, `/catalog/books/{isbn}`, `/catalog/alternatives` (승인된 사용자, `docs/api/도서_검색_설계.md`). 국립중앙도서관 키 하나로 ISBN 서지정보·자료검색 둘 다 동작 확인. 키 `NL_API_KEY`는 예외로 비어 있어도 서버가 뜨고 도서 검색만 503 CATALOG_NOT_CONFIGURED. 외부 오류 502, 시간 초과(5초) 504. 표지·상세 주소는 https로, 검색 강조 태그·"저자 :" 제거. ISBN 상세는 서버 메모리 24시간 캐시. LLM 검색(`ai-search`)은 BAZE 키를 받은 뒤
- 출판 연도는 저장한다 (사용자 결정): `V5__books_publish_year.sql`로 `books.publish_year INT NULL`. 책 추가·수정 요청과 책 목록·상세 응답에 `publishYear`(1000~2100, PATCH는 null로 지움). 앱·웹은 도서 검색 결과의 `publishYear`를 폼에 채우고 사람이 확인해 저장
- 업로드 재전송 식별 `clientRef` (앱 요청): 업로드·재촬영 multipart에 선택 값 `clientRef`(앱이 만든 UUID 권장, `^[A-Za-z0-9_-]{8,64}$`). `V6`로 `page_images.client_ref` + UNIQUE(uploaded_by, client_ref). 같은 사람이 같은 값으로 다시 보내면 새로 저장하지 않고 200 + 지금 페이지 (순번·단계 검사도 건너뜀, 처음 결과를 그대로). 다른 책·페이지에 쓴 값이면 409 INVALID_STATE(fields clientRef). 페이지 목록·상세·SEQ_DUPLICATE latest에 `clientRef`를 줘서 사진을 다시 안 보내고 확인 가능. 이름이 `…Id`면 명세 규칙(숫자 id)에 걸려 `clientRef`로 함
- 테스트: 국립중앙도서관은 `FakeNationalLibrary`(JDK HTTP 서버, 테스트 시작마다 `reset()`), 실제 키·네트워크 없이

## 확정된 구현 결정 (2026-12-02, 웹 homework 대응)

- 승인 해제 `POST /admin/users/{userId}/revoke` (웹이 제안한 계약, 사용자 결정): 승인된 제작 담당자만 승인 대기로(역할·소속 유지, 반려 사유 null, 처리자·시각 기록), 리프레시 토큰 폐기, 책·작업 유지, 메일 없음. 대상 행만 잠금. 관리자(본인 포함)·승인 안 된 사람·이미 해제는 409 INVALID_STATE(웹 제안의 403 FORBIDDEN·ALREADY_PROCESSED 대신 역할 변경과 같은 규칙), 없거나 탈퇴 404. 감사 테이블 없이 서버 로그
- 재촬영 요청 되돌리기: 새 API 없이 reviewPage가 RETAKE_REQUESTED도 받는다 (O·X_TEXT로 풀림, 앱 재촬영 목록에서 빠짐). 재촬영 대기는 검수 대기·확인 완료에서만 오므로 현재 사진의 텍스트가 있다
- 메타데이터 `illustration_omitted`의 `value`는 생략한 그림 종류 (AI 규칙이 이미 사용, 명세 설명만 추가)
- 낱말 신뢰도 `GET /pages/{pageId}`의 `wordConfidences` (사용자 결정, 방법 A): 워커·DB 변경 없이 서버가 현재 사진 OCR 메타(S3 json `words`)를 읽고, OCR md에서 낱말 위치를 찾은 뒤 OCR md ↔ latestText 글자 비교(Myers, `WordAlignment`)로 글자가 그대로 남은 낱말만 latestText 위치(UTF-16)로 준다. 고친 낱말은 신뢰도가 없어 뺀다. 메타가 없거나 깨지면 `[]`(상세는 200). 표시 기준은 웹(낮음 < 0.70, 보통 < 0.90), 서버는 원래 값. 구조 데이터에는 신뢰도를 싣지 않는다 (구조 블록 확장과 같이 정함)
- 구조 검수 중 OCR 화면은 읽기 전용 (쪽 텍스트 정정·판정·재촬영은 CAPTURING만). 구조 → 촬영 단계 되돌리기는 검수 보고서 #16으로 계속 미룸. 구조 데이터는 책 전체 단위로 주고받고, 쪽 나누기(`page_mark` 기준)는 웹이 한다
- 미룬 것: 표지 삭제(선택), 쪽별 구조·최종 확인 상태 저장(새 테이블), 구조 블록 종류·속성 확장(AI의 HWPX 변환과 함께 정함. 글자 크기 같은 시각 서식은 저장하지 않는 쪽을 추천)

## 확정된 구현 결정 (2026-12-03, 구글·애플 로그인)

- 웹·앱(Flutter, iOS·Android) 모두 구글·애플 로그인. 앱스토어 심사 전이라 애플 토큰 폐기(revoke)·`.p8` 키는 쓰지 않는다 (사용자 결정)
- 서버는 앱·웹이 받은 ID 토큰만 확인한다 (RS256, 제공자 공개키 목록을 메모리에 두고 모르는 kid면 다시 받음, iss, aud, 만료 60초 여유). 허용 aud는 `GOOGLE_CLIENT_IDS`(웹 클라이언트 ID = Flutter `serverClientId`, iOS 클라이언트 ID), `APPLE_CLIENT_IDS`(번들 ID `com.dayseye`, Services ID). 운영에서 빠지면 시작 실패. Android 구글 클라이언트는 앱 확인용이라 서버 설정 없음
- Android 애플: 앱이 애플 웹 로그인 → 애플이 `POST /auth/apple/callback`에 form_post → 서버가 `intent://callback?…#Intent;package=…;scheme=signinwithapple;end`로 303 → 앱이 id_token으로 `/auth/social/apple`. 패키지는 `APPLE_ANDROID_PACKAGE`(선택). JSON이 아닌 유일한 API라 명세 검사 규칙 6은 3xx를, 규칙 8은 `x-external-names` 스키마를 건너뜀
- 같은 이메일의 기존 계정은 제공자가 email_verified를 줄 때만 자동 연결 (애플은 문자열 "true"도 인정). 가입 토큰은 서버 JWT(HS256, typ `social-signup`, 10분). 소셜 가입은 아이디 가입과 같이 PENDING + 관리자 메일
- 회원 탈퇴 본인 확인: 아이디 계정은 password, 소셜로만 가입한 계정은 `idToken`(다시 로그인해 받은 토큰, 내 계정에 연결된 것만). 틀리면 400 INVALID_INPUT(fields idToken). 409 NO_LOCAL_ACCOUNT는 탈퇴에서 빠짐
- 요청 제한: socialLogin·socialSignup도 같은 IP 분당 20회. 테스트는 `FakeIdentityProvider`(JDK HTTP 서버로 공개키 목록, 직접 서명한 토큰)

## 확정된 구현 결정 (2026-12-09, 웹 요청 server-handoff 대응)

웹 저장소 `docs/reference/server-handoff.md`의 7개를 모두 처리 (사용자 지시). 안내는 `docs/api/변경_안내_2026-12-09.md`, 워커는 AI 저장소 `feature/web-handoff` 브랜치
- 쪽별 구조 확인 `POST /pages/{pageId}/structure-review {checked, metadataVersion}`·`GET /books/{bookId}/structure-reviews`: `V7`의 `page_structure_reviews`(쪽마다 한 줄, 해제하면 행 삭제). 주인만, METADATA_REVIEW에서만, 최신 구조 버전이 아니면 409 VERSION_CONFLICT. 구조 저장(PUT metadata) 때 **블록이 실제로 바뀐 쪽만** 해제 (needsCheck·editedByHuman만 바뀐 것은 제외). 쪽 나누기는 웹과 같은 규칙: n번째 page_mark = n번째 페이지(순번 순), 첫 page_mark 앞은 첫 페이지, 남는 page_mark 뒤는 마지막 페이지 (`StructureReviewService.byPage`)
- 블록 종류 추가: `list_item`(listType bullet·number)·`quote`·`poem`·`sidebar`·`table`(`{headerRow, headerCol, rows}`, 최대 200줄·30칸)·`caption`, heading level 1~6. 종류에 맞지 않는 listType·table, table 없는 table 블록은 400 (fields `document.blocks[n]`). 변환 워커는 우선 글만 넣는다 (표는 칸을 ` | `로)
- 구조 checks: 워커가 S3 메타데이터 json에 `checks: [{pageId, seq, kind, why, blockId}]`를 같이 저장 (DB 변경 없음, 서버 API를 부르지 않음). 서버는 `StoredMetadata`로 읽어 `MetadataResponse.checks`로 주고 seq는 지금 순번으로 채움. 사람이 저장한 새 버전에도 이어 감 (blockId가 가리키는 블록이 지워지면 뺌)
- 교열 marks: 서버가 교열(PROOF) 메타 json의 `marks`(pos·len은 코드포인트)를 읽어 `TextVersion.marks`(UTF-16 start·length, suggestion ""는 null, 글자는 JSON `char`)로 준다. OCR·HUMAN은 `[]`. 메타가 없거나 깨져도 텍스트는 그대로 (`PageViews.proofMarks`)
- 완료 후 다시 열기 `POST /books/{bookId}/reopen {reason}`: 주인만, COMPLETED → METADATA_REVIEW. 이유는 서버 로그(감사 테이블 없음). 승인 기록은 `book_files.approved_by·approved_at`(V7, 기존 완료 책은 최신 파일로 옮김)에 파일마다 남기고, 책의 `final_approved_*`는 마지막 승인으로 그대로 둔다. **한 번 승인된 책(`Book.hasBeenApproved`)** 은 다시 열어도 삭제는 관리자만, 주인 탈퇴 때도 남긴다. export는 **마지막으로 승인한 파일**(`approved_at`이 있는 최신 버전, 없으면 완료 책의 최신 파일)을 주므로 다시 연 동안이나 주인이 탈퇴한 뒤에도 승인본을 받을 수 있고, 새로 변환한 파일은 승인 전까지 나가지 않는다
- 표지 삭제 `DELETE /books/{bookId}/cover`: 주인만, 완료된 책은 409, 표지가 없어도 204, S3는 커밋 뒤 삭제
- 워커 변경(AI 저장소): metadata 완료 때 checks 저장(쪽 id), 제목·그림 가르기(웹 규칙을 `Rule_based/kinds.py`로 옮김, 짐작은 needsCheck), 새 블록 종류 변환, `OCR_FIGURE` 기본 켬(각주 모델이 돌 때만 의미, 추가 비용 없음). 골든셋 비교 시험(가설 4, 덧붙임 1)은 제목 가르기로 기대값이 바뀌므로 AI 팀이 골든 데이터로 다시 돌려야 한다
- 테스트 도우미: 교열 메타는 `FakeWorker.completeProofread(job, text, metaJson)`, 웹 요청 통합 테스트는 `WebHandoffApiTest`

## 구현 주의 (2026-11-04 검수에서 나온 함정, `docs/review/` 참고)

- 1단계: Hibernate 6.2+는 MySQL에서 `@Enumerated(STRING)`을 네이티브 ENUM으로 기대해 VARCHAR(30)이면 `validate`가 실패한다 → `@JdbcTypeCode(SqlTypes.VARCHAR)`. JSON 컬럼은 `SqlTypes.JSON`. Testcontainers(MySQL 8.4) + Flyway + validate 기동 테스트를 1단계에 넣는다. Boot 4는 Jackson 3·Hibernate 7·Spring Security 7·springdoc 3.x라 3.x 시절 자료를 그대로 쓰지 말고 버전을 확인한다. 생성 컬럼·CHECK에 쓰이는 컬럼의 외래키에는 CASCADE·SET NULL 금지, pages ↔ page_images 외래키는 ALTER로 나중에 추가
- 1단계: BCrypt 해시의 `$`가 compose·`.env`에서 변수로 해석돼 깨진다 → `.env`는 작은따옴표, compose 파일은 `$$`. 시작 시 해시 형식 검사. prod compose에 JVM `-Xmx`와 `mem_limit` (EC2는 t3.medium 4GB, API 1280MB(힙 768MB)·워커 각 640MB. 2026-12-03 t3.small 2GB에서 올림)
- 2단계: JVM 기본 시간대가 서울이면 Hibernate가 LocalDateTime을 쓰고 읽을 때 9시간 밀린다 → JVM을 UTC로 실행 (테스트로 확인함). `@ExceptionHandler(Exception.class)`가 `@PreAuthorize`의 AccessDeniedException을 삼키지 않게 403 처리를 따로 둔다. JWT 라이브러리는 jjwt + Gson 모듈(Boot 4는 Jackson 3이라 Jackson 2를 끌어오지 않음)
- 2단계: 필터 단계 오류(JWT, 승인 게이트, CloudFront 헤더, /error)는 `@RestControllerAdvice`가 못 잡는다 → AuthenticationEntryPoint·AccessDeniedHandler·ErrorController에서 같은 ErrorResponse. `security: []`인 API(refresh, logout 등)는 Authorization 헤더가 만료·위조여도 무시. API 응답에 `Cache-Control: no-store`
- 4단계: Spring은 모르는 필드를 무시하므로 `additionalProperties: false` 요청은 따로 거부(UnrecognizedPropertyException → INVALID_INPUT + fields). PATCH는 JsonNullable·JsonNode로 "안 보냄"과 null 구분. multipart 기본 1MB → 파일 10MB·요청 약 11MB, Tomcat max-swallow-size도 늘림, MaxUploadSizeExceededException → 400 INVALID_FILE
- 2단계에서 만든 공통 모듈 쓰는 법: 규칙 위반은 `throw new BusinessException(ErrorCode.X)`, 로그인 사용자는 `@AuthenticationPrincipal AuthUser`, 역할은 `@PreAuthorize("hasRole('PRODUCER')")`, 파일은 `StorageService`, 메일은 `NotificationService.send(...)`(트랜잭션 안에서 부르면 커밋 뒤 발송), 시각은 `UtcTime`. 3단계에서 추가: IP 요청 제한은 컨트롤러 메서드에 `@RateLimited("이름")`, 비밀번호 확인·연속 실패 잠금은 `PasswordChecker`(행을 FOR UPDATE로 잠근 뒤 호출), 실패 기록을 남기고 오류로 끝내야 하는 메서드는 `@Transactional(noRollbackFor = BusinessException.class)`, 내 정보 응답은 `UserService.toMe(user)`. 테스트 전용 API는 `src/test`의 TestSupportController(`/api/v1/test-support/*`), 통합 테스트는 `@IntegrationTest`(MySQL·RustFS 컨테이너, 가짜 메일 발송기), 계정은 `TestAccounts`(가입 API로 생성, 승인은 DB로), 명세 대조는 `ApiSpecConformanceTest`(구현한 API의 경로·상태 코드·필드 이름을 openapi.yaml과 자동 비교). 4단계에서 추가: 명세에 `additionalProperties: false`인 요청 DTO는 `@RejectUnknownFields`, PATCH는 `JsonNode`로 받아 직접 검사(예: `ProjectUpdate.parse`, Swagger 모양은 `@io.swagger...RequestBody(schema=...)`), 업로드 이미지는 `ImageFile.from(multipartFile)`(확장자+매직 바이트), 검색어는 `LikePattern.contains(q)`(이스케이프 문자 `!`), 아직 엔티티가 없는 테이블(pages·jobs·metadata_versions·book_files) 조회·취소는 각 도메인의 `*QueryRepository`(JDBC). 엔티티는 해당 단계에서 만든다
- 3~5단계: SEQ_DUPLICATE는 프로젝트 행을 잠근 채 순번을 먼저 확인하므로 같은 트랜잭션에서 기존 페이지 정보를 읽는다 (잠금 없이 INSERT 충돌로 판단할 때만 롤백 뒤 새 트랜잭션에서 읽어야 함). 앱·웹에 토큰 재발급은 한 번에 하나만(single-flight) 보내라고 공유
- 5단계에서 추가: 페이지·검수 API의 대상 찾기·권한·잠금은 `PageAccess`(2026-11-27부터 책 단위 확인은 `BookAccess`. 잠그기 전에 엔티티를 읽어 두지 않는다. 읽어 두면 FOR UPDATE로 다시 읽어도 예전 값이 남음), 응답 조립은 `PageViews`, 409에 최신본을 담을 때는 `ConflictWithLatestException`, 작업 등록·취소는 `JobService`(원인 저장과 같은 트랜잭션, 같은 대상 중복은 409 JOB_IN_PROGRESS), 작업 표는 워커와 같이 쓰므로 엔티티 없이 `JobRepository`(JDBC), DB 시각은 `DbTime`. JPA로 바꾼 뒤 JDBC로 세거나 등록하기 전에는 flush. 테스트: 복구 스케줄러는 꺼져 있으니 `JobRecoveryScheduler.recoverOnce()`를 직접 부르고, 워커 흉내는 `FakeWorker`(같은 DB를 쓰는 테스트끼리 섞이지 않게 책 id로 범위 지정), 실제 사진·업로드는 `TestPages`
- 테스트 도우미 (2026-11-27): 책 하나가 필요하면 `TestProjects.book(api, owner, name)`(프로젝트 + 책 1권, 책 id), 프로젝트만은 `create`, 책 추가는 `addBook`, 책 상태는 `setStatus(jdbc, bookId, ...)`
- 6단계에서 추가: 오류 응답에 추가 필드(blocking 등)는 `DetailedBusinessException`, 단계 API 응답의 책 상세는 `BookService.detail(book, project)`, 다운로드 URL에 파일 이름은 `StorageService.presignDownload(key, fileName)`, 워커가 남긴 BUILD_DONE은 `WorkerMailRelay`(복구 스케줄러가 같이 부름, 테스트는 `relayPending()` 직접), 관리자 작업 조회는 `AdminJobRepository`(삭제된 프로젝트·책 제외). 임시 워커는 `completeMetadata`·`completeHwp`까지

## DB 규칙 (Flyway `V1__init.sql`)

- `docs/erd/days_eye_erd.dbml`의 테이블·컬럼·enum을 그대로. enum은 MySQL ENUM이 아니라 `VARCHAR(30)` + 코드 enum
- 모든 `updated_at`에 `ON UPDATE CURRENT_TIMESTAMP`를 붙인다 (워커가 바꿔도 자동 갱신, 웹 폴링의 기준). 시각은 UTC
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
| 2 | 공통 모듈 | 오류 응답 형식·예외 핸들러·오류 코드 enum, JWT 발급·검증 필터, 권한(승인) 게이트, 요청 ID 로깅, springdoc(`/api/swagger-ui.html`), S3 클라이언트(로컬 RustFS), 메일 발송 인터페이스(local=로그) |
| 3 | 인증·사용자 API 9개 (소셜 로그인 2개는 보류) | Swagger에서 가입 → 로그인 → 내 정보 → 토큰 갱신 → 로그아웃이 명세대로. 잠금·중복·코드 만료 오류 코드 확인 |
| 4 | 프로젝트 API 6개 + 가입 승인 API 3개(6단계에서 앞당김, 2026-11-17 결정) | 관리자 승인 → 생성 → 목록(검색·정렬·진행률) → 상세 → 수정(status 보내면 400) → 삭제(삭제 표시) → 표지 업로드(로컬 RustFS) |
| 5 | 페이지·검수 API 7개 + 작업 큐 | 업로드 시 pages·page_images·jobs가 한 트랜잭션, 같은 순번 409, 타임아웃 복구 스케줄러, 임시 워커 스크립트로 한 바퀴 |
| 6 | 제작·관리자 API 10개 | 검증 완료 조건 검사, 메타데이터 버전, 승인·내보내기, 작업 재처리 |

지금 범위는 **1~6단계**다 (2026-11-18 사용자가 5·6단계 진행 지시, 5·6단계 구현 완료). 2026-11-27 여러 권·회원 탈퇴, 2026-12-01 설정 API(이름 수정·역할 변경), 2026-12-02 사진 이동·삭제·책 프로젝트 이동·도서 검색 3개·승인 해제, 2026-12-03 구글·애플 로그인(Android 애플 결과 전달 포함), 2026-12-09 웹 요청 대응(쪽별 구조 확인 2개·다시 열기·표지 삭제) 추가로 58개 전부 구현. 다음은 배포·AI 워커 연동·앱·웹 연동 점검.

## 각 단계에서 하는 검증

- 단위 테스트: 상태 전이, 권한 게이트, 토큰 회전, 작업 등록 규칙 (JUnit 5)
- 통합 테스트: Testcontainers(MySQL)로 API 호출 → DB 확인. 최소한 "가입→로그인→프로젝트 생성" 한 흐름
- 명세 대조: 구현한 엔드포인트의 경로·상태 코드·응답 필드가 `openapi.yaml`과 같은지 springdoc 출력(`/v3/api-docs`)과 비교. 다르면 코드를 고친다
- 명세 검사 도구: `npm install && npm run api:check` (명세 자체의 일관성 검사 + ERDCloud SQL이 dbml과 같은지. 코드가 아니라 문서 검사). Python 의존성(pyyaml)은 `.venv`에 설치하고 `source .venv/bin/activate` 후 실행

## 운영 환경에서만 켜지는 것 (prod 프로필)

- CloudFront Origin 사용자 지정 헤더 검증 필터: 헤더 값이 환경변수와 다르면 403 (local에서는 비활성, `/api/v1/health`는 제외)
- 서비스별 로그는 docker json-file 드라이버 + 회전 설정(compose에 logging 옵션), 상태 확인은 서버 cron이 `/health`를 1분마다 호출해 3회 연속 실패 시 메일
- `docker-compose.prod.yml`: RDS·S3·SMTP 값은 환경변수(EC2의 `.env`에서 읽음, 필요한 이름은 `.env.example`), 컨테이너 `restart: always`
- AI 워커 (2026-12-01): EC2에서 AI 저장소를 받아 직접 빌드(`./deploy/worker.sh`, 레지스트리·Access Key 없음). 워커는 서버 `.env` 전체가 아니라 DB·S3 값만 이름으로 받고, AI 키(`GCV_API_KEY`, `LLM_API_KEY`)는 `worker.env`(권한 600, git·이미지 제외)에만. 가이드 15절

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

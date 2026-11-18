# API 명세 아키텍처 검수 (2026-11-04)

- 대상: develop `4dfcdc01` 기준 명세 (`openapi.yaml`, `endpoints.yaml`, `days_eye_erd.dbml`, 인프라 문서, `CLAUDE.md`)
- 방식: 서비스 흐름·운영 아키텍처에 맞는지 독립 검수 → 주장마다 문서와 대조해 확인
- 아래 "원문"의 줄 번호는 develop `4dfcdc01` 기준이다. 이후 커밋으로 줄 위치가 바뀌었을 수 있다

## 처리 현황

| # | 항목 | 처리 | 어디에 |
| --- | --- | --- | --- |
| 1 | CloudFront 오류 응답이 API 403/404를 index.html로 바꿈 | **반영** (실제 CloudFront 설정은 인프라 구성 때) | 인프라 문서 |
| 2 | retryJob의 시도 횟수 0 초기화 → job_attempts 중복으로 큐 정지 | **반영**: `max_attempts = attempts + 3` | openapi retryJob, ERD jobs Note |
| 3 | 프로젝트 행 잠금 기준 없음 | **반영**: 잠금 순서 규칙 (projects → pages → jobs). 보조 방어(선점 SQL의 deleted_at 조인, approveBook 메타데이터 버전 확인)는 5단계 이후 | CLAUDE.md |
| 4 | 워커 완료 보고 계약 없음 | **반영** (2026-11-18): 시도 번호(attempts)까지 확인하는 하트비트·완료·실패 보고, 한 트랜잭션, 잠금 pages → jobs, FAILED 확정은 서버 스케줄러 | docs/worker/작업_큐_계약.md, CLAUDE.md |
| 5 | 작업 최종 실패 뒤 페이지 정지, 빈 면 처리 | **반영** (2026-11-18): 빈 텍스트 허용(minLength 0). OCR 최종 실패는 페이지 그대로 + 관리자 재처리, 교열 최종 실패는 OCR 결과로 넘김(proof_skipped) | openapi TextCorrectionRequest, 작업_큐_계약 |
| 6 | 필터 단계 오류 형식, 인증 없는 API의 만료 토큰 | 2단계 구현 때 처리 | CLAUDE.md 구현 주의 |
| 7 | 모르는 필드, null/미전송, 업로드 크기 | 4단계 구현 때 처리 | CLAUDE.md 구현 주의 |
| 8 | Hibernate enum validate, MySQL 8 DDL 차이 | 1단계 구현 때 처리 | CLAUDE.md 구현 주의 |
| 9 | 운영에서 Swagger 접근 불가 | **반영**: `/api/swagger-ui.html`, `/api/v3/api-docs` (2단계에서 화면 파일까지 /api 아래로 오는지 확인) | CLAUDE.md, openapi, README, prompts |
| 10 | (a) SSM 읽기 권한 없음 (b) BCrypt 해시의 `$` 손상 | (a) **해소**: SSM을 쓰지 않고 EC2 `.env`로 비밀값 주입 (권한 요청 불필요) (b) 1단계 구현 때 처리 | 인프라 문서, CLAUDE.md |
| 11 | 변경분 폴링 유실 (커밋 지연, 초 단위, 작업만 바뀐 경우) | **반영** (5단계): serverTime은 DB 시각, `updated_at >= updatedSince - 10초`. 작업 실패 시 스케줄러가 pages.updated_at 갱신 | PageService, JobRecoveryService |
| 12 | presigned URL 만료, S3 CORS, 다운로드 파일 이름 | 다운로드 파일 이름은 **반영** (6단계: presigned URL에 Content-Disposition "도서명.hwpx"). URL 만료 시 재요청은 앱·웹 몫(5분). S3 CORS는 웹이 직접 S3에 올리지 않으므로 불필요 | StorageService.presignDownload |
| 13 | 인증 코드 무작위 대입, 메일 한도 소진, 아이디 존재 노출 | **반영**: 이메일별 24시간 10회, IP별 분당 20회(429), 없는 아이디 더미 BCrypt | openapi, ERD email_codes Note, CLAUDE.md |
| 14 | 리프레시 토큰 회전 + 응답 유실·동시 갱신 | 앱·웹에 single-flight 공유. 서버 유예 창은 하지 않음 | CLAUDE.md 구현 주의 |
| 15 | BUILD_DONE·JOB_FAILED 메일 보낼 주체 없음 | **반영** (2026-11-18): JOB_FAILED는 서버 스케줄러(주인 + 관리자, 프로젝트당 1통). BUILD_DONE은 워커가 notification_logs PENDING만 남기고 서버가 가져가 발송(6단계) | CLAUDE.md, JobFailureNotifier |
| 16 | 촬영 단계로 되돌릴 수 없음, 메타데이터 결정적 실패 | 5단계 이후 (팀 결정, 새 API 필요 시 승인) | - |
| 17 | 관장이 승인 전 실제 HWP를 볼 수 없음 | 5단계 이후 (팀 결정) | - |
| 18 | 주인 단독 모델, 기관 범위 | **반영**: 1차 단일 기관 전제 명시. 주인 이탈은 5단계 이후 | openapi listProjects, CLAUDE.md |
| 19 | 비밀번호 64자 ↔ BCrypt 72바이트 | **반영**: ASCII 33~126만 허용 (pattern) | openapi Password |
| 20 | 단계 API 중복 호출·재전송, SEQ_DUPLICATE 읽기 시점 | SEQ_DUPLICATE는 **반영** (프로젝트 행 잠금 후 확인, 같은 트랜잭션에서 읽음). 단계 API는 6단계 | CLAUDE.md 구현 주의 |
| 21 | currentJob·processing 선택 규칙 | **반영**: processing은 현재 사진의 가장 최근 OCR·교열 작업이 PENDING·RUNNING·FAILED일 때 | CLAUDE.md, PageViews |
| 22 | book_files S3 키 확장자 고정 vs format HWP | **반영**: 키는 워커가 형식에 맞춰 정하고(.hwpx/.hwp) 서버는 저장된 키를 그대로 쓴다. 파일 이름 확장자는 format으로 | 작업_큐_계약 4-5 |
| 23 | 삭제된 프로젝트의 작업 재처리·집계 | **결정** (2026-11-18): 재처리 404, 통계에서 제외. 구현은 6단계 | CLAUDE.md |
| 24 | editedByHuman 재실행 경로 없음 | 서버는 수정 때 바뀐 블록만 editedByHuman=true로 기록(6단계). 규칙 재실행 시 보존은 워커 규칙으로 정함 | 작업_큐_계약 4-4 |
| 25 | 비밀번호 변경 후 액세스 토큰 30분 잔존 | 명세에 명시함 (현 상태 유지) | openapi changePassword |
| 26 | 가입 이메일 미검증, 반려자 재신청 불가 | 5단계 이후 (팀 결정) | - |
| 27 | 4GB EC2, 썸네일 픽셀 상한, seq 상한 | 메모리 상한은 prod compose(1GB 서버 기준으로 낮춤), 썸네일은 **반영**(1억 화소 초과 400, 줄여 읽기). seq 상한은 명세 변경이라 사용자 확인 필요 | CLAUDE.md |

---

## 원문

# Day's eye API 명세 검수 결과 (develop 4dfcdc01 기준)

## 요약
설계 뼈대는 탄탄하다. active_key 중복 방지, 복합 외래키, 삭제 표시와 작업 취소를 한 트랜잭션으로 묶는 규칙, 단계 API로만 상태를 바꾸는 규칙이 그렇다. 다만 **그대로 구현하면 실제로 막히는 곳이 2곳** 있다.
- CloudFront 오류 응답 설정이 API의 403/404를 index.html로 바꿔 버린다.
- 재처리 API의 "시도 횟수 0 초기화"가 job_attempts UNIQUE 제약과 충돌해 그 종류 작업 큐 전체를 멈춘다.

그다음으로 중요한 것은 네 가지다.
- 프로젝트 행을 잠금 기준으로 삼는다는 규칙이 없다.
- 워커의 완료 보고 계약이 없다.
- 작업 최종 실패 뒤 페이지가 영구히 멈출 수 있다.
- 폴링 변경분이 유실된다.

인용 줄 번호는 `git show develop:<경로>` 출력 기준이다. 대상 파일은 모두 저장소 루트 아래의 docs/api/openapi.yaml, docs/api/endpoints.yaml, docs/erd/days_eye_erd.dbml, docs/infra/인프라_변경_정리.md(아래 infra.md), CLAUDE.md다.

---

## 막힘

### 1. [막힘] [인프라] infra.md:21, :58 — CloudFront 오류 응답 "403/404 → /index.html"이 API에도 적용됨
- **근거**: infra.md:58 "오류 응답 403/404 → /index.html". CloudFront의 사용자 지정 오류 응답(Custom Error Response)은 경로별 동작(behavior) 설정이 아니라 **배포 전체** 설정이다. 그래서 `/api/*` 경로가 받은 오류 응답에도 적용된다.
- **시나리오**: 미승인 사용자가 GET /api/v1/projects를 호출한다. 서버는 403 NOT_APPROVED를 내지만, CloudFront가 이를 index.html(HTML, 보통 200으로 설정)로 바꿔 보낸다. 앱은 JSON 파싱에 실패한다.
  - 같은 일이 생기는 코드: ACCOUNT_REJECTED, FORBIDDEN, PROJECT_NOT_FOUND, PAGE_NOT_FOUND, EMAIL_NOT_FOUND, BOOK_FILE_NOT_FOUND, 그리고 결정 사항인 405→404.
  - 공통 규칙 6(openapi.yaml:17)이 운영에서만 깨지고 local에서는 재현되지 않는다.
- **제안**:
  - 사용자 지정 오류 응답을 쓰지 않는다. 대신 기본 동작(`/*`)에만 CloudFront Function(viewer-request)을 붙여 "확장자 없는 경로 → /index.html"로 바꾼다. 인프라 문서도 고친다.
  - CloudFront가 직접 만드는 502/503/504(배포 중 api 재시작 등)는 HTML이다. 앱·웹이 "JSON이 아닌 5xx"를 일반 오류로 처리해야 한다.
  - (추측) 오류 응답 캐싱(기본 10초)을 막으려면 모든 API 응답에 `Cache-Control: no-store`가 붙는지 확인한다.
- **영향**: 운영 배포 즉시. 1~4단계 API 전체의 오류 응답.

### 2. [막힘] [서버↔워커·명세 불일치] openapi.yaml:1352 ↔ days_eye_erd.dbml:322, :330, :311, :332 — retryJob의 시도 횟수 0 초기화
- **근거**:
  - openapi.yaml:1352 "PENDING으로 되돌리고 시도 횟수를 0으로 초기화한다. 이전 시도 이력은 그대로 남는다".
  - ERD:322 attempt_no = "선점 시점의 jobs.attempts 값 (1, 2, 3)", ERD:330 `(job_id, attempt_no) [unique]`, ERD:332 "선점할 때 한 행 추가".
- **시나리오**:
  1. OCR 작업 #50이 3회 실패해 FAILED가 된다. job_attempts에 (50,1), (50,2), (50,3)이 남아 있다.
  2. 관리자가 재처리하면 attempts가 0이 된다. 워커가 선점하면 attempts=1이 되고 INSERT (50,1)이 중복 키로 실패한다.
  3. 선점 트랜잭션이 롤백되어 #50은 PENDING으로 남는다.
  4. 선점 SQL이 `ORDER BY created_at LIMIT 1`(ERD:311)이므로 다음 폴링에서도 #50을 먼저 집고 또 실패한다. **그 type의 큐 전체가 멈춘다.**
- **제안**: attempts를 초기화하지 말고 `max_attempts = attempts + 3`으로 늘린다. 컬럼 변경이 필요 없고, 이력 번호가 4, 5, 6으로 이어진다. 명세 1352 문구를 바꿔야 하므로 사용자 확인이 필요하다. 재처리 시 available_at=NOW(), worker_id·locked_at·heartbeat_at·finished_at=NULL로 초기화하는 것도 함께 명시한다.
- **영향**: 5단계 이후(6단계 retryJob, 워커 선점 SQL). 워커 저장소와 함께 고쳐야 한다.

---

## 중요

### 3. [중요] [동시성·상태 기계] 프로젝트 행이 잠금 기준(직렬화 지점)이라는 규칙이 없음 — openapi.yaml:698-699, 809, 630, 951, 1039, 1084, ERD:309-311
"조건부 UPDATE·행 잠금" 원칙은 정해져 있다. 하지만 **어느 행을 잠그는지**가 없다. 페이지 행이나 작업 행만 잠그면 다음 경쟁이 남는다.
- **(a) verify-complete ↔ uploadPage/replacePageImage**: T1이 전 페이지 VERIFIED를 확인하는 사이, T2가 CAPTURING을 읽고 seq N+1 페이지와 OCR 작업을 넣고 커밋한다. 이어서 T1이 METADATA_RUNNING으로 바꾸고 METADATA 작업을 등록한다. 결과: UPLOADED 페이지가 남은 채 메타데이터 워커가 돈다.
- **(b) deleteProject ↔ uploadPage**: 삭제 트랜잭션이 작업 취소를 커밋한 직후 업로드가 OCR 작업을 INSERT한다. 취소되지 않은 작업이 남는다. 선점 SQL(ERD:309-311)은 deleted_at을 보지 않으므로 삭제된 책에 외부 OCR 비용이 든다.
- **(c) updateMetadata ↔ buildBook**: T1이 v3를 INSERT하는 사이 T2가 최신을 v2로 읽어 HWP_EXPORT를 등록하고 CONVERTING으로 바꾼다. 그 뒤 T1이 커밋한다. 결과: 완성 파일은 v2 기준인데 getMetadata는 v3을 준다. 관장 미리보기와 승인 대상 파일이 달라지고, bookFileVersion 검사(1121)로는 잡지 못한다.
- **제안**:
  - "프로젝트 하위를 바꾸는 모든 API는 먼저 `SELECT … FROM projects WHERE id=? AND deleted_at IS NULL FOR UPDATE`"를 규칙으로 정한다. 잠금 순서는 projects → pages → jobs로 고정한다.
  - 페이지 API에서 projects.updated_at도 갱신하기로 하면(미정 사항), FOR SHARE로 시작하면 안 된다. 공유 잠금을 쓰기 잠금으로 올리는 과정에서 동시 업로드끼리 교착이 생긴다.
  - 보조 방어 두 가지:
    - 선점 SQL에 `projects.deleted_at IS NULL` 조인을 넣는다.
    - approveBook에서 최신 book_files.metadata_version_id가 최신 메타데이터 id와 같은지 확인한다.
- **영향**: 4단계(삭제 및 공통 헬퍼), 5단계 이후.

### 4. [중요] [서버↔워커] 워커 "완료 보고" 계약이 없음 — ERD:8, 280, 302-316, openapi.yaml:630, 1085
- **근거**:
  - ERD Note에는 선점·실패 보고·FAILED 확정만 있고 성공 보고는 없다.
  - grep으로 확인한 결과, **누가 METADATA_RUNNING → METADATA_REVIEW로 바꾸는지**, **누가 PROOFREAD 작업을 등록하는지**가 문서 어디에도 없다.
  - "아직 내 작업인지 확인"(630)과 "현재 사진이 아니면 버림"(ERD:280)은 원칙만 있다.
- **시나리오**:
  - (a) 같은 워커 프로세스의 두 스레드가 worker_id를 공유한다. 타임아웃 뒤 다시 선점된 작업을 좀비 스레드가 완료 보고하면 `worker_id=?` 검사를 통과한다.
  - (b) 서버의 재촬영 트랜잭션(페이지 → jobs)과 워커 완료(jobs → pages)는 잠금 순서가 반대라 교착이 생긴다.
  - (c) OCR 완료와 PROOFREAD 등록이 다른 트랜잭션이면, 그 사이 워커가 죽을 때 페이지가 OCR_DONE에서 영구히 멈춘다. CLAUDE.md 규칙 12는 워커에도 적용돼야 한다.
  - (d) HWP 시도가 실패할 때마다 워커가 프로젝트를 METADATA_REVIEW로 되돌리면, 이후 재시도가 성공하면서 사용자가 편집 중인 프로젝트가 FINAL_REVIEW로 넘어간다.
- **제안**: ERD Note에 작업 종류별 완료 트랜잭션을 SQL로 적는다.
  1. 대상 행(pages 또는 projects)을 서버와 같은 순서로 FOR UPDATE 잠근다.
  2. `UPDATE jobs SET status='DONE' WHERE id=? AND status='RUNNING' AND worker_id=? AND attempts=?`를 실행한다. attempts를 펜싱 토큰(이전 시도를 무효화하는 번호)으로 쓴다. 영향받은 행이 0이면 롤백한다.
  3. 대상을 조건부로 갱신한다.
     - OCR: `WHERE current_image_id=:image_id AND status='UPLOADED'` + page_texts INSERT + **PROOFREAD INSERT**.
     - PROOFREAD: `status='OCR_DONE'` 조건.
     - METADATA: `status='METADATA_RUNNING' AND deleted_at IS NULL` + metadata_versions INSERT.
     - HWP: `status='CONVERTING'` 조건 + book_files INSERT.
  4. job_attempts를 마감한다.
  - worker_id는 프로세스·스레드마다 고유하게 만든다.
  - 모든 DB 세션은 time_zone='+00:00'으로 둔다. 워커가 KST로 `NOW()`를 쓰면 available_at·타임아웃 비교가 9시간 어긋난다.
- **영향**: 5단계 이후(임시 워커 스크립트, 워커 저장소).

### 5. [중요] [상태 기계] 작업 최종 실패 뒤 페이지가 영구히 멈출 수 있음 — ERD:222, 314, openapi.yaml:754, 838, 876, 1881, 2029, 2105
이미 알려진 "FAILED 확정 시점과 타임아웃 기준"과는 별개 문제다. 여기서는 **확정한 뒤 무슨 일이 일어나는지**를 다룬다.
- **PROOFREAD 최종 실패**: proof_skipped(ERD:222)를 누가 켜는지 없고, FAILED 확정은 "스케줄러만"(ERD:314)이다. 아무도 켜지 않으면 페이지가 OCR_DONE에 남는다.
  - 판정 불가: 838 REVIEW_NOT_READY.
  - 정정 불가: 876은 PROOF_DONE·CORRECTION_PENDING만 허용.
  - LLM 거절처럼 같은 내용이면 재촬영해도 또 실패한다. 결국 verify-complete가 영구 불가가 된다.
- **OCR 최종 실패**: 빈 면이나 전면 삽화 페이지는 UPLOADED에서 영구히 멈춘다. 사람이 텍스트를 넣을 경로가 없다. TextCorrectionRequest.content `minLength: 1`(2029)이라 빈 면을 표현할 수도 없다. MetadataBlock.blank(2105)와도 어긋난다.
- **외부 LLM 장애**: 재시도 간격보다 장애가 길면 모든 페이지가 3회를 소진해 일괄 proof_skipped가 된다. 교열이 조용히 빠진다.
- **processing 표시**: 정의가 "마지막으로 실패한 것"(1881)이다. 교열을 건너뛰고 VERIFIED가 된 페이지에도 FAILED 표시가 계속 붙는다.
- **제안**: 최종 실패 후처리 표를 명세에 넣는다.
  - OCR FAILED: 페이지는 UPLOADED 유지 + `SET updated_at=NOW()`를 명시한다. ON UPDATE는 값이 실제로 바뀔 때만 동작하므로 754를 지키려면 명시가 필요하다.
  - PROOFREAD FAILED: 같은 트랜잭션에서 `PROOF_DONE, proof_skipped=true WHERE current_image_id=job.image_id AND status='OCR_DONE'`.
  - 워커 규칙:
    - 빈 OCR 결과는 성공으로 처리한다.
    - 영구 오류는 attempts를 즉시 소진시킨다.
    - 재시도 간격은 1분·5분·30분 정도로 둔다.
  - processing은 "현재 사진의 최신 작업이 PENDING/RUNNING이거나, FAILED이면서 페이지가 그 단계에 머물 때"만 보여준다.
  - content minLength 0 허용 여부는 사용자 확인이 필요하다.
- **영향**: 5단계 이후.

### 6. [중요] [구현 함정·인증] 필터 단계 오류는 @RestControllerAdvice가 잡지 못하고, 공개 API에서 만료 토큰이 거부될 수 있음 — CLAUDE.md:49, openapi.yaml:327
- **(a) 오류 형식**: CLAUDE.md:49는 "전역 @RestControllerAdvice에서 처리"라고 한다. 하지만 다음은 컨트롤러 밖이라 Spring 기본 형식(`{timestamp,status,error,path}`)이 나간다.
  - JWT 필터 오류: TOKEN_EXPIRED / TOKEN_INVALID
  - 필터로 만든 승인 게이트: NOT_APPROVED
  - CloudFront 헤더 필터: 403
  - 컨테이너 /error

  AuthenticationEntryPoint, AccessDeniedHandler, 사용자 정의 ErrorController에서 같은 ErrorResponse를 내야 한다.
- **(b) 만료 토큰**: 앱 인터셉터는 보통 모든 요청에 Authorization 헤더를 붙인다. JWT 필터가 경로와 상관없이 만료 토큰을 401로 거부하면 /auth/refresh가 TOKEN_EXPIRED로 실패해 강제 로그아웃 루프가 생긴다. /auth/logout은 "만료 상태에서도 가능"(327)이라고 명시돼 있다. `security: []` 엔드포인트에서는 헤더를 무시해야 한다.
- **영향**: 2단계(완료 기준에 포함), 3단계.

### 7. [중요] [구현 함정] 4단계 완료 기준을 그대로 구현하면 실패하는 곳 — CLAUDE.md:78, openapi.yaml:13, 22, 578, 1857, 1866
- **(a) 모르는 필드**: Spring Boot는 Jackson의 FAIL_ON_UNKNOWN_PROPERTIES를 꺼 둔다. PATCH에 status를 보내면 무시되고 200이 나서 "status 보내면 400" 기준을 통과하지 못한다. 전역으로 켜면 명세의 additionalProperties:false와도 맞는다. UnrecognizedPropertyException은 INVALID_INPUT + fields로 변환한다.
- **(b) null과 미전송 구분**: "보낸 필드만 변경, null이면 지움"은 일반 DTO로는 구분이 안 된다. JsonNullable이나 JsonNode로 받아야 한다. name·bookTitle에 null을 보내면 400이다(1857).
- **(c) 업로드 크기**: multipart 기본 max-file-size가 1MB라 표지 업로드가 실패한다. 파일 10MB, 요청 약 11MB로 설정하고, MaxUploadSizeExceededException은 400 INVALID_FILE로 변환한다. (추측) Tomcat max-swallow-size 기본값 2MB 때문에 큰 파일을 거절할 때 연결이 끊기고, CloudFront 뒤에서는 502로 보일 수 있다.
- **영향**: 4단계(5단계 업로드도 같음).

### 8. [중요] [DB·구현 함정] validate 모드 ↔ VARCHAR(30) enum, MariaDB로만 검증된 DDL — CLAUDE.md:21, 63, ERD:248, 303-315
- **(a) enum 매핑**: Hibernate 6.2 이상(Boot 3.1+)은 MySQL에서 `@Enumerated(STRING)`을 네이티브 ENUM 타입으로 기대한다. VARCHAR(30) 컬럼이면 `ddl-auto=validate`가 실패해 기동되지 않는다. `@JdbcTypeCode(SqlTypes.VARCHAR)`가 필요하다. (추측) char(64), text, json 컬럼도 같은 이유로 어긋날 수 있다.
- **(b) MySQL 8 차이**: ERD:248은 "MariaDB로 검증 완료"라고 적었다. MySQL 8에서는 저장 생성 컬럼(active_key)의 기반 컬럼과 CHECK에 쓰인 컬럼의 외래키에 CASCADE·SET NULL을 쓸 수 없다. 또 pages ↔ page_images는 서로를 참조하는 외래키라 ALTER로 나중에 추가해야 한다.
- **제안**: 1단계에 Testcontainers MySQL 8 + Flyway + validate 기동 테스트를 넣는다.
- **영향**: 1~3단계.

### 9. [중요] [인프라] 운영에서 Swagger에 접근할 수 없음 → 관리자 화면이 없으면 가입 승인 불가 — CLAUDE.md:76, openapi.yaml:1226, infra.md:58, :62
- **근거**: `/swagger-ui.html`과 `/v3/api-docs`는 `/api/*`가 아니라서 S3 웹 버킷으로 간다. EC2 80번 포트는 CloudFront 대역만 허용한다. 그런데 1226은 "관리자 화면이 없으면 Swagger에서 직접 호출"이라고 한다. 관리자 화면이 없으면 운영에서 아무도 승인되지 못한다(조건부 막힘).
- **제안**: springdoc 경로를 `/api/swagger-ui.html`, `/api/v3/api-docs`로 옮긴다. 정적 리소스 경로가 함께 옮겨지는지는 2단계에서 확인이 필요하다(추측).
- **영향**: 2단계.

### 10. [중요] [인프라] 비밀값 주입 경로 — infra.md:28 ↔ :61, CLAUDE.md:68
- **(a) SSM 권한 누락**: infra.md:28은 "SSM → IAM Role로 읽어 주입"이라고 하는데, IAM Role 권한은 S3 4종뿐이다(61). ssm:GetParameters(+kms:Decrypt)를 운영진에게 요청해야 한다.
- **(b) 시드 해시 손상**: V2 시드용 BCrypt 해시(`$2a$10$N9qo…`)를 compose 환경변수나 .env로 넘기면, `$N9qo…` 부분이 변수 보간으로 빈 문자열이 된다(compose v2 기준, 솔트 첫 글자가 영문이면 발생). 첫 ADMIN이 로그인할 수 없고, 그러면 아무도 승인할 수 없다. .env에서는 작은따옴표, compose 파일에서는 `$$`로 이스케이프하고, 기동 시 해시 형식을 검증한다.
- **영향**: 1단계(compose, V2), 배포.

### 11. [중요] [인프라·폴링] updatedSince 변경분 유실 — openapi.yaml:752-754, 1911, ERD:224
- **(a) 커밋 지연**: updated_at은 문장 실행 시각이지만 다른 세션에는 커밋 시각부터 보인다. 예: 10:00:00.9에 UPDATE, 10:00:01.2에 커밋. 그 사이 폴링이 serverTime=10:00:01을 받으면 다음 폴링에서 이 변경은 영원히 빠진다.
- **(b) 정밀도와 시각 출처**: `datetime`은 초 단위다. `>` 비교, 응답 직전에 JVM 시계로 찍는 serverTime, EC2와 RDS의 시계 차이가 모두 유실을 부른다.
- **(c) 작업만 바뀐 경우**: 작업만 PENDING→RUNNING으로 바뀌면 processing 변화가 전달되지 않는다.
- **제안**:
  - serverTime은 쿼리 **전에** DB의 `NOW()`로 찍고, 5초 정도 겹치게 뺀 값을 준다.
  - 비교는 `>=`로 하고, 클라이언트는 id 기준으로 덮어쓴다. 중복은 무해하지만 유실은 치명적이다.
  - 이렇게 하면 컬럼 타입을 바꿀 필요가 없다. datetime(3)로 바꾸려면 ERD 변경이라 확인이 필요하다.
- **영향**: 5단계 이후(V1 정밀도를 바꾸면 1단계).

### 12. [중요] [인프라] presigned URL 5분 ↔ 변경분 폴링, 그리고 다른 출처 문제 — openapi.yaml:23, 1747, 1898, 1198, infra.md:21, :61
- **(a) 만료된 이미지**: 변경분 폴링은 바뀌지 않은 페이지의 thumbUrl을 다시 주지 않는다. 화면을 5분 넘게 열어 두면 이미지가 403으로 깨진다. 4단계 coverUrl도 같다.
- **(b) 캐시 무효**: URL이 매번 달라 브라우저 캐시가 듣지 않는다.
- **(c) (추측) 응답 크기**: IAM Role 세션 토큰 때문에 URL 하나가 1KB를 넘어, 500쪽 목록이면 0.5MB 이상이 된다.
- **(d) CORS**: S3는 CloudFront와 다른 출처라 "CORS 불필요"(infra.md:21)는 API에만 해당한다. 웹이 fetch나 canvas로 이미지를 다루면 S3 CORS가 필요한데, Role에 PutBucketCors 권한이 없어 운영진에게 요청해야 한다.
- **(e) 다운로드 파일 이름**: export의 fileName "어린 왕자.hwpx"는 다른 출처라 `download` 속성이 무시되고 v1.hwpx로 저장된다. `response-content-disposition`을 RFC 5987 인코딩으로 넣어야 한다.
- **제안**: 웹은 이미지 onerror 시 재조회하고, 4분 이하 주기로 전체를 다시 받는다. 만료 시간을 늘리려면 규칙 12 변경이라 확인이 필요하다.
- **영향**: 4단계(표지), 5단계 이후.

### 13. [중요] [보안·인프라] 비로그인 메일 유발 API와 무차별 대입 — openapi.yaml:348-350, 389, 96, 140-143
- **(a) 코드 추측**: 코드당 5회, 60초마다 새 코드를 받을 수 있고 하루 상한이 없다. 하루 약 7,200회 추측 → 약 0.7%/일, 한 달이면 약 19% 확률로 특정 계정의 비밀번호 재설정을 탈취할 수 있다.
- **(b) 메일 한도 소진**: (추측) Gmail 일일 발송 한도(일반 계정 약 500통)는 서비스 전체가 공유한다. 이메일을 바꿔 가며 코드를 요청하거나, 가입을 반복하면(가입마다 ADMIN 전원에게 메일) 한도가 소진돼 모든 메일이 멈춘다.
- **(c) 병렬 우회**: attempt_count와 failed_login_count는 조건부로 원자적으로 증가시켜야 병렬 요청으로 우회되지 않는다. "5회를 넘으면"이 5회까지인지 6회까지인지도 정한다.
- **(d) 아이디 존재 노출**: 로그인에서 ACCOUNT_REJECTED와 423이 아이디 존재를 드러낸다. 반려 응답은 비밀번호가 맞을 때만 주고, 없는 아이디에도 더미 BCrypt 비교를 돌린다.
- **제안**:
  - 이메일별 하루 발급 상한과 연속 실패 시 차단을 둔다.
  - IP별 제한은 단일 인스턴스라 메모리 버킷으로 충분하다.
  - 실제 IP는 CloudFront가 X-Forwarded-For 끝에 붙인 값을 쓴다. AllViewer 정책은 CloudFront-Viewer-Address 헤더를 전달하지 않는다.
- **영향**: 3단계.

### 14. [중요] [인증·멱등성] 리프레시 토큰 회전 + 모바일 응답 유실 / 동시 갱신 — openapi.yaml:298-300, ERD:160-171
- **시나리오**:
  - 회전 후 응답이 유실되면 앱이 옛 토큰으로 재시도하고, 401을 받아 강제 재로그인된다.
  - 병렬 요청이나 웹 여러 탭이 동시에 갱신하면 하나만 성공하고 나머지는 로그아웃된다.
- **제안**:
  - 최소안: 클라이언트 계약으로 "한 번에 하나의 갱신만 실행(single-flight), 탭 간 공유"를 명시한다.
  - 서버 유예안: 회전 후 N초 안의 재사용을 허용하려면 refresh_tokens에 replaced_by 같은 컬럼이 필요하다(ERD 변경, 확인 필요). 탈취된 토큰을 재사용할 수 있는 창이 생긴다는 대가가 있다.
- **영향**: 3단계.

### 15. [중요] [서버↔워커·인프라] BUILD_DONE 메일을 보낼 주체가 없음 — openapi.yaml:1085, infra.md:25, :44, ERD:103-104
- **근거**: openapi.yaml:1085는 "워커가 … FINAL_REVIEW로 바꾸며 … 변환 완료 메일"이라고 한다. 그런데 메일은 Spring의 SMTP에서만 보내고, 워커용 API는 없다. 결정 사항도 "커밋 후 비동기 발송, 재시도 스케줄러 없음"이다. Spring은 워커가 DB를 바꾼 사실을 알 수 없다. JOB_FAILED는 수신자도 정의돼 있지 않다.
- **제안**:
  - (A, 권장) 워커가 완료 트랜잭션에서 notification_logs(PENDING)를 INSERT하고, Spring 발송 디스패처가 이를 가져가 보낸다. 이것이 "재시도 스케줄러 없음" 결정과 충돌하는지 팀 확인이 필요하다.
  - (B) 워커가 SMTP로 직접 보낸다. infra.md:25와 충돌한다.
- **영향**: 5단계 이후.

### 16. [중요] [상태 기계·제품] 되돌아갈 수 없는 상태 — openapi.yaml:950-952, 875, 1157, 2075
- **(a) CAPTURING 복귀 없음**: missingSeqs는 "1부터 마지막 순번 사이"(2075)만 검사하므로 책 끝쪽 누락은 통과한다. DAISY 검수나 관장 확인 단계에서 누락이나 흐린 사진을 발견해도 촬영 단계로 돌아갈 수 없다.
- **(b) 메타데이터 결정적 실패**: 메타데이터가 데이터 문제로 계속 실패하면 METADATA_RUNNING에서 멈춘다. 재처리해도 같으니 삭제 말고는 방법이 없다.
- **(c) COMPLETED 종착**: 완료 후에는 고칠 수 없다.
- **제안**: "주인이 METADATA_RUNNING(실패)이나 METADATA_REVIEW에서 CAPTURING으로 되돌리는" 단계 API를 둘지 팀이 결정한다. 새 엔드포인트라 승인이 필요하다. 두지 않으면 의도된 제약으로 명시한다.
- **영향**: 5단계 이후.

### 17. [중요] [제품 흐름] 관장이 승인 전에 실제 HWP 파일을 볼 수 없음 — openapi.yaml:1121, 1185, endpoints.yaml:74
- **근거**: "관장이 미리보기로 확인한 완성 파일 버전"(1121)이라고 하지만, 미리보기는 getMetadata로 그린다(endpoints.yaml:74). 파일 URL을 주는 export는 COMPLETED일 때만 된다(1185). getProject.latestBookFile에도 URL이 없다. 결국 HWP 변환 품질은 되돌릴 수 없는 COMPLETED 이후에야 확인된다.
- **제안**: FINAL_REVIEW 단계에서 관장과 주인에게 export(또는 미리보기 URL)를 허용한다. 명세 변경이라 확인이 필요하다.
- **영향**: 5단계 이후.

### 18. [중요] [권한·제품] 주인 단독 모델과 기관 범위 — openapi.yaml:487, 577, 837, 875, 915, ERD:118
- **(a) 주인 이탈**: 생산 작업은 전부 "주인만"이다. 주인 이전, 계정 비활성화, 역할 변경 API가 없어서 담당자가 떠나면 책 진행이 멈춘다.
- **(b) 예시와 권한 모순**: 충돌 예시의 정정자가 다른 사용자 "김호섭(id 9)"(915)이다. 주인만 정정할 수 있다는 규칙과 맞지 않고, 여러 사람 협업을 가정한 흔적으로 보인다.
- **(c) 기관 범위**: 관장과 관리자는 전체 프로젝트를 본다(487). org는 자유 문자열(ERD:118)이라, 여러 기관이 쓰면 A관 관장이 B관 책을 승인할 수 있다.
- **제안**: 단일 기관인지, 협업 범위가 어디까지인지를 4단계 권한 헬퍼를 만들기 전에 확정한다.
- **영향**: 4단계.

---

## 사소

**19. [사소] [인증] 비밀번호 64자 ↔ BCrypt 72바이트** — openapi.yaml:1565-1570
- 한글이나 이모지를 섞으면 72바이트를 넘는다. Spring Security 6.4.4 이상은 encode에서 예외를 던져 500이 된다. matches 동작은 추측이다.
- pattern을 `^[\x21-\x7E]{8,64}$`로 명시하면 해결된다.
- 영향: 3단계.

**20. [사소] [멱등성] 단계 API 중복 호출과 재전송**
- 두 번째 verify·build·approve는 409, 두 번째 DELETE는 404다. 앱·웹이 "이미 목표 상태면 성공"으로 해석하는 규칙을 문서화한다.
- 재촬영을 재전송하면 v(n+2)가 생기고 OCR 비용이 다시 든다.
- SEQ_DUPLICATE의 latest는 실패한 트랜잭션의 스냅샷(REPEATABLE READ)에서 읽으면 안 보일 수 있다. 롤백 후 새 트랜잭션에서 읽는다.
- 영향: 4~5단계.

**21. [사소] [명세 불일치] currentJob·processing 선택 규칙 모호** — openapi.yaml:1782, 1881
- "최신 1건이 PENDING/RUNNING/FAILED일 때만, DONE·CANCELED이면 null"로 명시한다.
- 영향: 4단계(getProject).

**22. [사소] [명세 불일치] book_files S3 키** — ERD:15 vs ERD:361
- 키 확장자가 `.hwpx`로 고정돼 있지만 format 값은 HWP일 수도 있다.

**23. [사소] [명세 불일치] 삭제된 프로젝트의 작업** — openapi.yaml:1349-1352, 1386
- 삭제 전에 FAILED가 된 작업을 retryJob하면 삭제된 책이 다시 큐에 들어간다.
- retryJob 조건과 stats·listJobs에서 삭제 프로젝트를 어떻게 다룰지 명시한다.

**24. [사소] [명세 불일치] editedByHuman 재실행 경로 없음** — openapi.yaml:1041 vs 1350
- "규칙을 다시 돌려도"라고 하지만 METADATA_REVIEW에서 규칙을 다시 돌릴 경로가 없다.

**25. [사소] [인증] 비밀번호 변경 후 액세스 토큰 30분 잔존**
- "모든 기기 로그아웃" 뒤에도 다른 기기의 액세스 토큰은 최대 30분 유효하다.
- 매 요청 DB를 조회하므로 iat와 비교하면 싸게 막을 수 있지만, 별도 컬럼이 필요하다(local_credentials.updated_at은 실패 횟수 갱신에도 바뀐다).

**26. [사소] [제품] 가입 이메일 미검증**
- 남의 이메일로 가입하면 진짜 주인이 EMAIL_DUPLICATE로 막힌다.
- 반려된 사용자는 같은 이메일로 다시 신청할 수 없다(ERD:117 UNIQUE).

**27. [사소] [인프라] 4GB EC2 한 대 운영**
- 이 한 대에서 `--build` 빌드와 서비스 4개가 같이 돈다. -Xmx와 mem_limit를 정한다.
- 썸네일은 디코딩 전에 픽셀 수 상한을 둔다(압축 폭탄 방지).
- seq 상한이 없어 오타 하나로 missingSeqs가 수만 개가 될 수 있다.

---

## 문제없다고 본 부분
- **DB 제약**: active_key 생성 컬럼 + UNIQUE, CHECK, page_images (id, page_id) 복합 외래키. 중복 등록 방지와 "같은 페이지 사진만" 연결을 DB가 보장한다. 8번(b) 주의사항만 지키면 된다.
- **워커 선점**: `FOR UPDATE SKIP LOCKED`는 단일 RDS와 워커 3종 구성에 적절하다.
- **폴링 부하**: 웹 한 명이 2.5초마다 쿼리 3개를 보내도 약 1.2qps라 db.t4g.micro와 CloudFront 무료 범위로 충분하다. 문제는 부하가 아니라 11번의 정확성이다.
- **스케줄러**: api 컨테이너가 하나라 중복 실행 위험이 없고, 조건부 UPDATE라 재진입해도 안전하다.
- **업로드 크기**: 10MB 업로드는 CloudFront 통과에 문제가 없다. 서버 설정만 7번(c)대로 하면 된다.
- **삭제**: 삭제 표시 + 같은 트랜잭션에서 작업 취소 + 모든 API 404 규칙.
- **권한 기술**: 쓰기 API 13개 모두 주인·관장·관리자 검사가 description에 적혀 있다(누락 없음).
- **인증 기본 규칙**: 로그인 실패 메시지 통일, 로그아웃 멱등(204), PATCH의 status 거부.
- **메일**: Gmail SMTP 587은 EC2의 25번 포트 제한과 무관하다.
- **엔드포인트 수**: 11 + 6 + 7 + 13 + health = 38로 CLAUDE.md 단계 구분과 일치한다.

---

## 핵심 트레이드오프
| 사안 | 선택지 | 장점 | 비용 |
|---|---|---|---|
| retryJob (2번) | max_attempts 증가 | 컬럼 변경 없음, 이력 연속 | 명세 1352 문구 변경 |
| | attempt_no를 job_attempts의 MAX+1로 계산 | jobs.attempts 의미 유지 | 워커 SQL이 복잡해짐 |
| 폴링 (11번) | 겹침 구간 + `>=` | 스키마 변경 없음 | 중복 수신(클라이언트가 덮어쓰기) |
| | datetime(3) | 유실 창이 줄어듦 | ERD 타입 변경 승인 필요, 커밋 지연 문제는 그대로 |
| 리프레시 회전 (14번) | 클라이언트 single-flight | 서버 변경 없음, 보안 유지 | 응답 유실은 여전히 재로그인 |
| | 서버 유예 창 | 모바일 사용성 향상 | 컬럼 추가 필요, 탈취 토큰 재사용 창 생김 |
| BUILD_DONE (15번) | notification_logs + Spring 디스패처 | 메일 발송 주체가 하나로 모임 | "재시도 스케줄러 없음" 결정 재검토 |
| | 워커 직접 SMTP | 서버 변경 없음 | 비밀값 분산, 인프라 문서와 충돌 |

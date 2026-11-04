# Claude Code 프롬프트 (순서대로 하나씩)

저장소 루트에서 `claude`를 실행하면 `CLAUDE.md`를 자동으로 읽는다. 아래 프롬프트를 **한 번에 하나씩** 보내고, 각 단계의 완료 기준을 직접 확인한 뒤 다음으로 넘어간다.

## 0. 시작 전 (사람이 할 일)

1. 이 묶음의 내용물(`CLAUDE.md`, `docs/`, `package.json`, `.gitignore`)을 저장소 루트에 넣고 커밋
2. Docker Desktop 실행 (docker compose용), JDK 21 설치 확인
3. `claude` 실행

## 1단계: 읽기와 계획 (코드 작성 금지)

```
CLAUDE.md와 docs/ 아래 문서(openapi.yaml, ALL_APIS.md, days_eye_erd.dbml, 인프라_변경_정리.md)를 전부 읽어.
읽고 나서 코드는 쓰지 말고 다음만 답해:
1) 이해한 서비스 흐름을 5줄로
2) CLAUDE.md의 1~4단계를 어떤 파일·클래스로 만들지 목록
3) 명세·ERD에서 애매하거나 서로 안 맞는 부분
```

답을 보고 애매한 부분이 있으면 여기서 정리한다.

## 2단계: 프로젝트 골격 + 로컬 환경

```
CLAUDE.md 작업 순서 1단계를 진행해.
- Spring Boot 프로젝트 생성 (Java 21, Gradle Groovy, Jar, application.yml, 패키지 com.dayseye.server, CLAUDE.md의 의존성 목록)
- docker-compose.yml: MySQL 8.4 (RustFS는 2단계에서 추가). 한 명령으로 뜨고 데이터는 볼륨에 유지
- application.yml을 local/prod 프로필로 분리. prod 값은 전부 환경변수, 기본값 없음
- Flyway V1__init.sql: docs/erd/days_eye_erd.dbml의 15개 테이블. 각 테이블 Note에 적힌 추가 제약(복합 외래키, active_key 생성 컬럼, CHECK)을 반드시 포함
- 시각은 UTC로 저장 (JDBC 연결 시간대 UTC), 모든 updated_at에 ON UPDATE CURRENT_TIMESTAMP
- V2__seed_admin.sql: 첫 ADMIN 계정 (비밀번호 해시는 환경변수)
- GET /api/v1/health (명세의 HealthResponse대로, DB 연결 확인 포함)
- docker-compose.prod.yml (api + worker 3개 자리, RDS·S3·SMTP는 환경변수, restart: always, 로그 회전 설정), .env.example (필요한 환경변수 이름만)
끝나면 docker compose up -d → ./gradlew bootRun → curl로 /api/v1/health 호출 결과와, DB에 생성된 테이블 15개 목록을 보여줘.
```

확인: `/health` 200, 테이블 15개, Flyway 로그에 V1·V2 적용.

## 3단계: 공통 모듈

```
CLAUDE.md 작업 순서 2단계(공통 모듈)를 진행해.
- 오류 응답 { code, message, fields } + 전역 예외 핸들러. 오류 코드는 openapi.yaml의 x-error-codes를 enum으로 옮기고 상태 코드·메시지를 그대로 사용
- 입력 검증 오류(@Valid)를 fields 배열로 변환
- JWT 발급·검증 필터 (액세스 30분), 리프레시 토큰 저장소(해시만 저장, 회전, 폐기)
- 권한 게이트: 역할(PRODUCER/FINAL_REVIEWER/ADMIN)과 승인 상태를 요청마다 DB에서 확인. 미승인은 /users/me, /users/me/password, /auth/logout만 허용하고 그 외 403 NOT_APPROVED, 반려는 모든 인증 API 403 ACCOUNT_REJECTED
- 정의되지 않은 경로·메서드는 404 NOT_FOUND JSON
- 요청 ID(MDC) JSON 로깅, 비밀번호·토큰 마스킹
- springdoc 설정: /api/swagger-ui.html, /api/v3/api-docs에서 명세와 같은 경로로 보이게 (운영에서도 CloudFront /api/*로 접근)
- 필터 단계 오류(JWT·승인 게이트·CloudFront 헤더)도 같은 ErrorResponse로, 인증 없는 API는 만료 토큰을 무시 (CLAUDE.md "구현 주의")
- S3 클라이언트 (local은 RustFS endpoint, docker compose에 RustFS와 버킷 생성용 AWS CLI 컨테이너 추가), presigned URL 5분 발급 유틸
- 메일 발송 인터페이스 (local 프로필은 로그 출력, prod는 Gmail SMTP). notification_logs에 받는 사람마다 기록, 커밋 후 비동기 발송, 실패 시 바로 최대 3회 재시도
- prod 프로필에서만 동작하는 CloudFront Origin 헤더 검증 필터 (헤더 값이 환경변수와 다르면 403, /api/v1/health는 제외)
단위 테스트: 예외 핸들러 응답 형식, JWT 만료, 승인 게이트.
```

확인: 없는 경로 호출 시 404 JSON, 토큰 없이 호출 시 401 JSON, 테스트 통과.

## 4단계: 인증·사용자 API 9개 (소셜 로그인 보류)

```
CLAUDE.md 작업 순서 3단계를 진행해. docs/api/openapi.yaml의 인증 7개(소셜 로그인 2개는 보류)·사용자 2개 API를 구현해.
각 API의 description(처리 규칙)을 그대로 따르고, 특히:
- 가입: 아이디·이메일 중복 409, 승인 대기 상태, 관리자 메일
- 로그인: 5회 연속 실패 시 10분 잠금(423), 반려 계정 403, 마지막 로그인 기록. 비밀번호 변경에서 현재 비밀번호를 틀린 것도 같은 횟수에 합산
- 토큰 재발급: 리프레시 토큰 회전, 폐기된 토큰이면 401
- 계정 복구: 코드는 용도별·1회용·5회 제한·10분 유효, 60초 내 재요청 429
- 동시성: 중복 가입은 DB 중복 제약으로 409, 실패 횟수·코드 사용·토큰 회전은 조건부 UPDATE (CLAUDE.md "확정된 구현 결정")
- 비밀번호 변경·재설정: 그 사용자의 리프레시 토큰 전부 폐기
통합 테스트(Testcontainers MySQL): 가입 → 로그인 → 내 정보 → 토큰 갱신 → 로그아웃 → 폐기된 토큰으로 갱신 시 401.
끝나면 /v3/api-docs 출력과 openapi.yaml의 인증 그룹을 경로·상태 코드·응답 필드 기준으로 비교한 표를 보여줘 (소셜 2개는 보류로 표시).
```

확인: Swagger에서 직접 가입·로그인 해보기. 비교 표에서 다른 항목이 없는지.

## 5단계: 프로젝트 API 6개

```
CLAUDE.md 작업 순서 4단계를 진행해. openapi.yaml의 프로젝트 API 6개를 구현해.
- 목록: PRODUCER는 자기 것만, FINAL_REVIEWER·ADMIN은 전체. 검색(프로젝트명·도서명·저자), 정렬 4종, 페이징, 진행률은 pages 상태 집계로 계산, 삭제된 프로젝트 제외
- 생성: PRODUCER만, 상태 CAPTURING
- 상세: pageCounts(상태 6개 전부 키 포함), currentJob, latestMetadataVersion, latestBookFile
- 수정: 주인만, 보낸 필드만, status 등 정의되지 않은 필드가 오면 400 INVALID_INPUT, COMPLETED면 409
- 삭제: deleted_at 기록, 진행 중 작업 CANCELED, COMPLETED는 ADMIN만
- 표지: multipart, jpg/png 매직 바이트·10MB 검사, RustFS 저장, presigned URL 응답
통합 테스트: 생성 → 목록 → 상세 → 수정(status 보내면 400) → 삭제 후 404.
끝나면 4단계와 같은 방식으로 명세 비교 표를 보여줘.
```

확인: 앱·웹 담당에게 로컬 서버 주소를 주고 실제 화면에서 로그인·프로젝트 생성이 되는지.

## 막혔을 때 쓰는 프롬프트

```
지금 구현한 {API 이름}이 openapi.yaml의 해당 항목과 다른 점을 전부 찾아서 표로 보여주고, 코드를 명세에 맞게 고쳐.
```

```
docs/erd/days_eye_erd.dbml의 {테이블} Note에 적힌 제약이 V1__init.sql에 전부 들어갔는지 확인하고 빠진 것을 추가해.
```

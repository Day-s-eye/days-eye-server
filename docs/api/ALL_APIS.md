# Days eye API 명세 v0.1.0 (전체 58개)

- 형식: OpenAPI 3.1.0 / 기본 경로: `/api/v1`
- openapi.yaml에서 자동 생성된 문서. 직접 고치지 말고 명세를 고친 뒤 다시 생성할 것

## 1. 공통 규칙

1. 기본 경로: /api/v1 (웹 호스팅 방식이 정해지면 servers 한 줄만 바꿔 /v1로 변경 가능)
2. 경로: 영역 이름으로 시작하고 복수형 사용 (/auth, /users, /projects, /books, /pages, /catalog, /admin), 경로 조각은 kebab-case.
   목록·생성은 상위 자원 아래(/projects/{projectId}/books, /books/{bookId}/pages), 하나를 다룰 때는 짧게(/books/{bookId}, /pages/{pageId}).
   상태를 바꾸는 단계 동작은 POST + 동작 이름(/books/{bookId}/build)으로 표현
3. 인증: Authorization: Bearer {액세스 토큰} (30분). 리프레시 토큰(14일)은 요청 본문으로 주고받고, 재발급마다 새로 발급
4. 권한: 비회원(NONE) / 로그인(LOGIN, 미승인 포함) / 제작 담당자(PRODUCER, 기관 담당자 한 명이 입력·검수·최종 승인을 모두 맡음) / 관리자(ADMIN, 데이즈아이 운영자).
   미승인 사용자는 GET·DELETE /users/me, PUT /users/me/password, POST /auth/logout만 가능 (그 외 403 NOT_APPROVED)
   탈퇴한 사용자의 액세스 토큰은 401 UNAUTHORIZED
   반려(REJECTED) 사용자는 인증이 필요한 모든 API에서 403 ACCOUNT_REJECTED (반려할 때 리프레시 토큰도 전부 폐기)
5. 성공 응답: 감싸지 않고 데이터를 그대로 반환. 단, 최상위는 항상 JSON 객체 (목록도 배열을 바로 주지 않고 객체에 담음)
6. 실패 응답: ErrorResponse { code, message, fields } 하나로 통일. 성공·실패는 HTTP 상태 코드로 구분.
   정의되지 않은 경로나 메서드로 호출하면 404 NOT_FOUND
7. 오류 코드: 대문자+밑줄 (예: LOGIN_ID_DUPLICATE). 모든 코드는 x-error-codes 목록에 등록
8. JSON: 이름은 camelCase, id는 숫자(int64), 값이 없으면 필드를 빼지 않고 null, 빈 목록은 []
9. 시각: ISO-8601, 시간대 포함, 서울 시간으로 응답 (예: 2026-10-06T14:30:00+09:00). DB에는 UTC로 저장
10. 목록 페이징: ?page=0&size=20 → { items, page, size, totalCount }. 책 한 권의 페이지 목록은 한 번에 반환
11. 파일 업로드: multipart/form-data, jpg·png, 10MB 이하 (확장자 + 매직 바이트 검사)
12. 이미지 전달: 응답에 5분 유효 presigned URL / 텍스트(md) 전달: JSON 본문에 그대로
13. 부분 수정(PATCH): 보낸 필드만 변경, null을 보내면 지움
14. 동시 수정: 요청에 baseVersion. 최신이 아니면 409 VERSION_CONFLICT + 최신본
15. 상태 변경: 수정 API로는 못 바꾸고 단계 API로만 (SVR-006 정해진 순서로만 변경). 진행 상태는 책마다 있다 (프로젝트는 여러 권의 묶음)
16. 워커: 워커용 API 없음 (워커는 DB에 직접 접근)

## 2. 오류 코드

| Status | Code | 메시지 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 400 | CODE_MISMATCH | 인증 코드가 일치하지 않습니다 |
| 400 | CODE_EXPIRED | 인증 코드가 만료되었습니다 |
| 400 | CODE_ATTEMPTS_EXCEEDED | 인증 코드 입력 횟수를 초과했습니다. 코드를 다시 받아주세요 |
| 400 | CURRENT_PASSWORD_MISMATCH | 현재 비밀번호가 일치하지 않습니다 |
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 |
| 401 | UNAUTHORIZED | 로그인이 필요합니다 |
| 401 | TOKEN_EXPIRED | 로그인이 만료되었습니다 |
| 401 | TOKEN_INVALID | 유효하지 않은 인증 정보입니다 |
| 401 | INVALID_CREDENTIALS | 아이디 또는 비밀번호가 일치하지 않습니다 |
| 401 | REFRESH_TOKEN_INVALID | 다시 로그인해 주세요 |
| 401 | SOCIAL_TOKEN_INVALID | 소셜 로그인 인증에 실패했습니다 |
| 401 | SIGNUP_TOKEN_INVALID | 가입 시간이 만료되었습니다. 소셜 로그인을 다시 진행해 주세요 |
| 403 | NOT_APPROVED | 관리자 승인 대기 중입니다 |
| 403 | FORBIDDEN | 권한이 없습니다 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 404 | NOT_FOUND | 요청한 대상을 찾을 수 없습니다 |
| 404 | EMAIL_NOT_FOUND | 등록되지 않은 이메일입니다 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 404 | JOB_NOT_FOUND | 작업을 찾을 수 없습니다 |
| 404 | BOOK_FILE_NOT_FOUND | 완성된 도서 파일이 없습니다 |
| 404 | CATALOG_BOOK_NOT_FOUND | 도서 정보를 찾을 수 없습니다 |
| 409 | VERSION_CONFLICT | 다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |
| 409 | LOGIN_ID_DUPLICATE | 이미 사용 중인 아이디입니다 |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 |
| 409 | SOCIAL_ALREADY_LINKED | 이미 가입된 소셜 계정입니다 |
| 409 | NO_LOCAL_ACCOUNT | 소셜 로그인으로 가입한 계정입니다 |
| 409 | SEQ_DUPLICATE | 이미 등록된 순번입니다. 사진을 바꾸려면 재촬영을 이용해 주세요 |
| 409 | REVIEW_NOT_READY | 교열이 끝나지 않은 페이지는 판정할 수 없습니다 |
| 409 | PAGES_NOT_VERIFIED | 검증이 끝나지 않은 페이지가 있습니다 |
| 409 | METADATA_NOT_READY | 메타데이터가 아직 만들어지지 않았습니다 |
| 409 | JOB_IN_PROGRESS | 이미 진행 중인 작업이 있습니다 |
| 409 | BOOK_FILE_CHANGED | 확인한 파일보다 새 파일이 있습니다. 다시 확인해 주세요 |
| 409 | NOT_COMPLETED | 최종 승인이 끝나지 않은 도서입니다 |
| 409 | ALREADY_PROCESSED | 이미 승인 또는 반려된 사용자입니다 |
| 409 | JOB_NOT_RETRYABLE | 다시 처리할 수 없는 작업입니다 |
| 409 | LAST_ADMIN | 승인된 관리자가 한 명도 남지 않게 됩니다. 다른 관리자를 먼저 지정해 주세요 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |
| 500 | INTERNAL_ERROR | 일시적인 오류가 발생했습니다 |
| 502 | CATALOG_API_ERROR | 도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요 |
| 503 | SERVICE_UNAVAILABLE | 서버가 준비되지 않았습니다 |
| 503 | CATALOG_NOT_CONFIGURED | 도서 검색을 사용할 수 없습니다. 직접 입력해 주세요 |
| 504 | CATALOG_API_TIMEOUT | 도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요 |

## 3. 전체 목록

### 인증 (10개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| signup | POST | `/api/v1/auth/signup` | NONE | APP | 아이디 회원가입 (승인 대기 상태) |
| socialSignup | POST | `/api/v1/auth/signup/social` | NONE | APP, WEB | 소셜 첫 가입 완료 (약관 동의·이름 입력) |
| login | POST | `/api/v1/auth/login` | NONE | APP, WEB | 아이디 로그인 |
| socialLogin | POST | `/api/v1/auth/social/{provider}` | NONE | APP, WEB | 구글·애플 로그인 (기존 회원은 토큰, 처음이면 가입 토큰) |
| appleSignInCallback | POST | `/api/v1/auth/apple/callback` | NONE | APP | Android 애플 로그인 결과를 앱으로 전달 (애플이 호출, 303) |
| refreshToken | POST | `/api/v1/auth/refresh` | NONE | APP, WEB | 액세스 토큰 재발급 |
| logout | POST | `/api/v1/auth/logout` | NONE | APP, WEB | 로그아웃 (리프레시 토큰 폐기) |
| sendEmailCode | POST | `/api/v1/auth/email-codes` | NONE | APP | 계정 복구 인증 코드 메일 발송 |
| findLoginId | POST | `/api/v1/auth/find-id` | NONE | APP | 아이디 찾기 (메일로 안내) |
| resetPassword | POST | `/api/v1/auth/reset-password` | NONE | APP | 비밀번호 재설정 |

### 사용자 (4개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| getMe | GET | `/api/v1/users/me` | LOGIN | APP, WEB | 내 정보·승인 상태 조회 |
| updateMe | PATCH | `/api/v1/users/me` | APPROVED | APP, WEB | 내 이름 수정 |
| changePassword | PUT | `/api/v1/users/me/password` | LOGIN | APP, WEB | 비밀번호 변경 (모든 기기 로그아웃) |
| withdraw | DELETE | `/api/v1/users/me` | LOGIN | APP, WEB | 회원 탈퇴 (비밀번호 또는 소셜 ID 토큰으로 본인 확인, 진행 중 책 삭제·완료 책 보존, 계정 익명화) |

### 프로젝트 (5개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| listProjects | GET | `/api/v1/projects` | PRODUCER, ADMIN | APP, WEB | 목록 (검색·정렬·책 수) |
| createProject | POST | `/api/v1/projects` | PRODUCER | APP, WEB | 생성 (책 없이 시작) |
| getProject | GET | `/api/v1/projects/{projectId}` | PRODUCER, ADMIN | APP, WEB | 상세 (책 목록·권별 상태·진행률) |
| updateProject | PATCH | `/api/v1/projects/{projectId}` | PRODUCER | APP, WEB | 프로젝트 이름 수정 |
| deleteProject | DELETE | `/api/v1/projects/{projectId}` | PRODUCER, ADMIN | APP, WEB | 프로젝트 삭제 (안의 책 전부, 완료 책이 있으면 관리자만) |

### 책 (8개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| createBook | POST | `/api/v1/projects/{projectId}/books` | PRODUCER | APP, WEB | 책 추가 (촬영 중 상태로 시작) |
| listBooks | GET | `/api/v1/projects/{projectId}/books` | PRODUCER, ADMIN | APP, WEB | 책 목록 (권별 상태·진행률) |
| getBook | GET | `/api/v1/books/{bookId}` | PRODUCER, ADMIN | APP, WEB | 책 상세 (상태별 페이지 수, 진행 중 작업, 최신 산출물) |
| updateBook | PATCH | `/api/v1/books/{bookId}` | PRODUCER | APP, WEB | 도서 정보 수정 |
| deleteBook | DELETE | `/api/v1/books/{bookId}` | PRODUCER, ADMIN | APP, WEB | 책 삭제 (삭제 표시 방식, 완료 도서는 관리자만) |
| uploadBookCover | PUT | `/api/v1/books/{bookId}/cover` | PRODUCER | WEB | 표지 이미지 업로드 |
| deleteBookCover | DELETE | `/api/v1/books/{bookId}/cover` | PRODUCER | WEB | 표지 이미지 삭제 (기본 표지로) |
| moveBooks | POST | `/api/v1/projects/{projectId}/books/move` | PRODUCER | WEB | 책을 다른 프로젝트로 옮기기 (여러 권 한 번에, 전부 또는 하나도 안 옮김) |

### 페이지 (6개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| uploadPage | POST | `/api/v1/books/{bookId}/pages` | PRODUCER | APP | 사진 업로드 → 페이지 생성·OCR 작업 등록 |
| listPages | GET | `/api/v1/books/{bookId}/pages` | PRODUCER, ADMIN | APP, WEB | 페이지 목록 (상태 필터, 재촬영 목록, 변경분 조회) |
| getPage | GET | `/api/v1/pages/{pageId}` | PRODUCER, ADMIN | APP, WEB | 페이지 상세 (원본 URL, OCR·교열·최신 텍스트, 처리 상태) |
| replacePageImage | PUT | `/api/v1/pages/{pageId}/image` | PRODUCER | APP | 재촬영 (사진 교체 → OCR 재등록) |
| deletePage | DELETE | `/api/v1/pages/{pageId}` | PRODUCER | APP | 사진 삭제 (실제 삭제, 뒤 순번 당김, 촬영 단계만) |
| movePage | POST | `/api/v1/pages/{pageId}/move` | PRODUCER | APP | 사진을 다른 책 맨 뒤로 옮기기 (원래 책 순번 당김, 촬영 단계만) |

### 검수 (3개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| reviewPage | POST | `/api/v1/pages/{pageId}/review` | PRODUCER | WEB | O / X(사진) / X(글자) 판정 |
| correctPageText | POST | `/api/v1/pages/{pageId}/texts` | PRODUCER | WEB | 텍스트 정정 (새 버전, 버전 충돌 검사) |
| listPageTexts | GET | `/api/v1/pages/{pageId}/texts` | PRODUCER, ADMIN | WEB | 텍스트 버전 이력 |

### 제작 (10개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| completeVerification | POST | `/api/v1/books/{bookId}/verify-complete` | PRODUCER | WEB | 검증 완료 → 메타데이터 작업 등록 |
| getMetadata | GET | `/api/v1/books/{bookId}/metadata` | PRODUCER, ADMIN | WEB | 최신 DAISY 구조 (블록 json) |
| updateMetadata | PUT | `/api/v1/books/{bookId}/metadata` | PRODUCER | WEB | DAISY 구조 수정 (새 버전, 버전 충돌 검사) |
| reviewPageStructure | POST | `/api/v1/pages/{pageId}/structure-review` | PRODUCER | WEB | 쪽 구조 확인·확인 해제 (구조 검수, 구조가 바뀐 쪽은 자동 해제) |
| listStructureReviews | GET | `/api/v1/books/{bookId}/structure-reviews` | PRODUCER, ADMIN | WEB | 책 전체 쪽의 구조 확인 조회 |
| buildBook | POST | `/api/v1/books/{bookId}/build` | PRODUCER | WEB | HWP 변환 작업 등록 (실패 시 재요청) |
| approveBook | POST | `/api/v1/books/{bookId}/final-approve` | PRODUCER | WEB | 최종 승인 → 완료 (주인) |
| returnToReview | POST | `/api/v1/books/{bookId}/return` | PRODUCER | WEB | 최종 확인에서 DAISY 검수로 복귀 (주인) |
| reopenBook | POST | `/api/v1/books/{bookId}/reopen` | PRODUCER | WEB | 완료한 책 다시 열기 → 구조 검수 (주인, 예전 파일·승인 기록 보존) |
| exportBook | GET | `/api/v1/books/{bookId}/export` | PRODUCER, ADMIN | WEB | 완성 파일 다운로드 URL + 다운로드 기록 |

### 도서 검색 (3개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| searchCatalogBooks | GET | `/api/v1/catalog/books` | PRODUCER, ADMIN | APP, WEB | 도서 정보 검색 (국립중앙도서관 ISBN 서지정보, 제목·ISBN) |
| getCatalogBook | GET | `/api/v1/catalog/books/{isbn}` | PRODUCER, ADMIN | APP, WEB | 도서 정보 상세 (ISBN 한 권, 목차 포함) |
| searchCatalogAlternatives | GET | `/api/v1/catalog/alternatives` | PRODUCER, ADMIN | APP, WEB | 이미 있는 점자·대체자료 찾기 (중복 제작 경고) |

### 공통 (1개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| healthCheck | GET | `/api/v1/health` | NONE | APP, WEB | 서버 상태 확인 (배포·모니터링용) |

### 관리자 (8개)

| Name | Method | Path | Auth | Client | 설명 |
| --- | --- | --- | --- | --- | --- |
| listUsersForApproval | GET | `/api/v1/admin/users` | ADMIN | WEB | 사용자 목록 (승인 상태·역할 필터) |
| approveUser | POST | `/api/v1/admin/users/{userId}/approve` | ADMIN | WEB | 가입 승인 (역할·소속 지정, 결과 메일) |
| rejectUser | POST | `/api/v1/admin/users/{userId}/reject` | ADMIN | WEB | 가입 반려 (사유, 결과 메일) |
| revokeUserApproval | POST | `/api/v1/admin/users/{userId}/revoke` | ADMIN | WEB | 승인 해제 (승인 대기로 되돌림, 토큰 폐기) |
| changeUserRole | PUT | `/api/v1/admin/users/{userId}/role` | ADMIN | WEB | 역할 변경 (관리자 지정·해제, 마지막 관리자 보호) |
| listJobs | GET | `/api/v1/admin/jobs` | ADMIN | WEB | 작업 목록 (실패 필터, 시도 이력) |
| retryJob | POST | `/api/v1/admin/jobs/{jobId}/retry` | ADMIN | WEB | 실패 작업 재처리 |
| getAdminStats | GET | `/api/v1/admin/stats` | ADMIN | WEB | 전체 현황 (사용자·책·작업 수) |

## 4. 상세

### 인증

#### signup

`POST /api/v1/auth/signup`

아이디 회원가입 (승인 대기 상태)

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-002, APP-002

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "loginId": string,  // 4-20 chars, a-z, 0-9
  "password": string,  // 8-64 chars, letters, digits, symbols
  "name": string,  // max 50
  "email": string(email),  // max 255
  "agreeTerms": true,
  "agreePrivacy": true,
}
```

##### Success Response
**201** 가입 완료 (승인 대기)
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 409 | LOGIN_ID_DUPLICATE | 이미 사용 중인 아이디입니다 (중복) |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 (중복) |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- users(PENDING) + local_credentials 행을 한 트랜잭션으로 생성하고, 승인된 관리자(ADMIN) 전원에게 승인 요청 메일을 보낸다
- (받는 사람마다 notification_logs 1행, 트랜잭션이 커밋된 뒤 발송).
- 토큰은 발급하지 않음 (가입 후 로그인 화면으로 이동, APP-002).
- 같은 아이디·이메일로 동시에 가입하면 하나만 성공하고 나머지는 409 (DB 중복 제약으로 판단).
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정. 관리자 메일 폭주 방지).

---

#### socialSignup

`POST /api/v1/auth/signup/social`

소셜 첫 가입 완료 (약관 동의·이름 입력)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-002

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "signupToken": string,  // valid 10 min
  "name": string,  // max 50
  "agreeTerms": true,
  "agreePrivacy": true,
}
```

##### Success Response
**201** 가입 완료 (승인 대기)
```json
{
  "accessToken": string,
  "accessTokenExpiresIn": number,  // seconds
  "refreshToken": string,
  "refreshTokenExpiresIn": number,  // seconds
  "user": MeResponse,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | SIGNUP_TOKEN_INVALID | 가입 시간이 만료되었습니다. 소셜 로그인을 다시 진행해 주세요 |
| 409 | SOCIAL_ALREADY_LINKED | 이미 가입된 소셜 계정입니다 |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 (중복) |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- signupToken(소셜 로그인의 SIGNUP_REQUIRED 응답, 10분)에 담긴 소셜 계정으로 가입.
- users(PENDING, 이메일은 제공자가 준 값) + social_accounts 생성, 승인된 관리자(ADMIN) 전원에게 승인 요청 메일. 바로 토큰 발급 (승인 대기 화면용).
- 아이디·비밀번호는 없다 (loginId null). 그 사이 같은 소셜 계정이 가입됐으면 409 SOCIAL_ALREADY_LINKED, 같은 이메일이 가입됐으면 409 EMAIL_DUPLICATE. 같은 IP 분당 20회.

##### Types
```
MeResponse {
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

---

#### login

`POST /api/v1/auth/login`

아이디 로그인

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-001, APP-001, WEB-001

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "loginId": string,  // max 50
  "password": string,  // max 64
}
```

##### Success Response
**200** 로그인 성공
```json
{
  "accessToken": string,
  "accessTokenExpiresIn": number,  // seconds
  "refreshToken": string,
  "refreshTokenExpiresIn": number,  // seconds
  "user": MeResponse,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | INVALID_CREDENTIALS | 아이디 또는 비밀번호가 일치하지 않습니다 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- 1) local_credentials에서 loginId로 찾음 → 2) locked_until 확인 → 3) BCrypt 대조 (실패 시 failed_login_count+1, 5회면 10분 잠금) → 4) 성공 시 실패 횟수 0, users.last_login_at 기록.
- 미승인(PENDING)도 토큰은 발급한다 (승인 대기 안내 화면용). 반려(REJECTED)는 403.
- 아이디가 없는 경우와 비밀번호가 틀린 경우는 같은 오류로 응답 (아이디 존재 여부 노출 방지).
- 잠금: 5번째로 틀린 응답부터 423. 잠긴 동안은 비밀번호가 맞아도 423이고, 10분이 지나면 실패 횟수를 0부터 다시 센다.
- 반려 여부는 비밀번호가 맞은 뒤에 확인한다 (틀린 비밀번호로 반려 여부를 알 수 없게).
- 실패 횟수는 동시에 여러 번 틀려도 빠짐없이 센다 (DB에서 직접 +1 또는 행 잠금).
- 없는 아이디도 BCrypt 비교를 한 번 돌려 응답 시간으로 아이디 존재가 드러나지 않게 한다.
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정).

##### Types
```
MeResponse {
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

---

#### socialLogin

`POST /api/v1/auth/social/{provider}`

구글·애플 로그인 (기존 회원은 토큰, 처음이면 가입 토큰)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-001, APP-001, WEB-001

##### URL Params
- `provider`: "google" | "apple"

##### Query Strings
None

##### Body
```json
{
  "idToken": string,
  "name": string,  // optional, max 50
}
```

##### Success Response
**200** 로그인 성공 또는 가입 필요
```json
{
  "result": "LOGGED_IN" | "SIGNUP_REQUIRED",
  "tokens": TokenResponse | null,
  "signupToken": string | null,  // valid 10 min
  "email": string | null,
  "name": string | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | SOCIAL_TOKEN_INVALID | 소셜 로그인 인증에 실패했습니다 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 (중복) |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- ID 토큰 확인: 서명(RS256, 제공자 공개키 목록), 발급자(구글 accounts.google.com, 애플 https://appleid.apple.com), 만료(60초 여유), 대상(aud)이 서버에 등록된 클라이언트 ID 중 하나인지.
- 구글 aud: 웹 클라이언트 ID(웹, Flutter의 serverClientId), iOS 클라이언트 ID (서버 설정 GOOGLE_CLIENT_IDS)
- 애플 aud: 앱 번들 ID(iOS), Services ID(웹·Android) (서버 설정 APPLE_CLIENT_IDS)
- 확인 후 sub로 social_accounts 조회.
- 있으면 로그인 → result=LOGGED_IN + 토큰
- 없고, 같은 이메일의 기존 사용자가 있으며 제공자가 이메일 인증을 보장하면(email_verified) 기존 계정에 연결 후 로그인. 보장하지 않으면 409 EMAIL_DUPLICATE
- 둘 다 없으면 result=SIGNUP_REQUIRED + 10분짜리 signupToken (약관 동의·이름 입력 화면으로). 이메일이 없거나 인증되지 않은 토큰은 401 SOCIAL_TOKEN_INVALID 애플은 이름을 첫 인증 때만 앱에 주므로, 앱이 받은 이름을 name으로 함께 보낸다 (가입 화면 기본값).
- 미승인 계정도 LOGGED_IN (승인 대기 화면으로, 아이디 로그인과 같음). 같은 IP 분당 20회.

##### Types
```
TokenResponse {
  "accessToken": string,
  "accessTokenExpiresIn": number,  // seconds
  "refreshToken": string,
  "refreshTokenExpiresIn": number,  // seconds
  "user": MeResponse,
}

MeResponse {
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

---

#### appleSignInCallback

`POST /api/v1/auth/apple/callback`

Android 애플 로그인 결과를 앱으로 전달 (애플이 호출, 303)

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-001

##### URL Params
None

##### Query Strings
None

##### Body
`application/x-www-form-urlencoded`
```json
{
  "code": string,  // optional
  "id_token": string,  // optional
  "state": string,  // optional
  "user": string,  // optional
  "error": string,  // optional
}
```

##### Success Response

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |

##### Memo
- Android에는 애플 로그인이 없어 앱(sign_in_with_apple)이 애플 웹 로그인을 연다. 애플은 로그인 결과를 이 주소로 form_post하고, 서버는 받은 값(code, id_token, state, user, error만)을 그대로 붙여 앱 주소로 303 보낸다:
- `intent://callback?{받은 값}#Intent;package={앱 패키지};scheme=signinwithapple;end`.
- 앱은 받은 id_token으로 POST /auth/social/{provider}(provider=apple)를 부른다 (aud는 Services ID). 서버는 이 단계에서 토큰을 확인·저장하지 않는다.
- 애플 개발자 계정의 Services ID Return URL에 이 주소(https://{도메인}/api/v1/auth/apple/callback)를 등록한다.
- JSON이 아닌 요청·응답을 쓰는 유일한 API (애플이 정한 형식).

---

#### refreshToken

`POST /api/v1/auth/refresh`

액세스 토큰 재발급

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-004, WEB-001

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "refreshToken": string,
}
```

##### Success Response
**200** 재발급 성공
```json
{
  "accessToken": string,
  "accessTokenExpiresIn": number,  // seconds
  "refreshToken": string,
  "refreshTokenExpiresIn": number,  // seconds
  "user": MeResponse,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | REFRESH_TOKEN_INVALID | 다시 로그인해 주세요 |

##### Memo
- refresh_tokens에서 token_hash로 찾아 만료·폐기 여부 확인.
- 성공 시 기존 리프레시 토큰은 폐기하고 새로 발급 (토큰 회전).

##### Types
```
MeResponse {
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

---

#### logout

`POST /api/v1/auth/logout`

로그아웃 (리프레시 토큰 폐기)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-004, APP-009, WEB-002

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "refreshToken": string,
}
```

##### Success Response
**204** 로그아웃 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |

##### Memo
- 해당 리프레시 토큰만 폐기 (다른 기기 로그인은 유지).
- 액세스 토큰이 만료된 상태에서도 로그아웃할 수 있도록 인증 헤더는 요구하지 않음.
- 이미 폐기된 토큰이어도 204 (여러 번 눌러도 같은 결과).

---

#### sendEmailCode

`POST /api/v1/auth/email-codes`

계정 복구 인증 코드 메일 발송

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-003, SVR-017, APP-003

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "email": string(email),  // max 255
  "purpose": "FIND_ID" | "RESET_PW",
}
```

##### Success Response
**202** 발송 요청 완료
```json
{
  "expiresIn": number,  // seconds
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 404 | EMAIL_NOT_FOUND | 등록되지 않은 이메일입니다 |
| 409 | NO_LOCAL_ACCOUNT | 소셜 로그인으로 가입한 계정입니다 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- 6자리 코드를 만들어 해시만 email_codes에 저장하고 메일 발송. 유효시간 10분.
- 같은 이메일·용도로 60초 안에 다시 요청하면 429 (동시에 요청해도 코드는 하나만 발급).
- 같은 이메일로 최근 24시간 동안 10회를 넘게 발급하면 429 (용도 합산. 코드 무작위 대입과 메일 한도 소진 방지).
- 같은 IP에서 1분에 20회를 넘게 요청해도 429 (서버 메모리 기준, 값은 설정으로 조정).
- 소셜 전용 가입자는 찾을 아이디·재설정할 비밀번호가 없으므로 409 NO_LOCAL_ACCOUNT.

---

#### findLoginId

`POST /api/v1/auth/find-id`

아이디 찾기 (메일로 안내)

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-003, APP-003

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "email": string(email),  // max 255
  "code": string,
}
```

##### Success Response
**200** 아이디 안내 메일 발송 완료
```json
{
  "maskedLoginId": string,  // e.g. hon****
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CODE_MISMATCH | 인증 코드가 일치하지 않습니다 |
| 400 | CODE_EXPIRED | 인증 코드가 만료되었습니다 |
| 400 | CODE_ATTEMPTS_EXCEEDED | 인증 코드 입력 횟수를 초과했습니다. 코드를 다시 받아주세요 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- 코드 확인 후 아이디 전체는 메일로 보내고(SVR-003 완료 조건), 화면에는 가린 아이디만 보여준다.
- 코드 규칙: 이 API의 용도(FIND_ID)로 발급된 코드 중 가장 최근 것만 유효 (다른 용도 코드는 CODE_MISMATCH).
- 사용하면 used_at을 기록해 다시 쓸 수 없음 (동시에 제출해도 한 번만 사용됨). 틀리면 attempt_count+1.
- 틀린 입력 5회까지는 CODE_MISMATCH, 그 뒤로는 맞아도 CODE_ATTEMPTS_EXCEEDED (코드를 다시 받아야 함).
- 코드가 없거나 이미 쓴 코드면 CODE_MISMATCH, 10분이 지났으면 CODE_EXPIRED.
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정).

---

#### resetPassword

`POST /api/v1/auth/reset-password`

비밀번호 재설정

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-003, APP-003

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "email": string(email),  // max 255
  "code": string,
  "newPassword": string,  // 8-64 chars, letters, digits, symbols
}
```

##### Success Response
**204** 변경 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CODE_MISMATCH | 인증 코드가 일치하지 않습니다 |
| 400 | CODE_EXPIRED | 인증 코드가 만료되었습니다 |
| 400 | CODE_ATTEMPTS_EXCEEDED | 인증 코드 입력 횟수를 초과했습니다. 코드를 다시 받아주세요 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

##### Memo
- 새 비밀번호 규칙 확인(입력 검증 단계, 코드 시도 횟수를 세지 않음) → 코드 확인 → password_hash 변경 → 잠금·실패 횟수 초기화 → 그 사용자의 리프레시 토큰 전부 폐기 (모든 기기 로그아웃, 7.3).
- 코드 규칙: 이 API의 용도(RESET_PW)로 발급된 코드 중 가장 최근 것만 유효 (다른 용도 코드는 CODE_MISMATCH).
- 사용하면 used_at을 기록해 다시 쓸 수 없음 (동시에 제출해도 한 번만 사용됨). 틀리면 attempt_count+1.
- 틀린 입력 5회까지는 CODE_MISMATCH, 그 뒤로는 맞아도 CODE_ATTEMPTS_EXCEEDED (코드를 다시 받아야 함).
- 코드가 없거나 이미 쓴 코드면 CODE_MISMATCH, 10분이 지났으면 CODE_EXPIRED.
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정).

---

### 사용자

#### getMe

`GET /api/v1/users/me`

내 정보·승인 상태 조회

- **Auth**: LOGIN
- **Client**: APP, WEB
- **Requirements**: SVR-001, APP-009, WEB-001

##### URL Params
None

##### Query Strings
None

##### Body
None

##### Success Response
**200** 내 정보
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |

##### Memo
- 미승인 사용자도 호출 가능. 앱·웹은 approvalStatus로 승인 대기 화면을 보여준다. 반려된 사용자는 403 ACCOUNT_REJECTED.

---

#### updateMe

`PATCH /api/v1/users/me`

내 이름 수정

- **Auth**: APPROVED
- **Client**: APP, WEB
- **Requirements**: SVR-001

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "name": string,  // optional, max 50
}
```

##### Success Response
**200** 수정한 내 정보
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

##### Memo
- 승인된 사용자만 (미승인은 403 NOT_APPROVED). 바꿀 수 있는 것은 이름뿐이다.
- 앞뒤 공백은 지우고 저장한다. 비우거나 null이면 400.
- 이메일·소속·역할은 바꾸지 않는다 (이메일 변경은 인증 절차가 필요해 보류, 소속·역할은 관리자가 정함).
- 정의되지 않은 필드를 보내면 무시하지 않고 400 INVALID_INPUT으로 거부한다.
- 웹 설정 화면용으로 팀 합의로 추가함 (2026-12-01).

---

#### changePassword

`PUT /api/v1/users/me/password`

비밀번호 변경 (모든 기기 로그아웃)

- **Auth**: LOGIN
- **Client**: APP, WEB
- **Requirements**: SVR-004, APP-009

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "currentPassword": string,  // max 64
  "newPassword": string,  // 8-64 chars, letters, digits, symbols
}
```

##### Success Response
**204** 변경 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CURRENT_PASSWORD_MISMATCH | 현재 비밀번호가 일치하지 않습니다 (불일치) |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (8~64자, 영문·숫자·특수문자 포함) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 409 | NO_LOCAL_ACCOUNT | 소셜 로그인으로 가입한 계정입니다 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |

##### Memo
- 현재 비밀번호 확인 후 새 비밀번호로 교체. 이 사용자의 리프레시 토큰 전부 폐기 → 다시 로그인 필요.
- 현재 비밀번호가 틀리면 로그인 실패 횟수에 합산한다 (5번째로 틀린 응답부터 423, 10분 잠금).
- 액세스 토큰을 가진 사람이 현재 비밀번호를 무작위로 맞혀 보는 것을 막기 위함.
- 잠긴 동안은 현재 비밀번호가 맞아도 423이고, 로그인도 423 (로그인 실패로 잠긴 경우도 같음).
- 이미 발급된 액세스 토큰은 만료(최대 30분)까지 유효하다. 반려된 사용자는 403 ACCOUNT_REJECTED.

---

#### withdraw

`DELETE /api/v1/users/me`

회원 탈퇴 (비밀번호 또는 소셜 ID 토큰으로 본인 확인, 진행 중 책 삭제·완료 책 보존, 계정 익명화)

- **Auth**: LOGIN
- **Client**: APP, WEB
- **Requirements**: SVR-001

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "password": string,  // optional, max 64
  "idToken": string,  // optional, max 8192
}
```

##### Success Response
**204** 탈퇴 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CURRENT_PASSWORD_MISMATCH | 현재 비밀번호가 일치하지 않습니다 (불일치) |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (필수 항목입니다 / 본인 확인 실패) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 409 | LAST_ADMIN | 승인된 관리자가 한 명도 남지 않게 됩니다. 다른 관리자를 먼저 지정해 주세요 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |

##### Memo
- 미승인 사용자도 호출 가능 (가입 신청 취소). 반려된 사용자는 403 ACCOUNT_REJECTED.
- 본인을 다시 확인한다.
- 아이디 계정(소셜을 연결했어도): password 필수. 틀리면 400 CURRENT_PASSWORD_MISMATCH이고 로그인 실패 횟수에 합산한다 (5번째로 틀린 응답부터 423, 10분 잠금)
- 소셜로만 가입한 계정: idToken 필수 (앱·웹이 구글·애플 로그인을 다시 해서 받은 ID 토큰). 서명·만료·대상을 확인하고 내 계정에 연결된 소셜 계정이어야 한다. 아니면 400 INVALID_INPUT (fields idToken)
- 승인된 관리자가 본인 한 명뿐이면 409 LAST_ADMIN (운영자가 없어지지 않게).
- 한 트랜잭션으로:
- 1. 내 프로젝트의 완료되지 않은 책은 삭제 표시하고 대기·진행 중 작업을 CANCELED로. 완료(COMPLETED)된 책과 완료했다가 다시 연(reopen) 책은 도서관 자산이라 남기고 관리자가 계속 볼 수 있다. 남은 책이 없는 프로젝트는 삭제 표시 2. 계정을 익명으로: 이름 '탈퇴한 사용자', 이메일 withdrawn-{id}@deleted.invalid, 소속 null, withdrawn_at 기록. 보낸 메일 기록(notification_logs)의 내 주소도 같은 익명 주소로 3. 로그인 수단(아이디·비밀번호, 소셜 연결)과 인증 코드 기록을 지우고 리프레시 토큰을 전부 폐기
- 탈퇴한 뒤에는 남은 액세스 토큰으로 호출해도 401 UNAUTHORIZED, 로그인은 아이디가 없는 것과 같다 (401 INVALID_CREDENTIALS).
- 같은 아이디·이메일로 바로 다시 가입할 수 있다 (새 계정, 다시 승인 필요).
- 앱스토어 심사 기준(앱 안에서 계정 삭제)을 위한 기능. 요구사항명세서에 없는 기능을 팀 합의로 추가함 (2026-11-27).

---

### 프로젝트

#### listProjects

`GET /api/v1/projects`

목록 (검색·정렬·책 수)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-003

##### URL Params
None

##### Query Strings
- `q`: string
- `sort`: "updatedAt" | "createdAt" | "name" (default updatedAt)
- `order`: "desc" | "asc" (default desc)
- `page`: number (default 0)
- `size`: number (default 20)

##### Body
None

##### Success Response
**200** 프로젝트 목록
```json
{
  "items": ProjectSummary[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

##### Memo
- 프로젝트는 여러 권을 묶는 단위다 (예: 시리즈, 기증 묶음). 진행 상태·진행률은 책마다 있다 (책 목록·상세에서 확인).
- 조회 범위: 제작 담당자(PRODUCER)는 자기 프로젝트만, 관리자(ADMIN)는 전체.
- 1차는 단일 기관 운영을 전제로 한다 (여러 기관이 쓰게 되면 소속 기관 기준으로 범위를 좁혀야 함).
- 프로젝트가 없거나 검색 결과가 없으면 404가 아니라 200 + items: [] (WEB-003 '프로젝트가 없는 경우'는 화면에서 안내).
- 삭제된 프로젝트(deleted_at 있음)는 제외한다. bookCount·completedBookCount도 삭제된 책은 세지 않는다.

##### Types
```
ProjectSummary {
  "id": number,
  "name": string,
  "bookCount": number,
  "completedBookCount": number,
  "owner": { "id": number, "name": string },
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
}
```

---

#### createProject

`POST /api/v1/projects`

생성 (책 없이 시작)

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

##### URL Params
None

##### Query Strings
None

##### Body
```json
{
  "name": string,  // max 100
}
```

##### Success Response
**201** 생성 완료
```json
{
  "id": number,
  "name": string,
  "bookCount": number,
  "completedBookCount": number,
  "owner": { "id": number, "name": string },
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "books": BookSummary[],
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

##### Memo
- 제작 담당자만. 요청자가 주인(owner)이 된다.
- 책은 들어 있지 않은 채로 만들어진다. 책은 책 추가 API(POST /projects/{projectId}/books)로 넣는다.

##### Types
```
BookSummary {
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
}

BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}
```

---

#### getProject

`GET /api/v1/projects/{projectId}`

상세 (책 목록·권별 상태·진행률)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-004

##### URL Params
- `projectId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 프로젝트 상세
```json
{
  "id": number,
  "name": string,
  "bookCount": number,
  "completedBookCount": number,
  "owner": { "id": number, "name": string },
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "books": BookSummary[],
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

##### Memo
- 주인, 관리자만 조회 가능 (그 외 403).
- 그 안의 책 목록(추가한 순서)을 권별 상태·진행률과 함께 준다. 책 하나의 자세한 정보는 책 상세 API로.
- 삭제된 프로젝트는 404 PROJECT_NOT_FOUND. 그 아래 책·페이지도 각 API에서 404.

##### Types
```
BookSummary {
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
}

BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}
```

---

#### updateProject

`PATCH /api/v1/projects/{projectId}`

프로젝트 이름 수정

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-005

##### URL Params
- `projectId`: number

##### Query Strings
None

##### Body
```json
{
  "name": string,  // optional, max 100
}
```

##### Success Response
**200** 수정 완료
```json
{
  "id": number,
  "name": string,
  "bookCount": number,
  "completedBookCount": number,
  "owner": { "id": number, "name": string },
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "books": BookSummary[],
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

##### Memo
- 주인만. 도서 정보(제목·저자 등)는 책 수정 API에서 바꾼다.
- 정의되지 않은 필드를 보내면 무시하지 않고 400 INVALID_INPUT으로 거부한다.

##### Types
```
BookSummary {
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
}

BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}
```

---

#### deleteProject

`DELETE /api/v1/projects/{projectId}`

프로젝트 삭제 (안의 책 전부, 완료 책이 있으면 관리자만)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, WEB-008

##### URL Params
- `projectId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**204** 삭제 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (완료된 책이 있는 프로젝트는 관리자만 삭제할 수 있습니다) |

##### Memo
- 주인 또는 관리자. 완료(COMPLETED)된 책이나 완료했다가 다시 연(reopen) 책이 하나라도 있으면 관리자만 삭제할 수 있다 (주인이 요청하면 409 INVALID_STATE). 완성본은 도서관 자산이라 실수로 지우지 않게 하려는 것.
- 실제로 지우지 않고 projects.deleted_at에 시각만 기록한다 (삭제 표시 방식). 이력(다운로드 기록, 작업 시도 이력)은 남고, 필요하면 관리자가 DB에서 복구할 수 있다.
- 한 트랜잭션으로: deleted_at 기록 → 이 프로젝트의 모든 책의 대기·진행 중 작업을 CANCELED로 (끝나지 않은 시도 이력 job_attempts도 CANCELED로 닫음). 늦게 끝난 워커 결과는 완료 보고 규칙(아직 내 작업인지 확인)으로 버려진다.
- 삭제 후에는 이 프로젝트와 그 아래 책·페이지를 모든 API가 없는 것으로 취급한다 (목록에서 제외, 조회는 404).
- S3 파일은 바로 지우지 않는다 (정리 시점은 인프라 단계에서 결정).
- 요구사항명세서 SVR-006에 없는 기능을 팀 합의로 추가함.

---

### 책

#### createBook

`POST /api/v1/projects/{projectId}/books`

책 추가 (촬영 중 상태로 시작)

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

##### URL Params
- `projectId`: number

##### Query Strings
None

##### Body
```json
{
  "title": string,  // max 255
  "author": string,  // optional, max 255
  "publisher": string,  // optional, max 255
  "isbn": string,  // optional, max 20
  "publishYear": number,  // optional, 1000-2100
}
```

##### Success Response
**201** 추가 완료
```json
{
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "projectName": string,
  "owner": { "id": number, "name": string },
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": BookJob | null,
  "latestMetadataVersion": number | null,
  "latestBookFile": {
    "version": number,
    "format": "HWP" | "HWPX",
    "createdAt": string(datetime),
  } | null,
  "finalApprovedBy": { "id": number, "name": string } | null,
  "finalApprovedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

##### Memo
- 주인만. 상태는 CAPTURING(촬영 중)으로 시작한다.
- 한 프로젝트에 넣을 수 있는 책 수는 제한하지 않는다.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### listBooks

`GET /api/v1/projects/{projectId}/books`

책 목록 (권별 상태·진행률)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-003

##### URL Params
- `projectId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 책 목록
```json
{
  "items": BookSummary[],
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

##### Memo
- 주인, 관리자. 추가한 순서로 전부 반환 (페이징 없음). 삭제된 책은 제외.
- 책이 없으면 200 + items: [] (앱은 책 추가 안내).

##### Types
```
BookSummary {
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
}

BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}
```

---

#### getBook

`GET /api/v1/books/{bookId}`

책 상세 (상태별 페이지 수, 진행 중 작업, 최신 산출물)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-004

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 책 상세
```json
{
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "projectName": string,
  "owner": { "id": number, "name": string },
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": BookJob | null,
  "latestMetadataVersion": number | null,
  "latestBookFile": {
    "version": number,
    "format": "HWP" | "HWPX",
    "createdAt": string(datetime),
  } | null,
  "finalApprovedBy": { "id": number, "name": string } | null,
  "finalApprovedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

##### Memo
- 주인(프로젝트 주인), 관리자만 조회 가능 (그 외 403).
- 페이지 상태별 개수, 진행 중인 책 단위 작업(메타데이터·HWP 변환), 최신 메타데이터·완성 파일 정보를 함께 준다.
- 웹은 이 정보로 지금 어느 검수 화면으로 갈 수 있는지 정한다 (WEB-004).
- 검수 이어서 진행: pageCounts.PROOF_DONE 또는 CORRECTION_PENDING이 있으면 페이지 목록 API(status 필터, 순번 순)에서 첫 페이지로 이동한다.
- 삭제된 책, 삭제된 프로젝트의 책은 404 BOOK_NOT_FOUND. 그 아래 페이지도 페이지 API에서 404.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### updateBook

`PATCH /api/v1/books/{bookId}`

도서 정보 수정

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-005

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
```json
{
  "title": string,  // optional, max 255
  "author": string | null,  // optional, max 255
  "publisher": string | null,  // optional, max 255
  "isbn": string | null,  // optional, max 20
  "publishYear": number | null,  // optional, 1000-2100
}
```

##### Success Response
**200** 수정 완료
```json
{
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "projectName": string,
  "owner": { "id": number, "name": string },
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": BookJob | null,
  "latestMetadataVersion": number | null,
  "latestBookFile": {
    "version": number,
    "format": "HWP" | "HWPX",
    "createdAt": string(datetime),
  } | null,
  "finalApprovedBy": { "id": number, "name": string } | null,
  "finalApprovedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (ISBN 형식이 아닙니다 / 상태는 수정할 수 없습니다. 단계별 API를 사용하세요) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 보낸 필드만 바뀐다 (선택 항목은 null을 보내면 지움).
- 상태는 여기서 바꿀 수 없고 각 단계 API로만 바뀐다 (SVR-006). status처럼 정의되지 않은 필드를 보내면 무시하지 않고 400 INVALID_INPUT으로 거부한다 (잘못된 상태 변경 안내).
- 완료(COMPLETED)된 책은 수정 불가 (409 INVALID_STATE).
- 참고: 메타데이터 생성(검증 완료) 이후 바꾼 도서 정보는 이미 만든 서지 정보에 자동 반영되지 않는다.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### deleteBook

`DELETE /api/v1/books/{bookId}`

책 삭제 (삭제 표시 방식, 완료 도서는 관리자만)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, WEB-008

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**204** 삭제 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (완료된 도서는 관리자만 삭제할 수 있습니다) |

##### Memo
- 주인 또는 관리자. 완료(COMPLETED)된 책과, 완료했다가 다시 열어(reopen) 고치는 중인 책은 관리자만 삭제할 수 있다 (주인이 요청하면 409 INVALID_STATE).
- 실제로 지우지 않고 books.deleted_at에 시각만 기록하고, 같은 트랜잭션에서 이 책의 대기·진행 중 작업을 CANCELED로 (시도 이력도 CANCELED로 닫음).
- 삭제 후에는 이 책과 그 아래 페이지를 모든 API가 없는 것으로 취급한다. 프로젝트는 남는다 (책이 0권이 돼도).

---

#### uploadBookCover

`PUT /api/v1/books/{bookId}/cover`

표지 이미지 업로드

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: WEB-005

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
`multipart/form-data`
```json
{
  "image": file,
}
```

##### Success Response
**200** 업로드 완료
```json
{
  "coverUrl": string(url),  // presigned, 5 min
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 (jpg, png만 가능 (10MB 이하)) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. jpg/png, 10MB 이하 (확장자와 매직 바이트로 검사).
- 기존 표지는 교체. S3 키는 books.cover_key에 저장.
- 완료(COMPLETED)된 책은 409 INVALID_STATE.

---

#### deleteBookCover

`DELETE /api/v1/books/{bookId}/cover`

표지 이미지 삭제 (기본 표지로)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: WEB-005

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**204** 삭제 완료 (표지가 없었어도)

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 잘못 올린 표지를 지우고 기본 표지로 돌린다 (coverUrl이 null이 됨). 2026-12-09 추가.
- 표지가 없어도 204 (같은 요청을 다시 보내도 됨). S3 파일은 커밋된 뒤에 지운다.
- 완료(COMPLETED)된 책은 409 INVALID_STATE (표지 교체와 같은 규칙).

---

#### moveBooks

`POST /api/v1/projects/{projectId}/books/move`

책을 다른 프로젝트로 옮기기 (여러 권 한 번에, 전부 또는 하나도 안 옮김)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-006, WEB-003

##### URL Params
- `projectId`: number

##### Query Strings
None

##### Body
```json
{
  "bookIds": number[],
}
```

##### Success Response
**204** 옮김 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

##### Memo
- 주인만. 옮길 책과 받을 프로젝트(경로의 projectId)가 모두 요청한 사람의 것이어야 한다 (아니면 403 FORBIDDEN).
- 책의 진행 상태와 관계없이 옮길 수 있다. 페이지·작업·메타데이터·완성 파일은 책에 붙어 있어 그대로 따라간다.
- 전부 옮기거나 하나도 옮기지 않는다. 받을 프로젝트가 없거나 삭제됐으면 404 PROJECT_NOT_FOUND, 옮길 책 중 하나라도 없거나 삭제됐으면 404 BOOK_NOT_FOUND.
- 이미 받을 프로젝트에 있는 책은 그대로 둔다 (오류 아님). 책이 빠진 프로젝트는 0권이 돼도 남는다.
- 잠금: 관련 프로젝트 행을 id 순으로 → 책 행을 id 순으로 (동시 요청끼리 엇갈리지 않게).
- 되돌리기는 원래 프로젝트를 경로에 넣어 같은 API를 다시 부른다.

---

### 페이지

#### uploadPage

`POST /api/v1/books/{bookId}/pages`

사진 업로드 → 페이지 생성·OCR 작업 등록

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-007, SVR-018, APP-005

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
`multipart/form-data`
```json
{
  "seq": number,  // capture order
  "captureMode": "SINGLE" | "DOUBLE",
  "image": file,
  "clientRef": string,  // optional, max 64
}
```

##### Success Response
**200** 같은 clientRef로 이미 저장된 사진 (다시 저장하지 않음)
```json
{
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}
```
**201** 업로드 완료 (OCR 대기)
```json
{
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 (jpg, png만 가능 (10MB 이하)) |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (1 이상이어야 합니다) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | SEQ_DUPLICATE | 이미 등록된 순번입니다. 사진을 바꾸려면 재촬영을 이용해 주세요 (중복) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 CAPTURING(촬영·검수 중)일 때만 (그 외 409 INVALID_STATE).
- 형식·크기 검사(jpg/png 매직 바이트, 10MB) → S3 저장 → 한 트랜잭션으로 페이지 생성, 사진 v1 추가, 현재 사진 연결, OCR 작업 등록 (SVR-018 저장과 함께 등록).
- S3 저장이나 DB 저장이 실패하면 페이지와 작업을 만들지 않는다 (재시도 가능).
- 같은 순번이 이미 있으면 409 SEQ_DUPLICATE + 이미 있는 페이지 정보. 앱은 재전송한 사진이 이미 저장된 것인지 이 정보로 판단한다 (업로드 재시도 시 중복 방지).
- 2쪽 촬영(DOUBLE)은 앱이 잘라서 순번을 이어 두 번 보낸다 (페이지 2개).
- 응답을 못 받았을 때를 위한 clientRef (선택, 2026-12-02): 앱이 사진마다 고유 ID(UUID 권장)를 만들어 보내면 사진과 함께 저장한다.
- 같은 사람이 같은 ID로 다시 보내면 새로 저장하지 않고 200 + 저장된 페이지(지금 상태)를 돌려준다 (이때는 순번·단계 검사도 하지 않음).
- 사진을 다시 보내지 않고 확인하려면 페이지 목록에서 clientRef로 찾는다 (없으면 저장되지 않은 것).
- 같은 ID가 다른 책의 사진이면 409 INVALID_STATE (fields: clientRef).

##### Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### listPages

`GET /api/v1/books/{bookId}/pages`

페이지 목록 (상태 필터, 재촬영 목록, 변경분 조회)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-008, SVR-010, APP-006, WEB-009

##### URL Params
- `bookId`: number

##### Query Strings
- `status`: PageStatus[]
- `updatedSince`: string(datetime) (returns changed pages only)

##### Body
None

##### Success Response
**200** 페이지 목록. 페이지가 없으면 items가 빈 배열 (앱은 촬영 안내)
```json
{
  "items": PageSummary[],
  "progress": Progress,
  "serverTime": string(datetime),  // send as updatedSince next time
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

##### Memo
- 주인, 관리자. 순번 순으로 전부 반환 (책 한 권은 페이징 없음).
- status로 거르기: 재촬영 목록은 status=RETAKE_REQUESTED (SVR-010), 검수 대기는 status=PROOF_DONE.
- 실시간 반영(3.2.3, 2초): 웹은 2~3초마다 updatedSince=직전 응답의 serverTime으로 호출해 바뀐 페이지만 받는다.
- 진행률(progress)은 updatedSince와 관계없이 항상 책 전체 기준.
- 서버 규칙: 페이지의 OCR·교열 작업이 실패해도 pages.updated_at을 갱신해, 폴링하는 화면이 실패를 알 수 있게 한다.

##### Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageSummary {
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### getPage

`GET /api/v1/pages/{pageId}`

페이지 상세 (원본 URL, OCR·교열·최신 텍스트, 처리 상태)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-009, APP-007, WEB-009, WEB-010, WEB-011

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 페이지 상세
```json
{
  "id": number,
  "bookId": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "reviewedBy": { "id": number, "name": string } | null,
  "reviewedAt": string(datetime) | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "image": PageImage,
  "ocrText": TextVersion | null,
  "proofText": TextVersion | null,
  "latestText": TextVersion | null,  // use its version as baseVersion
  "processing": PageJob | null,  // job in progress or last failed
  "prevPageId": number | null,  // previous page by seq
  "nextPageId": number | null,  // next page by seq
  "wordConfidences": WordConfidence[],
  "updatedAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |

##### Memo
- 주인, 관리자. 항상 현재 사진 기준의 최신 결과를 준다 (SVR-009). 재촬영 전 사진의 텍스트는 이력 API로만 보인다.
- 결과가 아직 없으면 해당 텍스트는 null이고 processing에 작업 상태(대기·진행 중·실패)가 담긴다 (SVR-009 결과 미생성 시 처리 상태 안내).
- prevPageId·nextPageId로 검수 화면에서 앞뒤 페이지로 바로 이동 (WEB-009).
- wordConfidences: OCR이 확신하지 못한 낱말을 표시하기 위한 낱말별 신뢰도. 현재 사진의 OCR 결과가 남긴 낱말 신뢰도를 latestText 위치로 옮겨 준다 (2026-12-02 추가).
- OCR 원문과 latestText를 글자 단위로 비교해 글자가 그대로 남은 낱말만 담고, 교열·사람 수정으로 바뀐 낱말은 뺀다 (고친 글자에는 신뢰도가 없음).
- 낮음·보통 같은 표시 기준은 화면이 정한다 (웹: 0.70 미만 낮음, 0.70~0.90 보통). OCR 결과가 아직 없거나 낱말 정보가 없으면 [].

##### Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageImage {
  "version": number,
  "url": string(url),  // presigned, 5 min
  "thumbUrl": string(url),  // presigned, 5 min
  "captureMode": "SINGLE" | "DOUBLE",
  "uploadedBy": { "id": number, "name": string },
  "uploadedAt": string(datetime),
  "clientRef": string | null,
}

TextVersion {
  "version": number,
  "kind": "OCR" | "PROOF" | "HUMAN",
  "content": string,
  "confidence": number | null,  // 0-1
  "imageVersion": number,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime),
  "marks": TextMark[],
}

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}

WordConfidence {
  "start": number,
  "end": number,
  "confidence": number,  // 0-1
}

TextMark {
  "start": number,
  "length": number,
  "kind": string | null,
  "suggestion": string | null,
  "char": string,
}
```

---

#### replacePageImage

`PUT /api/v1/pages/{pageId}/image`

재촬영 (사진 교체 → OCR 재등록)

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-010, SVR-018, APP-008

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
`multipart/form-data`
```json
{
  "captureMode": "SINGLE" | "DOUBLE",
  "image": file,
  "clientRef": string,  // optional, max 64
}
```

##### Success Response
**200** 교체 완료 (OCR 대기)
```json
{
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 CAPTURING일 때만 (그 외 409). 어떤 페이지 상태에서든 가능하고 순번은 유지된다.
- 새 사진을 S3에 먼저 저장한 뒤, 한 트랜잭션으로: 이 페이지의 진행 중 작업 CANCELED → 사진 v(n+1) 추가 → 현재 사진 교체 → 상태 UPLOADED, 판정·판정자·쪽번호·교열 건너뜀 초기화 → OCR 작업 등록 (SVR-010).
- 저장이 실패하면 기존 사진과 결과가 그대로 남는다 (APP-008 취소·업로드 실패 시 기존 이미지 유지).
- 이전 사진과 그 텍스트는 지우지 않고 이력으로 남는다. 재촬영 요청(RETAKE_REQUESTED)은 이 단계에서 해제된다.
- 앱의 사진 잘라내기도 이 API로 보낸다 (자른 사진이 새 버전).
- clientRef (선택): 같은 사람이 같은 ID로 다시 보내면 새 버전을 만들지 않고 200 + 지금 페이지를 돌려준다 (이때는 단계 검사도 하지 않음). 같은 ID가 다른 페이지의 사진이면 409 INVALID_STATE (fields: clientRef).

##### Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### deletePage

`DELETE /api/v1/pages/{pageId}`

사진 삭제 (실제 삭제, 뒤 순번 당김, 촬영 단계만)

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-010, APP-007

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**204** 삭제 완료

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 CAPTURING일 때만 (그 외 409 INVALID_STATE). 페이지 상태와 관계없이 지울 수 있다.
- 실제로 지운다 (페이지, 모든 버전의 사진·텍스트, 이 페이지의 작업 기록). 촬영 단계에서 잘못 찍은 사진을 없애는 용도라 이력을 남기지 않는다. 처리 중이던 작업의 결과는 반영되지 않는다.
- 같은 트랜잭션에서 뒤 순번을 하나씩 당겨 순번이 빈칸 없이 이어지게 한다 (검증 완료의 빠진 순번 검사에 걸리지 않게).
- S3 파일(모든 버전의 원본·썸네일)은 커밋 후에 지운다. 파일을 지우지 못해도 응답은 성공이다.
- 순번이 바뀌므로 앱은 이 책의 업로드 대기열이 비어 있을 때만 지우고, 지운 뒤 페이지 목록을 updatedSince 없이 다시 불러온다 (변경분 조회에는 지운 페이지가 나오지 않음).

---

#### movePage

`POST /api/v1/pages/{pageId}/move`

사진을 다른 책 맨 뒤로 옮기기 (원래 책 순번 당김, 촬영 단계만)

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-010, APP-007

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
```json
{
  "targetBookId": number,
}
```

##### Success Response
**200** 옮긴 페이지 (seq는 받을 책에서의 새 순번)
```json
{
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 원래 책과 받을 책(targetBookId)이 모두 요청한 사람의 책이고 둘 다 CAPTURING일 때만 (그 외 409 INVALID_STATE). 같은 책이면 400.
- 받을 책의 맨 뒤(마지막 순번 + 1, 비어 있으면 1)로 옮기고, 원래 책의 뒤 순번은 하나씩 당긴다. 한 트랜잭션.
- 페이지 상태·판정·사진·텍스트 이력은 그대로 따라간다. S3 파일은 옮기지 않는다 (DB에 저장된 키 그대로).
- 이 페이지의 대기·진행 중 작업(OCR·교열)은 취소하고 같은 작업을 받을 책으로 다시 등록한다. 끝난 작업 기록도 받을 책으로 옮긴다.
- 잠금: 두 책의 프로젝트 행 id 순 → 책 행 id 순 → 페이지 → 작업.
- 순번이 바뀌므로 앱은 두 책의 업로드 대기열이 비어 있을 때만 옮기고, 옮긴 뒤 두 책의 페이지 목록을 updatedSince 없이 다시 불러온다.

##### Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

### 검수

#### reviewPage

`POST /api/v1/pages/{pageId}/review`

O / X(사진) / X(글자) 판정

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-011, WEB-011

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
```json
{
  "result": "O" | "X_PHOTO" | "X_TEXT",
}
```

##### Success Response
**200** 판정 저장
```json
{
  "page": PageSummary,
  "progress": Progress,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | REVIEW_NOT_READY | 교열이 끝나지 않은 페이지는 판정할 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 CAPTURING일 때만.
- 판정할 수 있는 페이지 상태: PROOF_DONE(검수 대기), VERIFIED(판정 변경), RETAKE_REQUESTED(재촬영 대기). 그 외(OCR·교열 진행 중, 정정 대기)는 409 REVIEW_NOT_READY (SVR-011 교열이 끝나지 않은 페이지는 판정 불가).
- 재촬영 대기에서 O 또는 X_TEXT를 보내면 재촬영 요청이 풀린다 (잘못 누른 요청 되돌리기, 새 사진 없이 지금 텍스트로 판정. 앱 재촬영 목록에서 빠짐). 2026-12-02 추가.
- O → VERIFIED, X_PHOTO → RETAKE_REQUESTED (앱 재촬영 목록에 나타남), X_TEXT → CORRECTION_PENDING (SVR-011).
- 판정자·시각 기록, 응답에 갱신된 진행률 포함.

##### Types
```
PageSummary {
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### correctPageText

`POST /api/v1/pages/{pageId}/texts`

텍스트 정정 (새 버전, 버전 충돌 검사)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-012, WEB-011

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
```json
{
  "baseVersion": number,  // version you started editing from
  "content": string,  // max 50000
}
```

##### Success Response
**201** 새 버전 저장
```json
{
  "text": TextVersion,
  "pageStatus": PageStatus,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | VERSION_CONFLICT | 다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요 (최신 버전은 3입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 CAPTURING일 때만. 검증 완료 이후의 오타는 DAISY 검수(메타데이터)에서 고친다.
- 고칠 수 있는 페이지 상태: PROOF_DONE, CORRECTION_PENDING. VERIFIED는 먼저 판정을 바꿔야 함 (409 INVALID_STATE).
- baseVersion이 현재 사진 기준 최신 버전이 아니면 409 VERSION_CONFLICT + 최신 텍스트 (SVR-012 다른 사람이 먼저 수정한 경우 최신본 안내).
- 덮어쓰지 않고 HUMAN 버전을 새로 추가 (이전 버전 보존). CORRECTION_PENDING이었으면 PROOF_DONE으로 돌아가 다시 판정을 기다린다.

##### Types
```
TextVersion {
  "version": number,
  "kind": "OCR" | "PROOF" | "HUMAN",
  "content": string,
  "confidence": number | null,  // 0-1
  "imageVersion": number,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime),
  "marks": TextMark[],
}

PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

TextMark {
  "start": number,
  "length": number,
  "kind": string | null,
  "suggestion": string | null,
  "char": string,
}
```

---

#### listPageTexts

`GET /api/v1/pages/{pageId}/texts`

텍스트 버전 이력

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-012, WEB-011

##### URL Params
- `pageId`: number

##### Query Strings
- `allImages`: boolean (default False)

##### Body
None

##### Success Response
**200** 버전 목록
```json
{
  "items": TextVersion[],
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |

##### Memo
- 주인, 관리자. 최신 버전부터.
- 기본은 현재 사진의 버전만. allImages=true면 재촬영 전 사진의 텍스트까지 (imageVersion으로 구분).

##### Types
```
TextVersion {
  "version": number,
  "kind": "OCR" | "PROOF" | "HUMAN",
  "content": string,
  "confidence": number | null,  // 0-1
  "imageVersion": number,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime),
  "marks": TextMark[],
}

TextMark {
  "start": number,
  "length": number,
  "kind": string | null,
  "suggestion": string | null,
  "char": string,
}
```

---

### 제작

#### completeVerification

`POST /api/v1/books/{bookId}/verify-complete`

검증 완료 → 메타데이터 작업 등록

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-013, SVR-018, WEB-012

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**202** 메타데이터 작업 등록
```json
{
  "bookStatus": BookStatus,
  "job": BookJob,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | PAGES_NOT_VERIFIED | 검증이 끝나지 않은 페이지가 있습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 CAPTURING일 때만.
- 막는 조건 (SVR-013): 페이지가 없음, O 판정이 안 된 페이지, 재촬영 대기 페이지, 1부터 마지막 순번 사이의 빈 순번(촬영 누락). 하나라도 있으면 409 PAGES_NOT_VERIFIED + 해당 목록.
- 통과하면 한 트랜잭션으로 책을 METADATA_RUNNING으로 바꾸고 METADATA 작업 등록 (SVR-018). 이 시점부터 페이지 텍스트는 고정된다.
- 작업이 실패하면 책은 METADATA_RUNNING에 머물고 상세의 currentJob이 FAILED로 보인다. 재처리는 관리자 작업 재처리 API로.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### getMetadata

`GET /api/v1/books/{bookId}/metadata`

최신 DAISY 구조 (블록 json)

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-014, WEB-009, WEB-012, WEB-013

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 메타데이터 또는 처리 상태
```json
{
  "status": "NOT_STARTED" | "PROCESSING" | "FAILED" | "READY",
  "version": number | null,
  "source": "RULE" | "HUMAN" | null,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime) | null,
  "document": MetadataDocument | null,
  "needsCheckCount": number,
  "checks": MetadataCheck[],
  "job": BookJob | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

##### Memo
- 주인, 관리자. 최신 버전을 준다. 웹의 DAISY 검수(WEB-012)와 최종 확인 미리보기(WEB-013)가 같이 쓴다.
- 아직 없으면 404가 아니라 200 + status(NOT_STARTED·PROCESSING·FAILED)와 작업 정보 (SVR-014 미생성 시 처리 상태 안내).
- 블록 종류(MetadataBlock.type)와 필드는 AI 담당과 최종 확정 예정인 초안.
- checks: 구조를 만든 워커가 남긴 "사람이 확인할 곳"과 이유 (쪽·블록). seq는 지금 페이지 순번으로 채워 준다. 2026-12-09 추가.

##### Types
```
MetadataDocument {
  "biblio": Biblio,
  "blocks": MetadataBlock[],
}

MetadataCheck {
  "pageId": number | null,
  "seq": number | null,  // capture order
  "kind": string | null,
  "why": string | null,
  "blockId": string | null,
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}

Biblio {
  "title": string | null,
  "author": string | null,
  "publisher": string | null,
  "publishedDate": string(date) | null,
  "producedYear": number | null,
  "producer": string | null,
  "needsCheck": string[],
}

MetadataBlock {
  "id": string,
  "type": "section" | "page_mark" | "heading" | "paragraph" | "illustration_omitted" | "list_item" | "quote" | "poem" | "sidebar" | "table" | "caption",
  "level": number | null,  // 1-6
  "text": string | null,
  "pageNo": string | null,
  "blank": boolean,
  "value": string | null,
  "listType": "bullet" | "number" | null,
  "table": MetadataTable | null,
  "needsCheck": boolean,
  "editedByHuman": boolean,
}

MetadataTable {
  "headerRow": boolean,
  "headerCol": boolean,
  "rows": array[],
}
```

---

#### updateMetadata

`PUT /api/v1/books/{bookId}/metadata`

DAISY 구조 수정 (새 버전, 버전 충돌 검사)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-014, WEB-012

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
```json
{
  "baseVersion": number,  // version you started editing from
  "document": MetadataDocument,
}
```

##### Success Response
**200** 새 버전 저장
```json
{
  "status": "NOT_STARTED" | "PROCESSING" | "FAILED" | "READY",
  "version": number | null,
  "source": "RULE" | "HUMAN" | null,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime) | null,
  "document": MetadataDocument | null,
  "needsCheckCount": number,
  "checks": MetadataCheck[],
  "job": BookJob | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | VERSION_CONFLICT | 다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요 (최신 버전은 3입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 METADATA_REVIEW일 때만 (최종 확인 중이면 먼저 검수 화면으로 되돌리기(return)를 해야 함).
- baseVersion이 최신이 아니면 409 VERSION_CONFLICT + 최신 버전 정보.
- 덮어쓰지 않고 HUMAN 버전을 새로 추가 (SVR-014 수정본을 새 버전으로 저장). 기준 버전과 달라진 블록은 서버가 editedByHuman=true로 표시해, 규칙을 다시 돌려도 덮어쓰지 않게 한다 (6.5).
- listType은 list_item에만, table은 table 블록에만 (table 블록은 필수). 어기면 400 INVALID_INPUT (fields document.blocks[n]).
- 워커가 남긴 checks는 새 버전에도 이어 간다 (블록을 가리키는 것은 그 블록이 남아 있을 때만). 요청에는 checks를 보내지 않는다.
- 블록이 실제로 바뀐 쪽은 쪽 구조 확인(structure-review)이 풀린다.

##### Types
```
MetadataDocument {
  "biblio": Biblio,
  "blocks": MetadataBlock[],
}

MetadataCheck {
  "pageId": number | null,
  "seq": number | null,  // capture order
  "kind": string | null,
  "why": string | null,
  "blockId": string | null,
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}

Biblio {
  "title": string | null,
  "author": string | null,
  "publisher": string | null,
  "publishedDate": string(date) | null,
  "producedYear": number | null,
  "producer": string | null,
  "needsCheck": string[],
}

MetadataBlock {
  "id": string,
  "type": "section" | "page_mark" | "heading" | "paragraph" | "illustration_omitted" | "list_item" | "quote" | "poem" | "sidebar" | "table" | "caption",
  "level": number | null,  // 1-6
  "text": string | null,
  "pageNo": string | null,
  "blank": boolean,
  "value": string | null,
  "listType": "bullet" | "number" | null,
  "table": MetadataTable | null,
  "needsCheck": boolean,
  "editedByHuman": boolean,
}

MetadataTable {
  "headerRow": boolean,
  "headerCol": boolean,
  "rows": array[],
}
```

---

#### reviewPageStructure

`POST /api/v1/pages/{pageId}/structure-review`

쪽 구조 확인·확인 해제 (구조 검수, 구조가 바뀐 쪽은 자동 해제)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-014, WEB-012

##### URL Params
- `pageId`: number

##### Query Strings
None

##### Body
```json
{
  "checked": boolean,
  "metadataVersion": number,
}
```

##### Success Response
**200** 저장한 확인 상태
```json
{
  "pageId": number,
  "seq": number,  // capture order
  "checked": boolean,
  "checkedBy": { "id": number, "name": string } | null,
  "checkedAt": string(datetime) | null,
  "metadataVersion": number | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | VERSION_CONFLICT | 다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요 (최신 버전은 3입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 METADATA_REVIEW(구조 검수)일 때만 (아니면 409 INVALID_STATE). 2026-12-09 추가.
- OCR 쪽 판정(review)과 따로 저장한다. 판정은 촬영 단계에서 쪽 상태·진행률을 바꾸지만, 구조 확인은 구조 검수 단계의 표시일 뿐 쪽 상태를 바꾸지 않는다.
- metadataVersion은 확인할 때 본 구조 버전. 최신 버전이 아니면 409 VERSION_CONFLICT + 최신 버전 정보 (다른 곳에서 고친 구조를 보지 않고 확인하는 일 방지).
- checked=true면 확인한 사람·시각·버전을 기록(이미 확인했으면 덮어씀), false면 확인을 푼다.
- 구조를 저장(PUT /books/{bookId}/metadata)할 때 블록이 실제로 바뀐 쪽만 확인이 풀린다. 쪽은 page_mark로 나눈다: n번째 page_mark부터 다음 page_mark 앞까지가 n번째 페이지(순번 순). 첫 page_mark 앞의 블록은 첫 페이지, 페이지 수보다 많은 page_mark 뒤의 블록은 마지막 페이지로 친다. needsCheck만 바뀐 것은 바뀐 것으로 보지 않는다.

---

#### listStructureReviews

`GET /api/v1/books/{bookId}/structure-reviews`

책 전체 쪽의 구조 확인 조회

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-014, WEB-012

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 쪽별 구조 확인
```json
{
  "items": StructureReview[],
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

##### Memo
- 주인, 관리자. 단계와 관계없이 책의 모든 페이지를 순번 순으로 준다 (확인 안 한 쪽은 checked=false). 2026-12-09 추가.
- 웹은 구조 검수 화면에 들어갈 때와 쪽 목록을 갱신할 때 읽는다.

##### Types
```
StructureReview {
  "pageId": number,
  "seq": number,  // capture order
  "checked": boolean,
  "checkedBy": { "id": number, "name": string } | null,
  "checkedAt": string(datetime) | null,
  "metadataVersion": number | null,
}
```

---

#### buildBook

`POST /api/v1/books/{bookId}/build`

HWP 변환 작업 등록 (실패 시 재요청)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-015, SVR-018, WEB-012

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**202** 변환 작업 등록
```json
{
  "bookStatus": BookStatus,
  "job": BookJob,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | METADATA_NOT_READY | 메타데이터가 아직 만들어지지 않았습니다 |
| 409 | JOB_IN_PROGRESS | 이미 진행 중인 작업이 있습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인만. 책이 METADATA_REVIEW일 때만. 메타데이터가 없으면 409 METADATA_NOT_READY.
- 한 트랜잭션으로 책을 CONVERTING으로 바꾸고 최신 메타데이터 버전으로 HWP_EXPORT 작업 등록 (SVR-015, SVR-018).
- 변환이 끝나면 워커가 완성 파일을 저장하고 책을 FINAL_REVIEW로 바꾸며, 제작 담당자에게 변환 완료 메일 (SVR-017).
- 변환이 실패하면 책은 METADATA_REVIEW로 돌아가고 currentJob에 실패 사유가 남는다. 다시 이 API를 부르면 재시도 (SVR-015 실패 시 사유 안내 및 재시도).

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### approveBook

`POST /api/v1/books/{bookId}/final-approve`

최종 승인 → 완료 (주인)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-015, WEB-013

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
```json
{
  "bookFileVersion": number,  // version you reviewed
}
```

##### Success Response
**200** 승인 완료
```json
{
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "projectName": string,
  "owner": { "id": number, "name": string },
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": BookJob | null,
  "latestMetadataVersion": number | null,
  "latestBookFile": {
    "version": number,
    "format": "HWP" | "HWPX",
    "createdAt": string(datetime),
  } | null,
  "finalApprovedBy": { "id": number, "name": string } | null,
  "finalApprovedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | BOOK_FILE_CHANGED | 확인한 파일보다 새 파일이 있습니다. 다시 확인해 주세요 (최신 파일 버전은 2입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인(프로젝트 주인)만. 책이 FINAL_REVIEW일 때만. 1차는 기관 담당자 한 명이 제작과 최종 승인을 모두 맡는다 (사람별 업무 배정은 이후 과제).
- bookFileVersion은 제작 담당자가 미리보기로 확인한 완성 파일 버전. 최신 파일과 다르면 409 BOOK_FILE_CHANGED (확인하지 않은 파일을 승인하는 일 방지).
- 승인자·시각을 책과 승인한 완성 파일(book_files.approved_*)에 기록하고 COMPLETED로 변경 (SVR-015, WEB-013 최종 완료). 이후 내보내기 가능.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### returnToReview

`POST /api/v1/books/{bookId}/return`

최종 확인에서 DAISY 검수로 복귀 (주인)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: WEB-013

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 되돌림 완료
```json
{
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "projectName": string,
  "owner": { "id": number, "name": string },
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": BookJob | null,
  "latestMetadataVersion": number | null,
  "latestBookFile": {
    "version": number,
    "format": "HWP" | "HWPX",
    "createdAt": string(datetime),
  } | null,
  "finalApprovedBy": { "id": number, "name": string } | null,
  "finalApprovedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인(프로젝트 주인)만. 책이 FINAL_REVIEW일 때만. METADATA_REVIEW로 되돌린다 (WEB-013 검수 화면 복귀).
- 최종 확인 중 고칠 곳을 발견했을 때 쓴다. 요청 본문은 없다 (같은 사람이 고치므로 사유 메일을 보내지 않음).
- 제작 담당자는 DAISY 구조를 고친 뒤 다시 HWP 변환을 요청한다.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### reopenBook

`POST /api/v1/books/{bookId}/reopen`

완료한 책 다시 열기 → 구조 검수 (주인, 예전 파일·승인 기록 보존)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-015, WEB-013

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
```json
{
  "reason": string,  // max 500
}
```

##### Success Response
**200** 다시 열림 (METADATA_REVIEW)
```json
{
  "id": number,
  "projectId": number,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,  // 1000-2100
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": BookStatus,
  "progress": Progress,
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "projectName": string,
  "owner": { "id": number, "name": string },
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": BookJob | null,
  "latestMetadataVersion": number | null,
  "latestBookFile": {
    "version": number,
    "format": "HWP" | "HWPX",
    "createdAt": string(datetime),
  } | null,
  "finalApprovedBy": { "id": number, "name": string } | null,
  "finalApprovedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

##### Memo
- 주인(프로젝트 주인)만. 책이 COMPLETED일 때만 (아니면 409 INVALID_STATE). 2026-12-09 추가.
- 최종 완료한 책에서 고칠 곳을 발견했을 때 METADATA_REVIEW(구조 검수)로 되돌린다. 고친 뒤에는 다시 build → final-approve로 새 파일을 만들고 승인한다.
- 예전 완성 파일과 그 승인 기록(book_files.approved_*)은 남는다. 책의 finalApprovedBy·finalApprovedAt은 마지막 승인 기록으로 그대로 둔다.
- 다시 연 책도 완료했던 책이라 삭제는 관리자만, 주인이 탈퇴해도 남는다. 다시 연 동안에도 내보내기(export)는 마지막으로 승인한 파일을 준다.
- reason은 기록용 (서버 로그에 남김, 응답에는 없음). 메일 없음.

##### Types
```
BookStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

---

#### exportBook

`GET /api/v1/books/{bookId}/export`

완성 파일 다운로드 URL + 다운로드 기록

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-016, WEB-006

##### URL Params
- `bookId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 다운로드 URL
```json
{
  "downloadUrl": string(url),  // presigned, 5 min
  "expiresAt": string(datetime),
  "fileName": string,
  "format": "HWP" | "HWPX",
  "version": number,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 404 | BOOK_FILE_NOT_FOUND | 완성된 도서 파일이 없습니다 |
| 409 | NOT_COMPLETED | 최종 승인이 끝나지 않은 도서입니다 |

##### Memo
- 주인, 관리자. 한 번이라도 최종 승인된 책만 (그 외 409 NOT_COMPLETED, SVR-016 미승인 도서 안내).
- 마지막으로 최종 승인한 완성 파일의 5분짜리 다운로드 URL을 주고, 다운로드 기록(export_logs)을 남긴다. 완료 후 다시 열어(reopen) 고치는 중이어도 승인한 파일을 주며, 새로 변환한 파일은 승인 전까지 주지 않는다 (2026-12-09).
- 파일이 없으면 404 BOOK_FILE_NOT_FOUND (SVR-016 파일 없음 안내).

---

### 도서 검색

#### searchCatalogBooks

`GET /api/v1/catalog/books`

도서 정보 검색 (국립중앙도서관 ISBN 서지정보, 제목·ISBN)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

##### URL Params
None

##### Query Strings
- `title`: string
- `isbn`: string
- `author`: string
- `publisher`: string
- `page`: number (default 0)
- `size`: number (default 10)

##### Body
None

##### Success Response
**200** 검색 결과
```json
{
  "items": CatalogBook[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 502 | CATALOG_API_ERROR | 도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요 |
| 503 | CATALOG_NOT_CONFIGURED | 도서 검색을 사용할 수 없습니다. 직접 입력해 주세요 |
| 504 | CATALOG_API_TIMEOUT | 도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요 |

##### Memo
- 승인된 사용자. 책 추가 화면에서 제목이나 ISBN으로 찾아 도서 정보를 채우는 데 쓴다. 결과는 서버에 저장하지 않는다.
- title과 isbn 중 하나는 꼭 보낸다 (둘 다 없으면 400). author·publisher는 추가 조건. 종이책만 찾는다.
- ISBN 검색은 외부 API가 앞부분 일치로 찾는다. 정확히 같은 한 권만 필요하면 상세 API를 쓴다.
- 결과가 없으면 404가 아니라 200 + items: [].
- 필드 이름은 책 추가 요청과 같다 (title, author, publisher, isbn). 고른 결과를 그대로 책 추가에 넣을 수 있다.
- publishDate·publishYear는 출판 예정일 기준이라 실제와 다를 수 있다. 오래된 책은 null이 많다.
- 외부 API 키가 서버에 없으면 503 CATALOG_NOT_CONFIGURED, 외부 오류는 502 CATALOG_API_ERROR, 응답이 5초 넘게 없으면 504 CATALOG_API_TIMEOUT. 앱·웹은 이때 손으로 입력하게 안내한다.

##### Types
```
CatalogBook {
  "isbn": string | null,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,
  "publishDate": string(date) | null,
  "coverUrl": string(url) | null,  // presigned, 5 min
  "totalPages": number | null,
  "edition": string | null,
  "volume": string | null,
  "seriesTitle": string | null,
  "seriesNo": string | null,
  "setIsbn": string | null,
  "setExpression": string | null,
}
```

---

#### getCatalogBook

`GET /api/v1/catalog/books/{isbn}`

도서 정보 상세 (ISBN 한 권, 목차 포함)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

##### URL Params
- `isbn`: string

##### Query Strings
None

##### Body
None

##### Success Response
**200** 도서 정보
```json
{
  "isbn": string | null,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,
  "publishDate": string(date) | null,
  "coverUrl": string(url) | null,  // presigned, 5 min
  "totalPages": number | null,
  "edition": string | null,
  "volume": string | null,
  "seriesTitle": string | null,
  "seriesNo": string | null,
  "setIsbn": string | null,
  "setExpression": string | null,
  "tocText": string | null,
  "tocFileUrl": string(url) | null,
  "kdc": string | null,
  "subject": string | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | CATALOG_BOOK_NOT_FOUND | 도서 정보를 찾을 수 없습니다 |
| 502 | CATALOG_API_ERROR | 도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요 |
| 503 | CATALOG_NOT_CONFIGURED | 도서 검색을 사용할 수 없습니다. 직접 입력해 주세요 |
| 504 | CATALOG_API_TIMEOUT | 도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요 |

##### Memo
- 승인된 사용자. ISBN이 정확히 같은 한 권만 준다. 없으면 404 CATALOG_BOOK_NOT_FOUND.
- 검색 결과의 필드에 목차(tocText)·분류를 더해 준다. 목차가 필요할 때만 부르면 된다.
- 같은 ISBN은 서버가 24시간 기억해 외부 API를 다시 부르지 않는다.
- 외부 오류 처리는 도서 정보 검색과 같다 (502·503·504).

---

#### searchCatalogAlternatives

`GET /api/v1/catalog/alternatives`

이미 있는 점자·대체자료 찾기 (중복 제작 경고)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

##### URL Params
None

##### Query Strings
- `isbn`: string
- `title`: string
- `author`: string

##### Body
None

##### Success Response
**200** 찾은 대체자료
```json
{
  "items": CatalogAlternative[],
  "totalCount": number,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 502 | CATALOG_API_ERROR | 도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요 |
| 503 | CATALOG_NOT_CONFIGURED | 도서 검색을 사용할 수 없습니다. 직접 입력해 주세요 |
| 504 | CATALOG_API_TIMEOUT | 도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요 |

##### Memo
- 승인된 사용자. 국립중앙도서관 자료검색의 장애인자료(점자자료·장애인대체자료)에서 찾는다.
- isbn이 있으면 ISBN으로, 없으면 title(+ author)로 찾는다. 둘 다 없으면 400.
- 국립중앙도서관이 가진 자료만 나온다 (다른 점자도서관이 만든 책은 빠질 수 있음). 결과가 있어도 책 추가를 막지 않고 경고만 보여 준다.
- 최대 20건. totalCount는 전체 건수.
- 외부 오류 처리는 도서 정보 검색과 같다 (502·503·504). 이 확인이 실패해도 책 추가는 할 수 있다.

##### Types
```
CatalogAlternative {
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,
  "typeName": string | null,
  "mediaName": string | null,
  "isbn": string | null,
  "controlNo": string | null,
  "detailUrl": string(url) | null,
}
```

---

### 공통

#### healthCheck

`GET /api/v1/health`

서버 상태 확인 (배포·모니터링용)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: INF-001, INF-004

##### URL Params
None

##### Query Strings
None

##### Body
None

##### Success Response
**200** 정상
```json
{
  "status": "UP" | "DOWN",
  "db": "UP" | "DOWN",
  "version": string,
  "time": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 503 | SERVICE_UNAVAILABLE | 서버가 준비되지 않았습니다 |

##### Memo
- 인증 없음. 배포 후 확인과 서버 cron 상태 확인 스크립트(1분 간격, 3회 연속 실패 시 메일)용 (INF-001 재시작 확인, INF-004 모니터링).
- 운영(prod)의 CloudFront Origin 헤더 검증에서 제외한다 (cron은 CloudFront를 거치지 않고 서버 안에서 직접 호출).
- DB 연결까지 확인해서 실패하면 503.

---

### 관리자

#### listUsersForApproval

`GET /api/v1/admin/users`

사용자 목록 (승인 상태·역할 필터)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005, WEB-014

##### URL Params
None

##### Query Strings
- `approvalStatus`: "PENDING" | "APPROVED" | "REJECTED" (default PENDING)
- `role`: "PRODUCER" | "ADMIN"
- `q`: string
- `page`: number (default 0)
- `size`: number (default 20)

##### Body
None

##### Success Response
**200** 사용자 목록
```json
{
  "items": AdminUser[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

##### Memo
- 관리자만. 기본은 승인 대기(PENDING)만, 가입 순(오래된 것부터). 탈퇴한 사용자는 나오지 않는다.
- 관리자 명단은 approvalStatus=APPROVED&role=ADMIN.
- 웹에 관리자 화면이 없으면 1차로는 Swagger(/api/swagger-ui.html, 운영에서도 CloudFront /api/*로 접근)에서 직접 호출 (요구사항명세서 미결 사항).

##### Types
```
AdminUser {
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

---

#### approveUser

`POST /api/v1/admin/users/{userId}/approve`

가입 승인 (역할·소속 지정, 결과 메일)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005, SVR-017, WEB-014

##### URL Params
- `userId`: number

##### Query Strings
None

##### Body
```json
{
  "role": "PRODUCER" | "ADMIN",
  "org": string,  // max 100
}
```

##### Success Response
**200** 승인 완료
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | ALREADY_PROCESSED | 이미 승인 또는 반려된 사용자입니다 |

##### Memo
- 관리자만. 승인 대기(PENDING) 사용자만 (이미 처리됐으면 409 ALREADY_PROCESSED, SVR-005 이미 처리된 사용자는 변경 없음).
- 관리자 여럿이 동시에 승인·반려해도 하나만 반영되고 결과 메일도 한 번만 보낸다 (나머지는 409 ALREADY_PROCESSED).
- 역할(제작 담당자·관리자)과 소속 기관을 정하고, 처리자·시각 기록 후 승인 결과 메일 발송 (SVR-005, SVR-017).

---

#### rejectUser

`POST /api/v1/admin/users/{userId}/reject`

가입 반려 (사유, 결과 메일)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005, SVR-017, WEB-014

##### URL Params
- `userId`: number

##### Query Strings
None

##### Body
```json
{
  "reason": string,  // max 255
}
```

##### Success Response
**200** 반려 완료
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | ALREADY_PROCESSED | 이미 승인 또는 반려된 사용자입니다 |

##### Memo
- 관리자만. 승인 대기 사용자만 (이미 처리됐으면 409). 동시에 처리해도 하나만 반영된다.
- 반려 사유, 처리자·시각 기록, 그 사용자의 리프레시 토큰 전부 폐기 후 결과 메일 발송.
- 반려된 사용자는 로그인할 수 없고, 이미 받은 액세스 토큰으로도 모든 인증 API가 403 ACCOUNT_REJECTED.

---

#### revokeUserApproval

`POST /api/v1/admin/users/{userId}/revoke`

승인 해제 (승인 대기로 되돌림, 토큰 폐기)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005

##### URL Params
- `userId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**200** 해제 완료. approvalStatus=PENDING, role=PRODUCER, processedBy·processedAt은 이번 처리
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (승인된 사용자만 승인 해제할 수 있습니다 / 관리자는 승인 해제할 수 없습니다. 먼저 제작 담당자로 바꿔 주세요) |

##### Memo
- 관리자만. 요청 본문 없음. 승인된(APPROVED) 제작 담당자(PRODUCER)만 대상이다.
- 관리자(본인 포함)는 409 INVALID_STATE. 먼저 역할 변경으로 제작 담당자로 내린 뒤 해제한다 (마지막 관리자 보호는 역할 변경이 맡는다).
- 승인 대기·반려된 사용자는 409 INVALID_STATE. 없거나 탈퇴한 사용자는 404 USER_NOT_FOUND. 대상 행을 잠그고 처리하므로 동시에 눌러도 하나만 반영되고 나머지는 409.
- 승인 상태를 PENDING으로 바꾸고 역할(PRODUCER)과 소속은 그대로 둔다. 반려 사유는 null, 처리자·시각은 이번 관리자·시각으로 기록한다. 서버 로그에 처리자와 대상을 남긴다.
- 그 사용자의 리프레시 토큰을 전부 폐기한다. 승인 상태는 요청마다 DB에서 읽으므로 남은 액세스 토큰으로도 다음 요청부터 403 NOT_APPROVED (승인 대기에서 허용되는 4개 API만 가능).
- 프로젝트·책·작업은 그대로 둔다 (진행 중인 작업도 계속 돈다). 다시 승인(approveUser)하면 이어서 작업할 수 있다. 메일은 보내지 않는다.
- 웹 가입 승인 화면의 "승인 해제"용으로 팀 합의로 추가함 (2026-12-02).

---

#### changeUserRole

`PUT /api/v1/admin/users/{userId}/role`

역할 변경 (관리자 지정·해제, 마지막 관리자 보호)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005

##### URL Params
- `userId`: number

##### Query Strings
None

##### Body
```json
{
  "role": "PRODUCER" | "ADMIN",
}
```

##### Success Response
**200** 변경 완료 (또는 이미 그 역할)
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (승인된 사용자만 역할을 바꿀 수 있습니다 / 완료되지 않은 책이 있는 사용자는 관리자로 바꿀 수 없습니다) |
| 409 | LAST_ADMIN | 승인된 관리자가 한 명도 남지 않게 됩니다. 다른 관리자를 먼저 지정해 주세요 |

##### Memo
- 관리자만. 승인된(APPROVED) 사용자만 바꿀 수 있다. 승인 대기·반려된 사용자는 409 INVALID_STATE (역할은 가입 승인 때 정한다).
- 없거나 탈퇴한 사용자는 404 USER_NOT_FOUND. 지금과 같은 역할을 보내면 바꾸지 않고 200.
- 관리자를 제작 담당자로 내릴 때, 승인된 관리자가 그 사람 한 명뿐이면 409 LAST_ADMIN (본인을 내리는 것도 같음). 동시에 여러 명을 내려도 한 명은 남는다.
- 제작 담당자를 관리자로 올릴 때, 그 사람의 프로젝트에 완료되지 않은 책이 있으면 409 INVALID_STATE. 촬영·검수·승인은 주인(제작 담당자)만 할 수 있어 진행 중인 책이 멈추기 때문. 책을 마치거나 지운 뒤에 바꾼다.
- 역할은 요청마다 DB에서 읽으므로 바꾼 사람의 다음 요청부터 바로 적용된다 (다시 로그인할 필요 없음). 메일은 보내지 않는다.
- 웹 관리자 설정 화면(관리자 계정 추가·권한 해제)용으로 팀 합의로 추가함 (2026-12-01).

---

#### listJobs

`GET /api/v1/admin/jobs`

작업 목록 (실패 필터, 시도 이력)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-020, INF-004, WEB-015

##### URL Params
None

##### Query Strings
- `status`: "PENDING" | "RUNNING" | "DONE" | "FAILED" | "CANCELED"
- `type`: "OCR" | "PROOFREAD" | "METADATA" | "HWP_EXPORT"
- `projectId`: number
- `bookId`: number
- `page`: number (default 0)
- `size`: number (default 20)

##### Body
None

##### Success Response
**200** 작업 목록
```json
{
  "items": AdminJob[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

##### Memo
- 관리자만. 최근 등록 순. 실패 작업은 status=FAILED (SVR-020 실패 작업 확인).
- 작업마다 시도 이력(어느 워커가 시도했고 어떻게 끝났는지)을 함께 준다. 작업 유실 지표(3.3.3)의 근거로 쓴다.

##### Types
```
AdminJob {
  "id": number,
  "type": "OCR" | "PROOFREAD" | "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "DONE" | "FAILED" | "CANCELED",
  "projectId": number,
  "projectName": string,
  "bookId": number,
  "bookTitle": string,
  "pageId": number | null,
  "pageSeq": number | null,
  "attempts": number,
  "maxAttempts": number,
  "lastError": string | null,
  "history": JobAttempt[],
  "createdAt": string(datetime),
  "startedAt": string(datetime) | null,
  "finishedAt": string(datetime) | null,
}

JobAttempt {
  "attemptNo": number,
  "workerId": string,
  "result": "SUCCESS" | "FAILED" | "TIMEOUT" | "CANCELED" | null,
  "errorMessage": string | null,
  "startedAt": string(datetime),
  "finishedAt": string(datetime) | null,
}
```

---

#### retryJob

`POST /api/v1/admin/jobs/{jobId}/retry`

실패 작업 재처리

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-020, WEB-015

##### URL Params
- `jobId`: number

##### Query Strings
None

##### Body
None

##### Success Response
**202** 다시 대기열에 넣음
```json
{
  "id": number,
  "type": "OCR" | "PROOFREAD" | "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "DONE" | "FAILED" | "CANCELED",
  "projectId": number,
  "projectName": string,
  "bookId": number,
  "bookTitle": string,
  "pageId": number | null,
  "pageSeq": number | null,
  "attempts": number,
  "maxAttempts": number,
  "lastError": string | null,
  "history": JobAttempt[],
  "createdAt": string(datetime),
  "startedAt": string(datetime) | null,
  "finishedAt": string(datetime) | null,
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | JOB_NOT_FOUND | 작업을 찾을 수 없습니다 |
| 409 | JOB_NOT_RETRYABLE | 다시 처리할 수 없는 작업입니다 (이미 재촬영되어 다른 사진이 현재 사진입니다) |
| 409 | JOB_IN_PROGRESS | 이미 진행 중인 작업이 있습니다 |

##### Memo
- 관리자만. FAILED 작업만 (SVR-020 실패 작업 재처리).
- 대상이 아직 그 작업을 기다리는 상태여야 한다. 페이지 작업은 같은 사진이 현재 사진이고 다음 단계로 넘어가지 않았을 때, 메타데이터 작업은 책이 METADATA_RUNNING일 때. 삭제된 책·프로젝트의 작업은 404 JOB_NOT_FOUND. HWP 변환 실패는 제작 담당자가 변환을 다시 요청하는 방식이라 여기서 받지 않는다. 조건이 안 맞으면 409 JOB_NOT_RETRYABLE.
- 같은 대상에 진행 중인 작업이 있으면 409 JOB_IN_PROGRESS.
- PENDING으로 되돌린다. 시도 횟수(attempts)는 그대로 두고 최대 시도 횟수를 attempts + 3으로 늘린다 (시도 이력 번호가 4, 5, 6으로 이어져 job_attempts 중복이 생기지 않음).
- available_at은 지금으로, worker_id·locked_at·heartbeat_at·finished_at은 비운다. 이전 시도 이력은 그대로 남는다.

##### Types
```
JobAttempt {
  "attemptNo": number,
  "workerId": string,
  "result": "SUCCESS" | "FAILED" | "TIMEOUT" | "CANCELED" | null,
  "errorMessage": string | null,
  "startedAt": string(datetime),
  "finishedAt": string(datetime) | null,
}
```

---

#### getAdminStats

`GET /api/v1/admin/stats`

전체 현황 (사용자·책·작업 수)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: 3.3.2, WEB-016

##### URL Params
None

##### Query Strings
None

##### Body
None

##### Success Response
**200** 현황
```json
{
  "users": {
    "pending": number,
    "approved": number,
    "rejected": number,
  },
  "booksByStatus": {
    "CAPTURING": number,
    "METADATA_RUNNING": number,
    "METADATA_REVIEW": number,
    "CONVERTING": number,
    "FINAL_REVIEW": number,
    "COMPLETED": number,
  },
  "jobsByStatus": {
    "PENDING": number,
    "RUNNING": number,
    "DONE": number,
    "FAILED": number,
    "CANCELED": number,
  },
  "totalPages": number,
  "generatedAt": string(datetime),
}
```

##### Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

##### Memo
- 관리자만. 사용자 승인 상태별, 책 진행 단계별, 작업 상태별 수 (3.3.2 관리자 전체 현황). 탈퇴한 사용자는 세지 않는다.
- 대기 작업 수(jobsByStatus.PENDING)는 운영 모니터링(INF-004)에서 보는 값과 같은 기준.
- 삭제된 프로젝트·책은 집계에서 제외한다.

---


# listJobs

`GET /api/v1/admin/jobs`

작업 목록 (실패 필터, 시도 이력)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-020, INF-004, WEB-015

## URL Params
None

## Query Strings
- `status`: "PENDING" | "RUNNING" | "DONE" | "FAILED" | "CANCELED"
- `type`: "OCR" | "PROOFREAD" | "METADATA" | "HWP_EXPORT"
- `projectId`: number
- `bookId`: number
- `page`: number (default 0)
- `size`: number (default 20)

## Body
None

## Success Response
**200** 작업 목록
```json
{
  "items": AdminJob[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 관리자만. 최근 등록 순. 실패 작업은 status=FAILED (SVR-020 실패 작업 확인).
- 작업마다 시도 이력(어느 워커가 시도했고 어떻게 끝났는지)을 함께 준다. 작업 유실 지표(3.3.3)의 근거로 쓴다.

## Types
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

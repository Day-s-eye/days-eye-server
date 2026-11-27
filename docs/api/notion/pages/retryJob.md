# retryJob

`POST /api/v1/admin/jobs/{jobId}/retry`

실패 작업 재처리

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-020, WEB-015

## URL Params
- `jobId`: number

## Query Strings
None

## Body
None

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | JOB_NOT_FOUND | 작업을 찾을 수 없습니다 |
| 409 | JOB_NOT_RETRYABLE | 다시 처리할 수 없는 작업입니다 (이미 재촬영되어 다른 사진이 현재 사진입니다) |
| 409 | JOB_IN_PROGRESS | 이미 진행 중인 작업이 있습니다 |

## Memo
- 관리자만. FAILED 작업만 (SVR-020 실패 작업 재처리).
- 대상이 아직 그 작업을 기다리는 상태여야 한다. 페이지 작업은 같은 사진이 현재 사진이고 다음 단계로 넘어가지 않았을 때, 메타데이터 작업은 책이 METADATA_RUNNING일 때. 삭제된 책·프로젝트의 작업은 404 JOB_NOT_FOUND. HWP 변환 실패는 제작 담당자가 변환을 다시 요청하는 방식이라 여기서 받지 않는다. 조건이 안 맞으면 409 JOB_NOT_RETRYABLE.
- 같은 대상에 진행 중인 작업이 있으면 409 JOB_IN_PROGRESS.
- PENDING으로 되돌린다. 시도 횟수(attempts)는 그대로 두고 최대 시도 횟수를 attempts + 3으로 늘린다 (시도 이력 번호가 4, 5, 6으로 이어져 job_attempts 중복이 생기지 않음).
- available_at은 지금으로, worker_id·locked_at·heartbeat_at·finished_at은 비운다. 이전 시도 이력은 그대로 남는다.

## Types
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

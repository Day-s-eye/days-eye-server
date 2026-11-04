# createProject

`POST /api/v1/projects`

생성 (촬영 중 상태로 시작)

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

## URL Params
None

## Query Strings
None

## Body
```json
{
  "name": string,  // max 100
  "bookTitle": string,  // max 255
  "author": string,  // optional, max 255
  "publisher": string,  // optional, max 255
  "isbn": string,  // optional, max 20
}
```

## Success Response
**201** 생성 완료
```json
{
  "id": number,
  "name": string,
  "bookTitle": string,
  "author": string | null,
  "publisher": string | null,
  "coverUrl": string(url) | null,  // presigned, 5 min
  "status": ProjectStatus,
  "progress": Progress,
  "owner": { "id": number, "name": string },
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
  "isbn": string | null,
  "pageCounts": {
    "UPLOADED": number,
    "OCR_DONE": number,
    "PROOF_DONE": number,
    "VERIFIED": number,
    "RETAKE_REQUESTED": number,
    "CORRECTION_PENDING": number,
  },
  "currentJob": ProjectJob | null,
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 제작 담당자만. 상태는 CAPTURING(촬영 중)으로 시작하고 요청자가 주인(owner)이 된다.

## Types
```
ProjectStatus =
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

ProjectJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

# returnToReview

`POST /api/v1/projects/{projectId}/return`

최종 확인에서 DAISY 검수로 복귀

- **Auth**: FINAL_REVIEWER
- **Client**: WEB
- **Requirements**: WEB-013

## URL Params
- `projectId`: number

## Query Strings
None

## Body
```json
{
  "reason": string,  // max 500
}
```

## Success Response
**200** 되돌림 완료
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
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 관장만. 프로젝트가 FINAL_REVIEW일 때만. METADATA_REVIEW로 되돌린다 (WEB-013 검수 화면 복귀).
- reason은 제작 담당자에게 검수 요청 메일로 전달 (SVR-017). DB에는 저장하지 않는다.
- 제작 담당자는 DAISY 구조를 고친 뒤 다시 HWP 변환을 요청한다.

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

# reopenBook

`POST /api/v1/books/{bookId}/reopen`

완료한 책 다시 열기 → 구조 검수 (주인, 예전 파일·승인 기록 보존)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-015, WEB-013

## URL Params
- `bookId`: number

## Query Strings
None

## Body
```json
{
  "reason": string,  // max 500
}
```

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인(프로젝트 주인)만. 책이 COMPLETED일 때만 (아니면 409 INVALID_STATE). 2026-12-09 추가.
- 최종 완료한 책에서 고칠 곳을 발견했을 때 METADATA_REVIEW(구조 검수)로 되돌린다. 고친 뒤에는 다시 build → final-approve로 새 파일을 만들고 승인한다.
- 예전 완성 파일과 그 승인 기록(book_files.approved_*)은 남는다. 책의 finalApprovedBy·finalApprovedAt은 마지막 승인 기록으로 그대로 둔다.
- 다시 연 책도 완료했던 책이라 삭제는 관리자만, 주인이 탈퇴해도 남는다. 다시 연 동안은 내보내기(export)가 안 된다 (COMPLETED에서만).
- reason은 기록용 (서버 로그에 남김, 응답에는 없음). 메일 없음.

## Types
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

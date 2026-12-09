# approveBook

`POST /api/v1/books/{bookId}/final-approve`

최종 승인 → 완료 (주인)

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
  "bookFileVersion": number,  // version you reviewed
}
```

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | BOOK_FILE_CHANGED | 확인한 파일보다 새 파일이 있습니다. 다시 확인해 주세요 (최신 파일 버전은 2입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인(프로젝트 주인)만. 책이 FINAL_REVIEW일 때만. 1차는 기관 담당자 한 명이 제작과 최종 승인을 모두 맡는다 (사람별 업무 배정은 이후 과제).
- bookFileVersion은 제작 담당자가 미리보기로 확인한 완성 파일 버전. 최신 파일과 다르면 409 BOOK_FILE_CHANGED (확인하지 않은 파일을 승인하는 일 방지).
- 승인자·시각을 책과 승인한 완성 파일(book_files.approved_*)에 기록하고 COMPLETED로 변경 (SVR-015, WEB-013 최종 완료). 이후 내보내기 가능.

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

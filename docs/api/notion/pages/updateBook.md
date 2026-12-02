# updateBook

`PATCH /api/v1/books/{bookId}`

도서 정보 수정

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-005

## URL Params
- `bookId`: number

## Query Strings
None

## Body
```json
{
  "title": string,  // optional, max 255
  "author": string | null,  // optional, max 255
  "publisher": string | null,  // optional, max 255
  "isbn": string | null,  // optional, max 20
  "publishYear": number | null,  // optional, 1000-2100
}
```

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (ISBN 형식이 아닙니다 / 상태는 수정할 수 없습니다. 단계별 API를 사용하세요) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 보낸 필드만 바뀐다 (선택 항목은 null을 보내면 지움).
- 상태는 여기서 바꿀 수 없고 각 단계 API로만 바뀐다 (SVR-006). status처럼 정의되지 않은 필드를 보내면 무시하지 않고 400 INVALID_INPUT으로 거부한다 (잘못된 상태 변경 안내).
- 완료(COMPLETED)된 책은 수정 불가 (409 INVALID_STATE).
- 참고: 메타데이터 생성(검증 완료) 이후 바꾼 도서 정보는 이미 만든 서지 정보에 자동 반영되지 않는다.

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

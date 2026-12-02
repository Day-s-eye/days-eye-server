# getBook

`GET /api/v1/books/{bookId}`

책 상세 (상태별 페이지 수, 진행 중 작업, 최신 산출물)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-004

## URL Params
- `bookId`: number

## Query Strings
None

## Body
None

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

## Memo
- 주인(프로젝트 주인), 관리자만 조회 가능 (그 외 403).
- 페이지 상태별 개수, 진행 중인 책 단위 작업(메타데이터·HWP 변환), 최신 메타데이터·완성 파일 정보를 함께 준다.
- 웹은 이 정보로 지금 어느 검수 화면으로 갈 수 있는지 정한다 (WEB-004).
- 검수 이어서 진행: pageCounts.PROOF_DONE 또는 CORRECTION_PENDING이 있으면 페이지 목록 API(status 필터, 순번 순)에서 첫 페이지로 이동한다.
- 삭제된 책, 삭제된 프로젝트의 책은 404 BOOK_NOT_FOUND. 그 아래 페이지도 페이지 API에서 404.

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

# updateProject

`PATCH /api/v1/projects/{projectId}`

프로젝트 이름 수정

- **Auth**: PRODUCER
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-005

## URL Params
- `projectId`: number

## Query Strings
None

## Body
```json
{
  "name": string,  // optional, max 100
}
```

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

## Memo
- 주인만. 도서 정보(제목·저자 등)는 책 수정 API에서 바꾼다.
- 정의되지 않은 필드를 보내면 무시하지 않고 400 INVALID_INPUT으로 거부한다.

## Types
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

# createProject

`POST /api/v1/projects`

생성 (책 없이 시작)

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
}
```

## Success Response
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 제작 담당자만. 요청자가 주인(owner)이 된다.
- 책은 들어 있지 않은 채로 만들어진다. 책은 책 추가 API(POST /projects/{projectId}/books)로 넣는다.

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

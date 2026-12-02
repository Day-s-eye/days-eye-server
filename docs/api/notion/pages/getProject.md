# getProject

`GET /api/v1/projects/{projectId}`

상세 (책 목록·권별 상태·진행률)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-004

## URL Params
- `projectId`: number

## Query Strings
None

## Body
None

## Success Response
**200** 프로젝트 상세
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
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

## Memo
- 주인, 관리자만 조회 가능 (그 외 403).
- 그 안의 책 목록(추가한 순서)을 권별 상태·진행률과 함께 준다. 책 하나의 자세한 정보는 책 상세 API로.
- 삭제된 프로젝트는 404 PROJECT_NOT_FOUND. 그 아래 책·페이지도 각 API에서 404.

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

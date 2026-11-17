# listProjects

`GET /api/v1/projects`

목록 (검색·정렬·진행률)

- **Auth**: PRODUCER, FINAL_REVIEWER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-003

## URL Params
None

## Query Strings
- `q`: string
- `status`: "CAPTURING" | "METADATA_RUNNING" | "METADATA_REVIEW" | "CONVERTING" | "FINAL_REVIEW" | "COMPLETED"
- `sort`: "updatedAt" | "createdAt" | "name" | "bookTitle" (default updatedAt)
- `order`: "desc" | "asc" (default desc)
- `page`: number (default 0)
- `size`: number (default 20)

## Body
None

## Success Response
**200** 프로젝트 목록
```json
{
  "items": ProjectSummary[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 조회 범위: 제작 담당자(PRODUCER)는 자기 프로젝트만, 관장(FINAL_REVIEWER)·관리자(ADMIN)는 전체.
- 1차는 단일 기관 운영을 전제로 한다 (여러 기관이 쓰게 되면 소속 기관 기준으로 범위를 좁혀야 함).
- 진행률 = 검증 완료(VERIFIED) 페이지 수 / 전체 페이지 수. pages 상태 집계로 계산하며 저장하지 않음.
- 프로젝트가 없거나 검색 결과가 없으면 404가 아니라 200 + items: [] (WEB-003 '프로젝트가 없는 경우'는 화면에서 안내).
- 삭제된 프로젝트(deleted_at 있음)는 제외한다.

## Types
```
ProjectSummary {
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
}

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
```

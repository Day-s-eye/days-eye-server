# listProjects

`GET /api/v1/projects`

목록 (검색·정렬·책 수)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-003

## URL Params
None

## Query Strings
- `q`: string
- `sort`: "updatedAt" | "createdAt" | "name" (default updatedAt)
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
- 프로젝트는 여러 권을 묶는 단위다 (예: 시리즈, 기증 묶음). 진행 상태·진행률은 책마다 있다 (책 목록·상세에서 확인).
- 조회 범위: 제작 담당자(PRODUCER)는 자기 프로젝트만, 관리자(ADMIN)는 전체.
- 1차는 단일 기관 운영을 전제로 한다 (여러 기관이 쓰게 되면 소속 기관 기준으로 범위를 좁혀야 함).
- 프로젝트가 없거나 검색 결과가 없으면 404가 아니라 200 + items: [] (WEB-003 '프로젝트가 없는 경우'는 화면에서 안내).
- 삭제된 프로젝트(deleted_at 있음)는 제외한다. bookCount·completedBookCount도 삭제된 책은 세지 않는다.

## Types
```
ProjectSummary {
  "id": number,
  "name": string,
  "bookCount": number,
  "completedBookCount": number,
  "owner": { "id": number, "name": string },
  "createdAt": string(datetime),
  "updatedAt": string(datetime),
}
```

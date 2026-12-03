# moveBooks

`POST /api/v1/projects/{projectId}/books/move`

책을 다른 프로젝트로 옮기기 (여러 권 한 번에, 전부 또는 하나도 안 옮김)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-006, WEB-003

## URL Params
- `projectId`: number

## Query Strings
None

## Body
```json
{
  "bookIds": number[],
}
```

## Success Response
**204** 옮김 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

## Memo
- 주인만. 옮길 책과 받을 프로젝트(경로의 projectId)가 모두 요청한 사람의 것이어야 한다 (아니면 403 FORBIDDEN).
- 책의 진행 상태와 관계없이 옮길 수 있다. 페이지·작업·메타데이터·완성 파일은 책에 붙어 있어 그대로 따라간다.
- 전부 옮기거나 하나도 옮기지 않는다. 받을 프로젝트가 없거나 삭제됐으면 404 PROJECT_NOT_FOUND, 옮길 책 중 하나라도 없거나 삭제됐으면 404 BOOK_NOT_FOUND.
- 이미 받을 프로젝트에 있는 책은 그대로 둔다 (오류 아님). 책이 빠진 프로젝트는 0권이 돼도 남는다.
- 잠금: 관련 프로젝트 행을 id 순으로 → 책 행을 id 순으로 (동시 요청끼리 엇갈리지 않게).
- 되돌리기는 원래 프로젝트를 경로에 넣어 같은 API를 다시 부른다.

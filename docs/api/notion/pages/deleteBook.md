# deleteBook

`DELETE /api/v1/books/{bookId}`

책 삭제 (삭제 표시 방식, 완료 도서는 관리자만)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, WEB-008

## URL Params
- `bookId`: number

## Query Strings
None

## Body
None

## Success Response
**204** 삭제 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (완료된 도서는 관리자만 삭제할 수 있습니다) |

## Memo
- 주인 또는 관리자. 완료(COMPLETED)된 책과, 완료했다가 다시 열어(reopen) 고치는 중인 책은 관리자만 삭제할 수 있다 (주인이 요청하면 409 INVALID_STATE).
- 실제로 지우지 않고 books.deleted_at에 시각만 기록하고, 같은 트랜잭션에서 이 책의 대기·진행 중 작업을 CANCELED로 (시도 이력도 CANCELED로 닫음).
- 삭제 후에는 이 책과 그 아래 페이지를 모든 API가 없는 것으로 취급한다. 프로젝트는 남는다 (책이 0권이 돼도).

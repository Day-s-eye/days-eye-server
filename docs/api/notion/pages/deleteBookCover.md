# deleteBookCover

`DELETE /api/v1/books/{bookId}/cover`

표지 이미지 삭제 (기본 표지로)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: WEB-005

## URL Params
- `bookId`: number

## Query Strings
None

## Body
None

## Success Response
**204** 삭제 완료 (표지가 없었어도)

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 잘못 올린 표지를 지우고 기본 표지로 돌린다 (coverUrl이 null이 됨). 2026-12-09 추가.
- 표지가 없어도 204 (같은 요청을 다시 보내도 됨). S3 파일은 커밋된 뒤에 지운다.
- 완료(COMPLETED)된 책은 409 INVALID_STATE (표지 교체와 같은 규칙).

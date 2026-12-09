# listStructureReviews

`GET /api/v1/books/{bookId}/structure-reviews`

책 전체 쪽의 구조 확인 조회

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-014, WEB-012

## URL Params
- `bookId`: number

## Query Strings
None

## Body
None

## Success Response
**200** 쪽별 구조 확인
```json
{
  "items": StructureReview[],
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

## Memo
- 주인, 관리자. 단계와 관계없이 책의 모든 페이지를 순번 순으로 준다 (확인 안 한 쪽은 checked=false). 2026-12-09 추가.
- 웹은 구조 검수 화면에 들어갈 때와 쪽 목록을 갱신할 때 읽는다.

## Types
```
StructureReview {
  "pageId": number,
  "seq": number,  // capture order
  "checked": boolean,
  "checkedBy": { "id": number, "name": string } | null,
  "checkedAt": string(datetime) | null,
  "metadataVersion": number | null,
}
```

# getCatalogBook

`GET /api/v1/catalog/books/{isbn}`

도서 정보 상세 (ISBN 한 권, 목차 포함)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

## URL Params
- `isbn`: string

## Query Strings
None

## Body
None

## Success Response
**200** 도서 정보
```json
{
  "isbn": string | null,
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,
  "publishDate": string(date) | null,
  "coverUrl": string(url) | null,  // presigned, 5 min
  "totalPages": number | null,
  "edition": string | null,
  "volume": string | null,
  "seriesTitle": string | null,
  "seriesNo": string | null,
  "setIsbn": string | null,
  "setExpression": string | null,
  "tocText": string | null,
  "tocFileUrl": string(url) | null,
  "kdc": string | null,
  "subject": string | null,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | CATALOG_BOOK_NOT_FOUND | 도서 정보를 찾을 수 없습니다 |
| 502 | CATALOG_API_ERROR | 도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요 |
| 503 | CATALOG_NOT_CONFIGURED | 도서 검색을 사용할 수 없습니다. 직접 입력해 주세요 |
| 504 | CATALOG_API_TIMEOUT | 도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요 |

## Memo
- 승인된 사용자. ISBN이 정확히 같은 한 권만 준다. 없으면 404 CATALOG_BOOK_NOT_FOUND.
- 검색 결과의 필드에 목차(tocText)·분류를 더해 준다. 목차가 필요할 때만 부르면 된다.
- 같은 ISBN은 서버가 24시간 기억해 외부 API를 다시 부르지 않는다.
- 외부 오류 처리는 도서 정보 검색과 같다 (502·503·504).

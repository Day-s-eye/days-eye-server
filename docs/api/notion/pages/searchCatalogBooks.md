# searchCatalogBooks

`GET /api/v1/catalog/books`

도서 정보 검색 (국립중앙도서관 ISBN 서지정보, 제목·ISBN)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

## URL Params
None

## Query Strings
- `title`: string
- `isbn`: string
- `author`: string
- `publisher`: string
- `page`: number (default 0)
- `size`: number (default 10)

## Body
None

## Success Response
**200** 검색 결과
```json
{
  "items": CatalogBook[],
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
| 502 | CATALOG_API_ERROR | 도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요 |
| 503 | CATALOG_NOT_CONFIGURED | 도서 검색을 사용할 수 없습니다. 직접 입력해 주세요 |
| 504 | CATALOG_API_TIMEOUT | 도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요 |

## Memo
- 승인된 사용자. 책 추가 화면에서 제목이나 ISBN으로 찾아 도서 정보를 채우는 데 쓴다. 결과는 서버에 저장하지 않는다.
- title과 isbn 중 하나는 꼭 보낸다 (둘 다 없으면 400). author·publisher는 추가 조건. 종이책만 찾는다.
- ISBN 검색은 외부 API가 앞부분 일치로 찾는다. 정확히 같은 한 권만 필요하면 상세 API를 쓴다.
- 결과가 없으면 404가 아니라 200 + items: [].
- 필드 이름은 책 추가 요청과 같다 (title, author, publisher, isbn). 고른 결과를 그대로 책 추가에 넣을 수 있다.
- publishDate·publishYear는 출판 예정일 기준이라 실제와 다를 수 있다. 오래된 책은 null이 많다.
- 외부 API 키가 서버에 없으면 503 CATALOG_NOT_CONFIGURED, 외부 오류는 502 CATALOG_API_ERROR, 응답이 5초 넘게 없으면 504 CATALOG_API_TIMEOUT. 앱·웹은 이때 손으로 입력하게 안내한다.

## Types
```
CatalogBook {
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
}
```

# searchCatalogAlternatives

`GET /api/v1/catalog/alternatives`

이미 있는 점자·대체자료 찾기 (중복 제작 경고)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, APP-004, WEB-007

## URL Params
None

## Query Strings
- `isbn`: string
- `title`: string
- `author`: string

## Body
None

## Success Response
**200** 찾은 대체자료
```json
{
  "items": CatalogAlternative[],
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
- 승인된 사용자. 국립중앙도서관 자료검색의 장애인자료(점자자료·장애인대체자료)에서 찾는다.
- isbn이 있으면 ISBN으로, 없으면 title(+ author)로 찾는다. 둘 다 없으면 400.
- 국립중앙도서관이 가진 자료만 나온다 (다른 점자도서관이 만든 책은 빠질 수 있음). 결과가 있어도 책 추가를 막지 않고 경고만 보여 준다.
- 최대 20건. totalCount는 전체 건수.
- 외부 오류 처리는 도서 정보 검색과 같다 (502·503·504). 이 확인이 실패해도 책 추가는 할 수 있다.

## Types
```
CatalogAlternative {
  "title": string,
  "author": string | null,
  "publisher": string | null,
  "publishYear": number | null,
  "typeName": string | null,
  "mediaName": string | null,
  "isbn": string | null,
  "controlNo": string | null,
  "detailUrl": string(url) | null,
}
```

# reviewPageStructure

`POST /api/v1/pages/{pageId}/structure-review`

쪽 구조 확인·확인 해제 (구조 검수, 구조가 바뀐 쪽은 자동 해제)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-014, WEB-012

## URL Params
- `pageId`: number

## Query Strings
None

## Body
```json
{
  "checked": boolean,
  "metadataVersion": number,
}
```

## Success Response
**200** 저장한 확인 상태
```json
{
  "pageId": number,
  "seq": number,  // capture order
  "checked": boolean,
  "checkedBy": { "id": number, "name": string } | null,
  "checkedAt": string(datetime) | null,
  "metadataVersion": number | null,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | VERSION_CONFLICT | 다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요 (최신 버전은 3입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 책이 METADATA_REVIEW(구조 검수)일 때만 (아니면 409 INVALID_STATE). 2026-12-09 추가.
- OCR 쪽 판정(review)과 따로 저장한다. 판정은 촬영 단계에서 쪽 상태·진행률을 바꾸지만, 구조 확인은 구조 검수 단계의 표시일 뿐 쪽 상태를 바꾸지 않는다.
- metadataVersion은 확인할 때 본 구조 버전. 최신 버전이 아니면 409 VERSION_CONFLICT + 최신 버전 정보 (다른 곳에서 고친 구조를 보지 않고 확인하는 일 방지).
- checked=true면 확인한 사람·시각·버전을 기록(이미 확인했으면 덮어씀), false면 확인을 푼다.
- 구조를 저장(PUT /books/{bookId}/metadata)할 때 블록이 실제로 바뀐 쪽만 확인이 풀린다. 쪽은 page_mark로 나눈다: n번째 page_mark부터 다음 page_mark 앞까지가 n번째 페이지(순번 순). 첫 page_mark 앞의 블록은 첫 페이지, 페이지 수보다 많은 page_mark 뒤의 블록은 마지막 페이지로 친다. needsCheck만 바뀐 것은 바뀐 것으로 보지 않는다.

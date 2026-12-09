# getMetadata

`GET /api/v1/books/{bookId}/metadata`

최신 DAISY 구조 (블록 json)

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-014, WEB-009, WEB-012, WEB-013

## URL Params
- `bookId`: number

## Query Strings
None

## Body
None

## Success Response
**200** 메타데이터 또는 처리 상태
```json
{
  "status": "NOT_STARTED" | "PROCESSING" | "FAILED" | "READY",
  "version": number | null,
  "source": "RULE" | "HUMAN" | null,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime) | null,
  "document": MetadataDocument | null,
  "needsCheckCount": number,
  "checks": MetadataCheck[],
  "job": BookJob | null,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |

## Memo
- 주인, 관리자. 최신 버전을 준다. 웹의 DAISY 검수(WEB-012)와 최종 확인 미리보기(WEB-013)가 같이 쓴다.
- 아직 없으면 404가 아니라 200 + status(NOT_STARTED·PROCESSING·FAILED)와 작업 정보 (SVR-014 미생성 시 처리 상태 안내).
- 블록 종류(MetadataBlock.type)와 필드는 AI 담당과 최종 확정 예정인 초안.
- checks: 구조를 만든 워커가 남긴 "사람이 확인할 곳"과 이유 (쪽·블록). seq는 지금 페이지 순번으로 채워 준다. 2026-12-09 추가.

## Types
```
MetadataDocument {
  "biblio": Biblio,
  "blocks": MetadataBlock[],
}

MetadataCheck {
  "pageId": number | null,
  "seq": number | null,  // capture order
  "kind": string | null,
  "why": string | null,
  "blockId": string | null,
}

BookJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}

Biblio {
  "title": string | null,
  "author": string | null,
  "publisher": string | null,
  "publishedDate": string(date) | null,
  "producedYear": number | null,
  "producer": string | null,
  "needsCheck": string[],
}

MetadataBlock {
  "id": string,
  "type": "section" | "page_mark" | "heading" | "paragraph" | "illustration_omitted" | "list_item" | "quote" | "poem" | "sidebar" | "table" | "caption",
  "level": number | null,  // 1-6
  "text": string | null,
  "pageNo": string | null,
  "blank": boolean,
  "value": string | null,
  "listType": "bullet" | "number" | null,
  "table": MetadataTable | null,
  "needsCheck": boolean,
  "editedByHuman": boolean,
}

MetadataTable {
  "headerRow": boolean,
  "headerCol": boolean,
  "rows": array[],
}
```

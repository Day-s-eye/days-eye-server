# updateMetadata

`PUT /api/v1/projects/{projectId}/metadata`

DAISY 구조 수정 (새 버전, 버전 충돌 검사)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-014, WEB-012

## URL Params
- `projectId`: number

## Query Strings
None

## Body
```json
{
  "baseVersion": number,  // version you started editing from
  "document": MetadataDocument,
}
```

## Success Response
**200** 새 버전 저장
```json
{
  "status": "NOT_STARTED" | "PROCESSING" | "FAILED" | "READY",
  "version": number | null,
  "source": "RULE" | "HUMAN" | null,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime) | null,
  "document": MetadataDocument | null,
  "needsCheckCount": number,
  "job": ProjectJob | null,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 409 | VERSION_CONFLICT | 다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요 (최신 버전은 3입니다) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 프로젝트가 METADATA_REVIEW일 때만 (최종 확인 중이면 먼저 검수 화면으로 되돌리기(return)를 해야 함).
- baseVersion이 최신이 아니면 409 VERSION_CONFLICT + 최신 버전 정보.
- 덮어쓰지 않고 HUMAN 버전을 새로 추가 (SVR-014 수정본을 새 버전으로 저장). 기준 버전과 달라진 블록은 서버가 editedByHuman=true로 표시해, 규칙을 다시 돌려도 덮어쓰지 않게 한다 (6.5).

## Types
```
MetadataDocument {
  "biblio": Biblio,
  "blocks": MetadataBlock[],
}

ProjectJob {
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
  "type": "section" | "page_mark" | "heading" | "paragraph" | "illustration_omitted",
  "level": number | null,  // 1-3
  "text": string | null,
  "pageNo": string | null,
  "blank": boolean,
  "value": string | null,
  "needsCheck": boolean,
  "editedByHuman": boolean,
}
```

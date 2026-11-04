# getMetadata

`GET /api/v1/projects/{projectId}/metadata`

최신 DAISY 구조 (블록 json)

- **Auth**: PRODUCER, FINAL_REVIEWER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-014, WEB-009, WEB-012, WEB-013

## URL Params
- `projectId`: number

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
  "job": ProjectJob | null,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

## Memo
- 주인, 관장, 관리자. 최신 버전을 준다. 웹의 DAISY 검수(WEB-012)와 최종 확인 미리보기(WEB-013)가 같이 쓴다.
- 아직 없으면 404가 아니라 200 + status(NOT_STARTED·PROCESSING·FAILED)와 작업 정보 (SVR-014 미생성 시 처리 상태 안내).
- 블록 종류(MetadataBlock.type)와 필드는 AI 담당과 최종 확정 예정인 초안.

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

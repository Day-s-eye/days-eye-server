# listPageTexts

`GET /api/v1/pages/{pageId}/texts`

텍스트 버전 이력

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-012, WEB-011

## URL Params
- `pageId`: number

## Query Strings
- `allImages`: boolean (default False)

## Body
None

## Success Response
**200** 버전 목록
```json
{
  "items": TextVersion[],
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |

## Memo
- 주인, 관리자. 최신 버전부터.
- 기본은 현재 사진의 버전만. allImages=true면 재촬영 전 사진의 텍스트까지 (imageVersion으로 구분).

## Types
```
TextVersion {
  "version": number,
  "kind": "OCR" | "PROOF" | "HUMAN",
  "content": string,
  "confidence": number | null,  // 0-1
  "imageVersion": number,
  "createdBy": { "id": number, "name": string } | null,
  "createdAt": string(datetime),
  "marks": TextMark[],
}

TextMark {
  "start": number,
  "length": number,
  "kind": string | null,
  "suggestion": string | null,
  "char": string,
}
```

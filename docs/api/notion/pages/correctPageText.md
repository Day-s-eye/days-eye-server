# correctPageText

`POST /api/v1/pages/{pageId}/texts`

텍스트 정정 (새 버전, 버전 충돌 검사)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-012, WEB-011

## URL Params
- `pageId`: number

## Query Strings
None

## Body
```json
{
  "baseVersion": number,  // version you started editing from
  "content": string,  // max 50000
}
```

## Success Response
**201** 새 버전 저장
```json
{
  "text": TextVersion,
  "pageStatus": PageStatus,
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
- 주인만. 책이 CAPTURING일 때만. 검증 완료 이후의 오타는 DAISY 검수(메타데이터)에서 고친다.
- 고칠 수 있는 페이지 상태: PROOF_DONE, CORRECTION_PENDING. VERIFIED는 먼저 판정을 바꿔야 함 (409 INVALID_STATE).
- baseVersion이 현재 사진 기준 최신 버전이 아니면 409 VERSION_CONFLICT + 최신 텍스트 (SVR-012 다른 사람이 먼저 수정한 경우 최신본 안내).
- 덮어쓰지 않고 HUMAN 버전을 새로 추가 (이전 버전 보존). CORRECTION_PENDING이었으면 PROOF_DONE으로 돌아가 다시 판정을 기다린다.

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

PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

TextMark {
  "start": number,
  "length": number,
  "kind": string | null,
  "suggestion": string | null,
  "char": string,
}
```

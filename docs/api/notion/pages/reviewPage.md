# reviewPage

`POST /api/v1/pages/{pageId}/review`

O / X(사진) / X(글자) 판정

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-011, WEB-011

## URL Params
- `pageId`: number

## Query Strings
None

## Body
```json
{
  "result": "O" | "X_PHOTO" | "X_TEXT",
}
```

## Success Response
**200** 판정 저장
```json
{
  "page": PageSummary,
  "progress": Progress,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | REVIEW_NOT_READY | 교열이 끝나지 않은 페이지는 판정할 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 책이 CAPTURING일 때만.
- 판정할 수 있는 페이지 상태: PROOF_DONE(검수 대기), VERIFIED(판정 변경), RETAKE_REQUESTED(재촬영 대기). 그 외(OCR·교열 진행 중, 정정 대기)는 409 REVIEW_NOT_READY (SVR-011 교열이 끝나지 않은 페이지는 판정 불가).
- 재촬영 대기에서 O 또는 X_TEXT를 보내면 재촬영 요청이 풀린다 (잘못 누른 요청 되돌리기, 새 사진 없이 지금 텍스트로 판정. 앱 재촬영 목록에서 빠짐). 2026-12-02 추가.
- O → VERIFIED, X_PHOTO → RETAKE_REQUESTED (앱 재촬영 목록에 나타남), X_TEXT → CORRECTION_PENDING (SVR-011).
- 판정자·시각 기록, 응답에 갱신된 진행률 포함.

## Types
```
PageSummary {
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "clientRef": string | null,
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

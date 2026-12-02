# movePage

`POST /api/v1/pages/{pageId}/move`

사진을 다른 책 맨 뒤로 옮기기 (원래 책 순번 당김, 촬영 단계만)

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-010, APP-007

## URL Params
- `pageId`: number

## Query Strings
None

## Body
```json
{
  "targetBookId": number,
}
```

## Success Response
**200** 옮긴 페이지 (seq는 받을 책에서의 새 순번)
```json
{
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
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 원래 책과 받을 책(targetBookId)이 모두 요청한 사람의 책이고 둘 다 CAPTURING일 때만 (그 외 409 INVALID_STATE). 같은 책이면 400.
- 받을 책의 맨 뒤(마지막 순번 + 1, 비어 있으면 1)로 옮기고, 원래 책의 뒤 순번은 하나씩 당긴다. 한 트랜잭션.
- 페이지 상태·판정·사진·텍스트 이력은 그대로 따라간다. S3 파일은 옮기지 않는다 (DB에 저장된 키 그대로).
- 이 페이지의 대기·진행 중 작업(OCR·교열)은 취소하고 같은 작업을 받을 책으로 다시 등록한다. 끝난 작업 기록도 받을 책으로 옮긴다.
- 잠금: 두 책의 프로젝트 행 id 순 → 책 행 id 순 → 페이지 → 작업.
- 순번이 바뀌므로 앱은 두 책의 업로드 대기열이 비어 있을 때만 옮기고, 옮긴 뒤 두 책의 페이지 목록을 updatedSince 없이 다시 불러온다.

## Types
```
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

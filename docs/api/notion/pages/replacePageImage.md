# replacePageImage

`PUT /api/v1/pages/{pageId}/image`

재촬영 (사진 교체 → OCR 재등록)

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-010, SVR-018, APP-008

## URL Params
- `pageId`: number

## Query Strings
None

## Body
`multipart/form-data`
```json
{
  "captureMode": "SINGLE" | "DOUBLE",
  "image": file,
  "clientRef": string,  // optional, max 64
}
```

## Success Response
**200** 교체 완료 (OCR 대기)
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
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 책이 CAPTURING일 때만 (그 외 409). 어떤 페이지 상태에서든 가능하고 순번은 유지된다.
- 새 사진을 S3에 먼저 저장한 뒤, 한 트랜잭션으로: 이 페이지의 진행 중 작업 CANCELED → 사진 v(n+1) 추가 → 현재 사진 교체 → 상태 UPLOADED, 판정·판정자·쪽번호·교열 건너뜀 초기화 → OCR 작업 등록 (SVR-010).
- 저장이 실패하면 기존 사진과 결과가 그대로 남는다 (APP-008 취소·업로드 실패 시 기존 이미지 유지).
- 이전 사진과 그 텍스트는 지우지 않고 이력으로 남는다. 재촬영 요청(RETAKE_REQUESTED)은 이 단계에서 해제된다.
- 앱의 사진 잘라내기도 이 API로 보낸다 (자른 사진이 새 버전).
- clientRef (선택): 같은 사람이 같은 ID로 다시 보내면 새 버전을 만들지 않고 200 + 지금 페이지를 돌려준다 (이때는 단계 검사도 하지 않음). 같은 ID가 다른 페이지의 사진이면 409 INVALID_STATE (fields: clientRef).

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

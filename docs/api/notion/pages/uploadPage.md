# uploadPage

`POST /api/v1/books/{bookId}/pages`

사진 업로드 → 페이지 생성·OCR 작업 등록

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-007, SVR-018, APP-005

## URL Params
- `bookId`: number

## Query Strings
None

## Body
`multipart/form-data`
```json
{
  "seq": number,  // capture order
  "captureMode": "SINGLE" | "DOUBLE",
  "image": file,
  "clientRef": string,  // optional, max 64
}
```

## Success Response
**200** 같은 clientRef로 이미 저장된 사진 (다시 저장하지 않음)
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
**201** 업로드 완료 (OCR 대기)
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
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 (jpg, png만 가능 (10MB 이하)) |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (1 이상이어야 합니다) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 409 | SEQ_DUPLICATE | 이미 등록된 순번입니다. 사진을 바꾸려면 재촬영을 이용해 주세요 (중복) |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 책이 CAPTURING(촬영·검수 중)일 때만 (그 외 409 INVALID_STATE).
- 형식·크기 검사(jpg/png 매직 바이트, 10MB) → S3 저장 → 한 트랜잭션으로 페이지 생성, 사진 v1 추가, 현재 사진 연결, OCR 작업 등록 (SVR-018 저장과 함께 등록).
- S3 저장이나 DB 저장이 실패하면 페이지와 작업을 만들지 않는다 (재시도 가능).
- 같은 순번이 이미 있으면 409 SEQ_DUPLICATE + 이미 있는 페이지 정보. 앱은 재전송한 사진이 이미 저장된 것인지 이 정보로 판단한다 (업로드 재시도 시 중복 방지).
- 2쪽 촬영(DOUBLE)은 앱이 잘라서 순번을 이어 두 번 보낸다 (페이지 2개).
- 응답을 못 받았을 때를 위한 clientRef (선택, 2026-12-02): 앱이 사진마다 고유 ID(UUID 권장)를 만들어 보내면 사진과 함께 저장한다.
- 같은 사람이 같은 ID로 다시 보내면 새로 저장하지 않고 200 + 저장된 페이지(지금 상태)를 돌려준다 (이때는 순번·단계 검사도 하지 않음).
- 사진을 다시 보내지 않고 확인하려면 페이지 목록에서 clientRef로 찾는다 (없으면 저장되지 않은 것).
- 같은 ID가 다른 책의 사진이면 409 INVALID_STATE (fields: clientRef).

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

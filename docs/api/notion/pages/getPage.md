# getPage

`GET /api/v1/pages/{pageId}`

페이지 상세 (원본 URL, OCR·교열·최신 텍스트, 처리 상태)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-009, APP-007, WEB-009, WEB-010, WEB-011

## URL Params
- `pageId`: number

## Query Strings
None

## Body
None

## Success Response
**200** 페이지 상세
```json
{
  "id": number,
  "bookId": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "reviewedBy": { "id": number, "name": string } | null,
  "reviewedAt": string(datetime) | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "image": PageImage,
  "ocrText": TextVersion | null,
  "proofText": TextVersion | null,
  "latestText": TextVersion | null,  // use its version as baseVersion
  "processing": PageJob | null,  // job in progress or last failed
  "prevPageId": number | null,  // previous page by seq
  "nextPageId": number | null,  // next page by seq
  "wordConfidences": WordConfidence[],
  "updatedAt": string(datetime),
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |

## Memo
- 주인, 관리자. 항상 현재 사진 기준의 최신 결과를 준다 (SVR-009). 재촬영 전 사진의 텍스트는 이력 API로만 보인다.
- 결과가 아직 없으면 해당 텍스트는 null이고 processing에 작업 상태(대기·진행 중·실패)가 담긴다 (SVR-009 결과 미생성 시 처리 상태 안내).
- prevPageId·nextPageId로 검수 화면에서 앞뒤 페이지로 바로 이동 (WEB-009).
- wordConfidences: OCR이 확신하지 못한 낱말을 표시하기 위한 낱말별 신뢰도. 현재 사진의 OCR 결과가 남긴 낱말 신뢰도를 latestText 위치로 옮겨 준다 (2026-12-02 추가).
- OCR 원문과 latestText를 글자 단위로 비교해 글자가 그대로 남은 낱말만 담고, 교열·사람 수정으로 바뀐 낱말은 뺀다 (고친 글자에는 신뢰도가 없음).
- 낮음·보통 같은 표시 기준은 화면이 정한다 (웹: 0.70 미만 낮음, 0.70~0.90 보통). OCR 결과가 아직 없거나 낱말 정보가 없으면 [].

## Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageImage {
  "version": number,
  "url": string(url),  // presigned, 5 min
  "thumbUrl": string(url),  // presigned, 5 min
  "captureMode": "SINGLE" | "DOUBLE",
  "uploadedBy": { "id": number, "name": string },
  "uploadedAt": string(datetime),
  "clientRef": string | null,
}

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

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}

WordConfidence {
  "start": number,
  "end": number,
  "confidence": number,  // 0-1
}

TextMark {
  "start": number,
  "length": number,
  "kind": string | null,
  "suggestion": string | null,
  "char": string,
}
```

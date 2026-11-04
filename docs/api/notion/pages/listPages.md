# listPages

`GET /api/v1/projects/{projectId}/pages`

페이지 목록 (상태 필터, 재촬영 목록, 변경분 조회)

- **Auth**: PRODUCER, FINAL_REVIEWER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-008, SVR-010, APP-006, WEB-009, WEB-010, WEB-011

## URL Params
- `projectId`: number

## Query Strings
- `status`: PageStatus[]
- `updatedSince`: string(datetime) (returns changed pages only)

## Body
None

## Success Response
**200** 페이지 목록. 페이지가 없으면 items가 빈 배열 (앱은 촬영 안내)
```json
{
  "items": PageSummary[],
  "progress": Progress,
  "serverTime": string(datetime),  // send as updatedSince next time
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |

## Memo
- 주인, 관장, 관리자. 순번 순으로 전부 반환 (책 한 권은 페이징 없음).
- status로 거르기: 재촬영 목록은 status=RETAKE_REQUESTED (SVR-010), 검수 대기는 status=PROOF_DONE.
- 실시간 반영(3.2.3, 2초): 웹은 2~3초마다 updatedSince=직전 응답의 serverTime으로 호출해 바뀐 페이지만 받는다.
- 진행률(progress)은 updatedSince와 관계없이 항상 책 전체 기준.
- 서버 규칙: 페이지의 OCR·교열 작업이 실패해도 pages.updated_at을 갱신해, 폴링하는 화면이 실패를 알 수 있게 한다.

## Types
```
PageStatus =
  | "UPLOADED"
  | "OCR_DONE"
  | "PROOF_DONE"
  | "VERIFIED"
  | "RETAKE_REQUESTED"
  | "CORRECTION_PENDING"

PageSummary {
  "id": number,
  "seq": number,  // capture order
  "status": PageStatus,
  "reviewResult": "O" | "X_PHOTO" | "X_TEXT" | null,
  "detectedPageNo": string | null,  // printed page number
  "proofSkipped": boolean,
  "imageVersion": number,
  "captureMode": "SINGLE" | "DOUBLE",
  "thumbUrl": string(url),  // presigned, 5 min
  "processing": PageJob | null,  // job in progress or last failed
  "updatedAt": string(datetime),
}

Progress {
  "totalPages": number,
  "verifiedPages": number,
  "percent": number,  // 0-100
}

PageJob {
  "type": "OCR" | "PROOFREAD",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

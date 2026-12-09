# exportBook

`GET /api/v1/books/{bookId}/export`

완성 파일 다운로드 URL + 다운로드 기록

- **Auth**: PRODUCER, ADMIN
- **Client**: WEB
- **Requirements**: SVR-016, WEB-006

## URL Params
- `bookId`: number

## Query Strings
None

## Body
None

## Success Response
**200** 다운로드 URL
```json
{
  "downloadUrl": string(url),  // presigned, 5 min
  "expiresAt": string(datetime),
  "fileName": string,
  "format": "HWP" | "HWPX",
  "version": number,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | BOOK_NOT_FOUND | 책을 찾을 수 없습니다 |
| 404 | BOOK_FILE_NOT_FOUND | 완성된 도서 파일이 없습니다 |
| 409 | NOT_COMPLETED | 최종 승인이 끝나지 않은 도서입니다 |

## Memo
- 주인, 관리자. 한 번이라도 최종 승인된 책만 (그 외 409 NOT_COMPLETED, SVR-016 미승인 도서 안내).
- 마지막으로 최종 승인한 완성 파일의 5분짜리 다운로드 URL을 주고, 다운로드 기록(export_logs)을 남긴다. 완료 후 다시 열어(reopen) 고치는 중이어도 승인한 파일을 주며, 새로 변환한 파일은 승인 전까지 주지 않는다 (2026-12-09).
- 파일이 없으면 404 BOOK_FILE_NOT_FOUND (SVR-016 파일 없음 안내).

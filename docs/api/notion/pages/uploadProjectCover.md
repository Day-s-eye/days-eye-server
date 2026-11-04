# uploadProjectCover

`PUT /api/v1/projects/{projectId}/cover`

표지 이미지 업로드

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: WEB-005

## URL Params
- `projectId`: number

## Query Strings
None

## Body
`multipart/form-data`
```json
{
  "image": file,
}
```

## Success Response
**200** 업로드 완료
```json
{
  "coverUrl": string(url),  // presigned, 5 min
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_FILE | 지원하지 않는 파일이거나 크기가 너무 큽니다 (jpg, png만 가능 (10MB 이하)) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. jpg/png, 10MB 이하 (확장자와 매직 바이트로 검사).
- 기존 표지는 교체. S3 키는 projects.cover_key에 저장.
- 완료(COMPLETED)된 프로젝트는 409 INVALID_STATE.

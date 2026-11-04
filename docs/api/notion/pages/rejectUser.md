# rejectUser

`POST /api/v1/admin/users/{userId}/reject`

가입 반려 (사유, 결과 메일)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005, SVR-017, WEB-014

## URL Params
- `userId`: number

## Query Strings
None

## Body
```json
{
  "reason": string,  // max 255
}
```

## Success Response
**200** 반려 완료
```json
{
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "FINAL_REVIEWER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | ALREADY_PROCESSED | 이미 승인 또는 반려된 사용자입니다 |

## Memo
- 관리자만. 승인 대기 사용자만 (이미 처리됐으면 409). 동시에 처리해도 하나만 반영된다.
- 반려 사유, 처리자·시각 기록, 그 사용자의 리프레시 토큰 전부 폐기 후 결과 메일 발송.
- 반려된 사용자는 로그인할 수 없고, 이미 받은 액세스 토큰으로도 모든 인증 API가 403 ACCOUNT_REJECTED.

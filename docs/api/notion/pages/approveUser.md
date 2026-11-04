# approveUser

`POST /api/v1/admin/users/{userId}/approve`

가입 승인 (역할·소속 지정, 결과 메일)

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
  "role": "PRODUCER" | "FINAL_REVIEWER" | "ADMIN",
  "org": string,  // max 100
}
```

## Success Response
**200** 승인 완료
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
- 관리자만. 승인 대기(PENDING) 사용자만 (이미 처리됐으면 409 ALREADY_PROCESSED, SVR-005 이미 처리된 사용자는 변경 없음).
- 관리자 여럿이 동시에 승인·반려해도 하나만 반영되고 결과 메일도 한 번만 보낸다 (나머지는 409 ALREADY_PROCESSED).
- 역할(제작 담당자·관장·관리자)과 소속 기관을 정하고, 처리자·시각 기록 후 승인 결과 메일 발송 (SVR-005, SVR-017).

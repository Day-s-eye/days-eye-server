# getMe

`GET /api/v1/users/me`

내 정보·승인 상태 조회

- **Auth**: LOGIN
- **Client**: APP, WEB
- **Requirements**: SVR-001, APP-009, WEB-001

## URL Params
None

## Query Strings
None

## Body
None

## Success Response
**200** 내 정보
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
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |

## Memo
- 미승인 사용자도 호출 가능. 앱·웹은 approvalStatus로 승인 대기 화면을 보여준다. 반려된 사용자는 403 ACCOUNT_REJECTED.

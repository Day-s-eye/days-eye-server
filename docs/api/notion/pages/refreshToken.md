# refreshToken

`POST /api/v1/auth/refresh`

액세스 토큰 재발급

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-004, WEB-001

## URL Params
None

## Query Strings
None

## Body
```json
{
  "refreshToken": string,
}
```

## Success Response
**200** 재발급 성공
```json
{
  "accessToken": string,
  "accessTokenExpiresIn": number,  // seconds
  "refreshToken": string,
  "refreshTokenExpiresIn": number,  // seconds
  "user": MeResponse,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | REFRESH_TOKEN_INVALID | 다시 로그인해 주세요 |

## Memo
- refresh_tokens에서 token_hash로 찾아 만료·폐기 여부 확인.
- 성공 시 기존 리프레시 토큰은 폐기하고 새로 발급 (토큰 회전).

## Types
```
MeResponse {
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

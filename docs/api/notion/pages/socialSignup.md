# socialSignup

`POST /api/v1/auth/signup/social`

소셜 첫 가입 완료 (약관 동의·이름 입력)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-002

## URL Params
None

## Query Strings
None

## Body
```json
{
  "signupToken": string,  // valid 10 min
  "name": string,  // max 50
  "agreeTerms": true,
  "agreePrivacy": true,
}
```

## Success Response
**201** 가입 완료 (승인 대기)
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
| 401 | SIGNUP_TOKEN_INVALID | 가입 시간이 만료되었습니다. 소셜 로그인을 다시 진행해 주세요 |
| 409 | SOCIAL_ALREADY_LINKED | 이미 가입된 소셜 계정입니다 |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 (중복) |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- signupToken(소셜 로그인의 SIGNUP_REQUIRED 응답, 10분)에 담긴 소셜 계정으로 가입.
- users(PENDING, 이메일은 제공자가 준 값) + social_accounts 생성, 승인된 관리자(ADMIN) 전원에게 승인 요청 메일. 바로 토큰 발급 (승인 대기 화면용).
- 아이디·비밀번호는 없다 (loginId null). 그 사이 같은 소셜 계정이 가입됐으면 409 SOCIAL_ALREADY_LINKED, 같은 이메일이 가입됐으면 409 EMAIL_DUPLICATE. 같은 IP 분당 20회.

## Types
```
MeResponse {
  "id": number,
  "name": string,
  "email": string,
  "org": string | null,
  "approvalStatus": "PENDING" | "APPROVED" | "REJECTED",
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

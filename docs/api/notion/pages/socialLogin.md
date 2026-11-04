# socialLogin

`POST /api/v1/auth/social/{provider}`

구글·애플 로그인 (기존 회원은 토큰, 처음이면 가입 토큰)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-001, APP-001, WEB-001

## URL Params
- `provider`: "google" | "apple"

## Query Strings
None

## Body
```json
{
  "idToken": string,
  "name": string,  // optional, max 50
}
```

## Success Response
**200** 로그인 성공 또는 가입 필요
```json
{
  "result": "LOGGED_IN" | "SIGNUP_REQUIRED",
  "tokens": TokenResponse | null,
  "signupToken": string | null,  // valid 10 min
  "email": string | null,
  "name": string | null,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | SOCIAL_TOKEN_INVALID | 소셜 로그인 인증에 실패했습니다 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 |

## Memo
- 1차 구현에서는 보류 (추후 구현). 그동안 앱·웹은 아이디 로그인만 사용한다.
- ID 토큰 서명 검증 후 sub로 social_accounts 조회.
- 있으면 로그인 → result=LOGGED_IN + 토큰
- 없고, 같은 이메일의 기존 사용자가 있으며 제공자가 이메일 인증을 보장하면(email_verified) 기존 계정에 연결 후 로그인
- 없으면 result=SIGNUP_REQUIRED + 10분짜리 signupToken (약관 동의·이름 입력 화면으로)
- 애플은 이름을 첫 인증 때만 앱에 주므로, 앱이 받은 이름을 name으로 함께 보낸다.

## Types
```
TokenResponse {
  "accessToken": string,
  "accessTokenExpiresIn": number,  // seconds
  "refreshToken": string,
  "refreshTokenExpiresIn": number,  // seconds
  "user": MeResponse,
}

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

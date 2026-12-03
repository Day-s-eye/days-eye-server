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
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 (중복) |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- ID 토큰 확인: 서명(RS256, 제공자 공개키 목록), 발급자(구글 accounts.google.com, 애플 https://appleid.apple.com), 만료(60초 여유), 대상(aud)이 서버에 등록된 클라이언트 ID 중 하나인지.
- 구글 aud: 웹 클라이언트 ID(웹, Flutter의 serverClientId), iOS 클라이언트 ID (서버 설정 GOOGLE_CLIENT_IDS)
- 애플 aud: 앱 번들 ID(iOS), Services ID(웹·Android) (서버 설정 APPLE_CLIENT_IDS)
- 확인 후 sub로 social_accounts 조회.
- 있으면 로그인 → result=LOGGED_IN + 토큰
- 없고, 같은 이메일의 기존 사용자가 있으며 제공자가 이메일 인증을 보장하면(email_verified) 기존 계정에 연결 후 로그인. 보장하지 않으면 409 EMAIL_DUPLICATE
- 둘 다 없으면 result=SIGNUP_REQUIRED + 10분짜리 signupToken (약관 동의·이름 입력 화면으로). 이메일이 없거나 인증되지 않은 토큰은 401 SOCIAL_TOKEN_INVALID 애플은 이름을 첫 인증 때만 앱에 주므로, 앱이 받은 이름을 name으로 함께 보낸다 (가입 화면 기본값).
- 미승인 계정도 LOGGED_IN (승인 대기 화면으로, 아이디 로그인과 같음). 같은 IP 분당 20회.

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
  "role": "PRODUCER" | "ADMIN" | null,
  "loginId": string | null,
  "socialProviders": ("GOOGLE" | "APPLE")[],
  "lastLoginAt": string(datetime) | null,
  "createdAt": string(datetime),
}
```

# login

`POST /api/v1/auth/login`

아이디 로그인

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-001, APP-001, WEB-001

## URL Params
None

## Query Strings
None

## Body
```json
{
  "loginId": string,  // max 50
  "password": string,  // max 64
}
```

## Success Response
**200** 로그인 성공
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
| 401 | INVALID_CREDENTIALS | 아이디 또는 비밀번호가 일치하지 않습니다 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- 1) local_credentials에서 loginId로 찾음 → 2) locked_until 확인 → 3) BCrypt 대조 (실패 시 failed_login_count+1, 5회면 10분 잠금) → 4) 성공 시 실패 횟수 0, users.last_login_at 기록.
- 미승인(PENDING)도 토큰은 발급한다 (승인 대기 안내 화면용). 반려(REJECTED)는 403.
- 아이디가 없는 경우와 비밀번호가 틀린 경우는 같은 오류로 응답 (아이디 존재 여부 노출 방지).
- 잠금: 5번째로 틀린 응답부터 423. 잠긴 동안은 비밀번호가 맞아도 423이고, 10분이 지나면 실패 횟수를 0부터 다시 센다.
- 반려 여부는 비밀번호가 맞은 뒤에 확인한다 (틀린 비밀번호로 반려 여부를 알 수 없게).
- 실패 횟수는 동시에 여러 번 틀려도 빠짐없이 센다 (DB에서 직접 +1 또는 행 잠금).
- 없는 아이디도 BCrypt 비교를 한 번 돌려 응답 시간으로 아이디 존재가 드러나지 않게 한다.
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정).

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

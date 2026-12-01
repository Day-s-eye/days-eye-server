# changePassword

`PUT /api/v1/users/me/password`

비밀번호 변경 (모든 기기 로그아웃)

- **Auth**: LOGIN
- **Client**: APP, WEB
- **Requirements**: SVR-004, APP-009

## URL Params
None

## Query Strings
None

## Body
```json
{
  "currentPassword": string,  // max 64
  "newPassword": string,  // 8-64 chars, letters, digits, symbols
}
```

## Success Response
**204** 변경 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CURRENT_PASSWORD_MISMATCH | 현재 비밀번호가 일치하지 않습니다 (불일치) |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (8~64자, 영문·숫자·특수문자 포함) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 409 | NO_LOCAL_ACCOUNT | 소셜 로그인으로 가입한 계정입니다 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |

## Memo
- 현재 비밀번호 확인 후 새 비밀번호로 교체. 이 사용자의 리프레시 토큰 전부 폐기 → 다시 로그인 필요.
- 현재 비밀번호가 틀리면 로그인 실패 횟수에 합산한다 (5번째로 틀린 응답부터 423, 10분 잠금).
- 액세스 토큰을 가진 사람이 현재 비밀번호를 무작위로 맞혀 보는 것을 막기 위함.
- 잠긴 동안은 현재 비밀번호가 맞아도 423이고, 로그인도 423 (로그인 실패로 잠긴 경우도 같음).
- 이미 발급된 액세스 토큰은 만료(최대 30분)까지 유효하다. 반려된 사용자는 403 ACCOUNT_REJECTED.

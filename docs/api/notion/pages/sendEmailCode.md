# sendEmailCode

`POST /api/v1/auth/email-codes`

계정 복구 인증 코드 메일 발송

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-003, SVR-017, APP-003

## URL Params
None

## Query Strings
None

## Body
```json
{
  "email": string(email),  // max 255
  "purpose": "FIND_ID" | "RESET_PW",
}
```

## Success Response
**202** 발송 요청 완료
```json
{
  "expiresIn": number,  // seconds
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 404 | EMAIL_NOT_FOUND | 등록되지 않은 이메일입니다 |
| 409 | NO_LOCAL_ACCOUNT | 소셜 로그인으로 가입한 계정입니다 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- 6자리 코드를 만들어 해시만 email_codes에 저장하고 메일 발송. 유효시간 10분.
- 같은 이메일·용도로 60초 안에 다시 요청하면 429 (동시에 요청해도 코드는 하나만 발급).
- 같은 이메일로 최근 24시간 동안 10회를 넘게 발급하면 429 (용도 합산. 코드 무작위 대입과 메일 한도 소진 방지).
- 같은 IP에서 1분에 20회를 넘게 요청해도 429 (서버 메모리 기준, 값은 설정으로 조정).
- 소셜 전용 가입자는 찾을 아이디·재설정할 비밀번호가 없으므로 409 NO_LOCAL_ACCOUNT.

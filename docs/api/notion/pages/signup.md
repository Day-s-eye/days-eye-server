# signup

`POST /api/v1/auth/signup`

아이디 회원가입 (승인 대기 상태)

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-002, APP-002

## URL Params
None

## Query Strings
None

## Body
```json
{
  "loginId": string,  // 4-20 chars, a-z, 0-9
  "password": string,  // 8-64 chars, letters, digits, symbols
  "name": string,  // max 50
  "email": string(email),  // max 255
  "agreeTerms": true,
  "agreePrivacy": true,
}
```

## Success Response
**201** 가입 완료 (승인 대기)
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
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 409 | LOGIN_ID_DUPLICATE | 이미 사용 중인 아이디입니다 (중복) |
| 409 | EMAIL_DUPLICATE | 이미 가입된 이메일입니다 (중복) |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- users(PENDING) + local_credentials 행을 한 트랜잭션으로 생성하고, 승인된 관리자(ADMIN) 전원에게 승인 요청 메일을 보낸다
- (받는 사람마다 notification_logs 1행, 트랜잭션이 커밋된 뒤 발송).
- 토큰은 발급하지 않음 (가입 후 로그인 화면으로 이동, APP-002).
- 같은 아이디·이메일로 동시에 가입하면 하나만 성공하고 나머지는 409 (DB 중복 제약으로 판단).
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정. 관리자 메일 폭주 방지).

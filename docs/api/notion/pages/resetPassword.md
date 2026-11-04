# resetPassword

`POST /api/v1/auth/reset-password`

비밀번호 재설정

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-003, APP-003

## URL Params
None

## Query Strings
None

## Body
```json
{
  "email": string(email),  // max 255
  "code": string,
  "newPassword": string,  // 8-64 chars, letters, digits, symbols
}
```

## Success Response
**204** 변경 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CODE_MISMATCH | 인증 코드가 일치하지 않습니다 |
| 400 | CODE_EXPIRED | 인증 코드가 만료되었습니다 |
| 400 | CODE_ATTEMPTS_EXCEEDED | 인증 코드 입력 횟수를 초과했습니다. 코드를 다시 받아주세요 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- 새 비밀번호 규칙 확인(입력 검증 단계, 코드 시도 횟수를 세지 않음) → 코드 확인 → password_hash 변경 → 잠금·실패 횟수 초기화 → 그 사용자의 리프레시 토큰 전부 폐기 (모든 기기 로그아웃, 7.3).
- 코드 규칙: 이 API의 용도(RESET_PW)로 발급된 코드 중 가장 최근 것만 유효 (다른 용도 코드는 CODE_MISMATCH).
- 사용하면 used_at을 기록해 다시 쓸 수 없음 (동시에 제출해도 한 번만 사용됨). 틀리면 attempt_count+1.
- 틀린 입력 5회까지는 CODE_MISMATCH, 그 뒤로는 맞아도 CODE_ATTEMPTS_EXCEEDED (코드를 다시 받아야 함).
- 코드가 없거나 이미 쓴 코드면 CODE_MISMATCH, 10분이 지났으면 CODE_EXPIRED.
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정).

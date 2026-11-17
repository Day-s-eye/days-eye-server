# findLoginId

`POST /api/v1/auth/find-id`

아이디 찾기 (메일로 안내)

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
}
```

## Success Response
**200** 아이디 안내 메일 발송 완료
```json
{
  "maskedLoginId": string,  // e.g. hon****
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CODE_MISMATCH | 인증 코드가 일치하지 않습니다 |
| 400 | CODE_EXPIRED | 인증 코드가 만료되었습니다 |
| 400 | CODE_ATTEMPTS_EXCEEDED | 인증 코드 입력 횟수를 초과했습니다. 코드를 다시 받아주세요 |
| 429 | TOO_MANY_REQUESTS | 잠시 후 다시 시도해 주세요 |

## Memo
- 코드 확인 후 아이디 전체는 메일로 보내고(SVR-003 완료 조건), 화면에는 가린 아이디만 보여준다.
- 코드 규칙: 이 API의 용도(FIND_ID)로 발급된 코드 중 가장 최근 것만 유효 (다른 용도 코드는 CODE_MISMATCH).
- 사용하면 used_at을 기록해 다시 쓸 수 없음 (동시에 제출해도 한 번만 사용됨). 틀리면 attempt_count+1.
- 틀린 입력 5회까지는 CODE_MISMATCH, 그 뒤로는 맞아도 CODE_ATTEMPTS_EXCEEDED (코드를 다시 받아야 함).
- 코드가 없거나 이미 쓴 코드면 CODE_MISMATCH, 10분이 지났으면 CODE_EXPIRED.
- 같은 IP에서 1분에 20회를 넘게 요청하면 429 (서버 메모리 기준, 값은 설정으로 조정).

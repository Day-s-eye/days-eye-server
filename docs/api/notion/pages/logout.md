# logout

`POST /api/v1/auth/logout`

로그아웃 (리프레시 토큰 폐기)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: SVR-004, APP-009, WEB-002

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
**204** 로그아웃 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |

## Memo
- 해당 리프레시 토큰만 폐기 (다른 기기 로그인은 유지).
- 액세스 토큰이 만료된 상태에서도 로그아웃할 수 있도록 인증 헤더는 요구하지 않음.
- 이미 폐기된 토큰이어도 204 (여러 번 눌러도 같은 결과).

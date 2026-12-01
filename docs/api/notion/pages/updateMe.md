# updateMe

`PATCH /api/v1/users/me`

내 이름 수정

- **Auth**: APPROVED
- **Client**: APP, WEB
- **Requirements**: SVR-001

## URL Params
None

## Query Strings
None

## Body
```json
{
  "name": string,  // optional, max 50
}
```

## Success Response
**200** 수정한 내 정보
```json
{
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

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 승인된 사용자만 (미승인은 403 NOT_APPROVED). 바꿀 수 있는 것은 이름뿐이다.
- 앞뒤 공백은 지우고 저장한다. 비우거나 null이면 400.
- 이메일·소속·역할은 바꾸지 않는다 (이메일 변경은 인증 절차가 필요해 보류, 소속·역할은 관리자가 정함).
- 정의되지 않은 필드를 보내면 무시하지 않고 400 INVALID_INPUT으로 거부한다.
- 웹 설정 화면용으로 팀 합의로 추가함 (2026-12-01).

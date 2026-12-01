# changeUserRole

`PUT /api/v1/admin/users/{userId}/role`

역할 변경 (관리자 지정·해제, 마지막 관리자 보호)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005

## URL Params
- `userId`: number

## Query Strings
None

## Body
```json
{
  "role": "PRODUCER" | "ADMIN",
}
```

## Success Response
**200** 변경 완료 (또는 이미 그 역할)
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
  "processedBy": { "id": number, "name": string } | null,
  "processedAt": string(datetime) | null,
  "rejectReason": string | null,
  "createdAt": string(datetime),
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (승인된 사용자만 역할을 바꿀 수 있습니다 / 완료되지 않은 책이 있는 사용자는 관리자로 바꿀 수 없습니다) |
| 409 | LAST_ADMIN | 승인된 관리자가 한 명도 남지 않게 됩니다. 다른 관리자를 먼저 지정해 주세요 |

## Memo
- 관리자만. 승인된(APPROVED) 사용자만 바꿀 수 있다. 승인 대기·반려된 사용자는 409 INVALID_STATE (역할은 가입 승인 때 정한다).
- 없거나 탈퇴한 사용자는 404 USER_NOT_FOUND. 지금과 같은 역할을 보내면 바꾸지 않고 200.
- 관리자를 제작 담당자로 내릴 때, 승인된 관리자가 그 사람 한 명뿐이면 409 LAST_ADMIN (본인을 내리는 것도 같음). 동시에 여러 명을 내려도 한 명은 남는다.
- 제작 담당자를 관리자로 올릴 때, 그 사람의 프로젝트에 완료되지 않은 책이 있으면 409 INVALID_STATE. 촬영·검수·승인은 주인(제작 담당자)만 할 수 있어 진행 중인 책이 멈추기 때문. 책을 마치거나 지운 뒤에 바꾼다.
- 역할은 요청마다 DB에서 읽으므로 바꾼 사람의 다음 요청부터 바로 적용된다 (다시 로그인할 필요 없음). 메일은 보내지 않는다.
- 웹 관리자 설정 화면(관리자 계정 추가·권한 해제)용으로 팀 합의로 추가함 (2026-12-01).

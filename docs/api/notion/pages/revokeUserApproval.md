# revokeUserApproval

`POST /api/v1/admin/users/{userId}/revoke`

승인 해제 (승인 대기로 되돌림, 토큰 폐기)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005

## URL Params
- `userId`: number

## Query Strings
None

## Body
None

## Success Response
**200** 해제 완료. approvalStatus=PENDING, role=PRODUCER, processedBy·processedAt은 이번 처리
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
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | USER_NOT_FOUND | 사용자를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (승인된 사용자만 승인 해제할 수 있습니다 / 관리자는 승인 해제할 수 없습니다. 먼저 제작 담당자로 바꿔 주세요) |

## Memo
- 관리자만. 요청 본문 없음. 승인된(APPROVED) 제작 담당자(PRODUCER)만 대상이다.
- 관리자(본인 포함)는 409 INVALID_STATE. 먼저 역할 변경으로 제작 담당자로 내린 뒤 해제한다 (마지막 관리자 보호는 역할 변경이 맡는다).
- 승인 대기·반려된 사용자는 409 INVALID_STATE. 없거나 탈퇴한 사용자는 404 USER_NOT_FOUND. 대상 행을 잠그고 처리하므로 동시에 눌러도 하나만 반영되고 나머지는 409.
- 승인 상태를 PENDING으로 바꾸고 역할(PRODUCER)과 소속은 그대로 둔다. 반려 사유는 null, 처리자·시각은 이번 관리자·시각으로 기록한다. 서버 로그에 처리자와 대상을 남긴다.
- 그 사용자의 리프레시 토큰을 전부 폐기한다. 승인 상태는 요청마다 DB에서 읽으므로 남은 액세스 토큰으로도 다음 요청부터 403 NOT_APPROVED (승인 대기에서 허용되는 4개 API만 가능).
- 프로젝트·책·작업은 그대로 둔다 (진행 중인 작업도 계속 돈다). 다시 승인(approveUser)하면 이어서 작업할 수 있다. 메일은 보내지 않는다.
- 웹 가입 승인 화면의 "승인 해제"용으로 팀 합의로 추가함 (2026-12-02).

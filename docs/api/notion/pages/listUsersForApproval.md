# listUsersForApproval

`GET /api/v1/admin/users`

사용자 목록 (승인 상태·역할 필터)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: SVR-005, WEB-014

## URL Params
None

## Query Strings
- `approvalStatus`: "PENDING" | "APPROVED" | "REJECTED" (default PENDING)
- `role`: "PRODUCER" | "ADMIN"
- `q`: string
- `page`: number (default 0)
- `size`: number (default 20)

## Body
None

## Success Response
**200** 사용자 목록
```json
{
  "items": AdminUser[],
  "page": number,
  "size": number,
  "totalCount": number,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 관리자만. 기본은 승인 대기(PENDING)만, 가입 순(오래된 것부터). 탈퇴한 사용자는 나오지 않는다.
- 관리자 명단은 approvalStatus=APPROVED&role=ADMIN.
- 웹에 관리자 화면이 없으면 1차로는 Swagger(/api/swagger-ui.html, 운영에서도 CloudFront /api/*로 접근)에서 직접 호출 (요구사항명세서 미결 사항).

## Types
```
AdminUser {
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

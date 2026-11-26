# getAdminStats

`GET /api/v1/admin/stats`

전체 현황 (사용자·책·작업 수)

- **Auth**: ADMIN
- **Client**: WEB
- **Requirements**: 3.3.2, WEB-016

## URL Params
None

## Query Strings
None

## Body
None

## Success Response
**200** 현황
```json
{
  "users": {
    "pending": number,
    "approved": number,
    "rejected": number,
  },
  "booksByStatus": {
    "CAPTURING": number,
    "METADATA_RUNNING": number,
    "METADATA_REVIEW": number,
    "CONVERTING": number,
    "FINAL_REVIEW": number,
    "COMPLETED": number,
  },
  "jobsByStatus": {
    "PENDING": number,
    "RUNNING": number,
    "DONE": number,
    "FAILED": number,
    "CANCELED": number,
  },
  "totalPages": number,
  "generatedAt": string(datetime),
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |

## Memo
- 관리자만. 사용자 승인 상태별, 책 진행 단계별, 작업 상태별 수 (3.3.2 관리자 전체 현황). 탈퇴한 사용자는 세지 않는다.
- 대기 작업 수(jobsByStatus.PENDING)는 운영 모니터링(INF-004)에서 보는 값과 같은 기준.
- 삭제된 프로젝트·책은 집계에서 제외한다.

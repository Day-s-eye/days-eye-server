# completeVerification

`POST /api/v1/projects/{projectId}/verify-complete`

검증 완료 → 메타데이터 작업 등록

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-013, SVR-018, WEB-012

## URL Params
- `projectId`: number

## Query Strings
None

## Body
None

## Success Response
**202** 메타데이터 작업 등록
```json
{
  "projectStatus": ProjectStatus,
  "job": ProjectJob,
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 409 | PAGES_NOT_VERIFIED | 검증이 끝나지 않은 페이지가 있습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 프로젝트가 CAPTURING일 때만.
- 막는 조건 (SVR-013): 페이지가 없음, O 판정이 안 된 페이지, 재촬영 대기 페이지, 1부터 마지막 순번 사이의 빈 순번(촬영 누락). 하나라도 있으면 409 PAGES_NOT_VERIFIED + 해당 목록.
- 통과하면 한 트랜잭션으로 프로젝트를 METADATA_RUNNING으로 바꾸고 METADATA 작업 등록 (SVR-018). 이 시점부터 페이지 텍스트는 고정된다.
- 작업이 실패하면 프로젝트는 METADATA_RUNNING에 머물고 상세의 currentJob이 FAILED로 보인다. 재처리는 관리자 작업 재처리 API로.

## Types
```
ProjectStatus =
  | "CAPTURING"
  | "METADATA_RUNNING"
  | "METADATA_REVIEW"
  | "CONVERTING"
  | "FINAL_REVIEW"
  | "COMPLETED"

ProjectJob {
  "type": "METADATA" | "HWP_EXPORT",
  "status": "PENDING" | "RUNNING" | "FAILED",
  "lastError": string | null,
}
```

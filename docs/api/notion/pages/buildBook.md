# buildBook

`POST /api/v1/projects/{projectId}/build`

HWP 변환 작업 등록 (실패 시 재요청)

- **Auth**: PRODUCER
- **Client**: WEB
- **Requirements**: SVR-015, SVR-018, WEB-012

## URL Params
- `projectId`: number

## Query Strings
None

## Body
None

## Success Response
**202** 변환 작업 등록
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
| 409 | METADATA_NOT_READY | 메타데이터가 아직 만들어지지 않았습니다 |
| 409 | JOB_IN_PROGRESS | 이미 진행 중인 작업이 있습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 프로젝트가 METADATA_REVIEW일 때만. 메타데이터가 없으면 409 METADATA_NOT_READY.
- 한 트랜잭션으로 프로젝트를 CONVERTING으로 바꾸고 최신 메타데이터 버전으로 HWP_EXPORT 작업 등록 (SVR-015, SVR-018).
- 변환이 끝나면 워커가 완성 파일을 저장하고 프로젝트를 FINAL_REVIEW로 바꾸며, 제작 담당자에게 변환 완료 메일 (SVR-017).
- 변환이 실패하면 프로젝트는 METADATA_REVIEW로 돌아가고 currentJob에 실패 사유가 남는다. 다시 이 API를 부르면 재시도 (SVR-015 실패 시 사유 안내 및 재시도).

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

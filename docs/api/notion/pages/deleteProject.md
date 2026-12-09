# deleteProject

`DELETE /api/v1/projects/{projectId}`

프로젝트 삭제 (안의 책 전부, 완료 책이 있으면 관리자만)

- **Auth**: PRODUCER, ADMIN
- **Client**: APP, WEB
- **Requirements**: SVR-006, WEB-008

## URL Params
- `projectId`: number

## Query Strings
None

## Body
None

## Success Response
**204** 삭제 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | NOT_APPROVED, ACCOUNT_REJECTED, FORBIDDEN | 인증·권한 공통 |
| 404 | PROJECT_NOT_FOUND | 프로젝트를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 (완료된 책이 있는 프로젝트는 관리자만 삭제할 수 있습니다) |

## Memo
- 주인 또는 관리자. 완료(COMPLETED)된 책이나 완료했다가 다시 연(reopen) 책이 하나라도 있으면 관리자만 삭제할 수 있다 (주인이 요청하면 409 INVALID_STATE). 완성본은 도서관 자산이라 실수로 지우지 않게 하려는 것.
- 실제로 지우지 않고 projects.deleted_at에 시각만 기록한다 (삭제 표시 방식). 이력(다운로드 기록, 작업 시도 이력)은 남고, 필요하면 관리자가 DB에서 복구할 수 있다.
- 한 트랜잭션으로: deleted_at 기록 → 이 프로젝트의 모든 책의 대기·진행 중 작업을 CANCELED로 (끝나지 않은 시도 이력 job_attempts도 CANCELED로 닫음). 늦게 끝난 워커 결과는 완료 보고 규칙(아직 내 작업인지 확인)으로 버려진다.
- 삭제 후에는 이 프로젝트와 그 아래 책·페이지를 모든 API가 없는 것으로 취급한다 (목록에서 제외, 조회는 404).
- S3 파일은 바로 지우지 않는다 (정리 시점은 인프라 단계에서 결정).
- 요구사항명세서 SVR-006에 없는 기능을 팀 합의로 추가함.

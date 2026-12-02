# deletePage

`DELETE /api/v1/pages/{pageId}`

사진 삭제 (실제 삭제, 뒤 순번 당김, 촬영 단계만)

- **Auth**: PRODUCER
- **Client**: APP
- **Requirements**: SVR-010, APP-007

## URL Params
- `pageId`: number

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
| 404 | PAGE_NOT_FOUND | 페이지를 찾을 수 없습니다 |
| 409 | INVALID_STATE | 현재 진행 단계에서는 할 수 없는 작업입니다 |

## Memo
- 주인만. 책이 CAPTURING일 때만 (그 외 409 INVALID_STATE). 페이지 상태와 관계없이 지울 수 있다.
- 실제로 지운다 (페이지, 모든 버전의 사진·텍스트, 이 페이지의 작업 기록). 촬영 단계에서 잘못 찍은 사진을 없애는 용도라 이력을 남기지 않는다. 처리 중이던 작업의 결과는 반영되지 않는다.
- 같은 트랜잭션에서 뒤 순번을 하나씩 당겨 순번이 빈칸 없이 이어지게 한다 (검증 완료의 빠진 순번 검사에 걸리지 않게).
- S3 파일(모든 버전의 원본·썸네일)은 커밋 후에 지운다. 파일을 지우지 못해도 응답은 성공이다.
- 순번이 바뀌므로 앱은 이 책의 업로드 대기열이 비어 있을 때만 지우고, 지운 뒤 페이지 목록을 updatedSince 없이 다시 불러온다 (변경분 조회에는 지운 페이지가 나오지 않음).

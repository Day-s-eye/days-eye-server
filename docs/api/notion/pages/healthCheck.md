# healthCheck

`GET /api/v1/health`

서버 상태 확인 (배포·모니터링용)

- **Auth**: NONE
- **Client**: APP, WEB
- **Requirements**: INF-001, INF-004

## URL Params
None

## Query Strings
None

## Body
None

## Success Response
**200** 정상
```json
{
  "status": "UP" | "DOWN",
  "db": "UP" | "DOWN",
  "version": string,
  "time": string(datetime),
}
```

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 503 | SERVICE_UNAVAILABLE | 서버가 준비되지 않았습니다 |

## Memo
- 인증 없음. 배포 후 확인과 서버 cron 상태 확인 스크립트(1분 간격, 3회 연속 실패 시 메일)용 (INF-001 재시작 확인, INF-004 모니터링).
- 운영(prod)의 CloudFront Origin 헤더 검증에서 제외한다 (cron은 CloudFront를 거치지 않고 서버 안에서 직접 호출).
- DB 연결까지 확인해서 실패하면 503.

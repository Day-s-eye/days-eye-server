# withdraw

`DELETE /api/v1/users/me`

회원 탈퇴 (비밀번호 또는 소셜 ID 토큰으로 본인 확인, 진행 중 책 삭제·완료 책 보존, 계정 익명화)

- **Auth**: LOGIN
- **Client**: APP, WEB
- **Requirements**: SVR-001

## URL Params
None

## Query Strings
None

## Body
```json
{
  "password": string,  // optional, max 64
  "idToken": string,  // optional, max 8192
}
```

## Success Response
**204** 탈퇴 완료

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |
| 400 | CURRENT_PASSWORD_MISMATCH | 현재 비밀번호가 일치하지 않습니다 (불일치) |
| 400 | INVALID_INPUT | 입력값이 올바르지 않습니다 (필수 항목입니다 / 본인 확인 실패) |
| 401 | UNAUTHORIZED, TOKEN_EXPIRED, TOKEN_INVALID | 인증·권한 공통 |
| 403 | ACCOUNT_REJECTED | 가입이 반려된 계정입니다 |
| 409 | LAST_ADMIN | 승인된 관리자가 한 명도 남지 않게 됩니다. 다른 관리자를 먼저 지정해 주세요 |
| 423 | ACCOUNT_LOCKED | 로그인 시도가 많아 잠시 잠겼습니다 |

## Memo
- 미승인 사용자도 호출 가능 (가입 신청 취소). 반려된 사용자는 403 ACCOUNT_REJECTED.
- 본인을 다시 확인한다.
- 아이디 계정(소셜을 연결했어도): password 필수. 틀리면 400 CURRENT_PASSWORD_MISMATCH이고 로그인 실패 횟수에 합산한다 (5번째로 틀린 응답부터 423, 10분 잠금)
- 소셜로만 가입한 계정: idToken 필수 (앱·웹이 구글·애플 로그인을 다시 해서 받은 ID 토큰). 서명·만료·대상을 확인하고 내 계정에 연결된 소셜 계정이어야 한다. 아니면 400 INVALID_INPUT (fields idToken)
- 승인된 관리자가 본인 한 명뿐이면 409 LAST_ADMIN (운영자가 없어지지 않게).
- 한 트랜잭션으로:
- 1. 내 프로젝트의 완료되지 않은 책은 삭제 표시하고 대기·진행 중 작업을 CANCELED로. 완료(COMPLETED)된 책과 완료했다가 다시 연(reopen) 책은 도서관 자산이라 남기고 관리자가 계속 볼 수 있다. 남은 책이 없는 프로젝트는 삭제 표시 2. 계정을 익명으로: 이름 '탈퇴한 사용자', 이메일 withdrawn-{id}@deleted.invalid, 소속 null, withdrawn_at 기록. 보낸 메일 기록(notification_logs)의 내 주소도 같은 익명 주소로 3. 로그인 수단(아이디·비밀번호, 소셜 연결)과 인증 코드 기록을 지우고 리프레시 토큰을 전부 폐기
- 탈퇴한 뒤에는 남은 액세스 토큰으로 호출해도 401 UNAUTHORIZED, 로그인은 아이디가 없는 것과 같다 (401 INVALID_CREDENTIALS).
- 같은 아이디·이메일로 바로 다시 가입할 수 있다 (새 계정, 다시 승인 필요).
- 앱스토어 심사 기준(앱 안에서 계정 삭제)을 위한 기능. 요구사항명세서에 없는 기능을 팀 합의로 추가함 (2026-11-27).

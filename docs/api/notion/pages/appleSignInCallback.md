# appleSignInCallback

`POST /api/v1/auth/apple/callback`

Android 애플 로그인 결과를 앱으로 전달 (애플이 호출, 303)

- **Auth**: NONE
- **Client**: APP
- **Requirements**: SVR-001

## URL Params
None

## Query Strings
None

## Body
`application/x-www-form-urlencoded`
```json
{
  "code": string,  // optional
  "id_token": string,  // optional
  "state": string,  // optional
  "user": string,  // optional
  "error": string,  // optional
}
```

## Success Response

## Error Response
| Status | Code | 설명 |
| --- | --- | --- |

## Memo
- Android에는 애플 로그인이 없어 앱(sign_in_with_apple)이 애플 웹 로그인을 연다. 애플은 로그인 결과를 이 주소로 form_post하고, 서버는 받은 값(code, id_token, state, user, error만)을 그대로 붙여 앱 주소로 303 보낸다:
- `intent://callback?{받은 값}#Intent;package={앱 패키지};scheme=signinwithapple;end`.
- 앱은 받은 id_token으로 POST /auth/social/{provider}(provider=apple)를 부른다 (aud는 Services ID). 서버는 이 단계에서 토큰을 확인·저장하지 않는다.
- 애플 개발자 계정의 Services ID Return URL에 이 주소(https://{도메인}/api/v1/auth/apple/callback)를 등록한다.
- JSON이 아닌 요청·응답을 쓰는 유일한 API (애플이 정한 형식).

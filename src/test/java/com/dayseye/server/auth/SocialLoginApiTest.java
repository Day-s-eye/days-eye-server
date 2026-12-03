package com.dayseye.server.auth;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static com.dayseye.server.support.ApiAssertions.assertFieldError;
import static com.dayseye.server.support.ApiAssertions.eventually;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeIdentityProvider;
import com.dayseye.server.support.FakeIdentityProvider.Signer;
import com.dayseye.server.support.FakeMailGateway;
import com.dayseye.server.support.TestAccounts;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** 구글·애플 로그인 (POST /auth/social/{provider}), 소셜 첫 가입 (POST /auth/signup/social), Android 애플 결과 전달 */
@IntegrationTest
class SocialLoginApiTest {

    private static final String GOOGLE = "/api/v1/auth/social/google";
    private static final String APPLE = "/api/v1/auth/social/apple";
    private static final String SIGNUP = "/api/v1/auth/signup/social";
    private static final String SEED_ADMIN_EMAIL = "admin@dayseye.local";
    private static final String ME = "/api/v1/users/me";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    FakeMailGateway mailGateway;

    ApiClient api;
    FakeIdentityProvider idp;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        idp = FakeIdentityProvider.instance();
    }

    @Test
    void 처음_구글_로그인이면_가입_토큰을_받고_가입하면_승인_대기로_로그인된다() {
        String sub = newSub();
        String email = sub + "@gmail.test";

        JsonNode first = ok(api.post(GOOGLE, idToken(idp.google(sub, email, "김구글"))));
        assertThat(first.get("result").asString()).isEqualTo("SIGNUP_REQUIRED");
        assertThat(first.get("tokens").isNull()).isTrue();
        assertThat(first.get("email").asString()).isEqualTo(email);
        assertThat(first.get("name").asString()).isEqualTo("김구글");

        HttpResponse<String> signup = api.post(SIGNUP, signupBody(first.get("signupToken").asString(), "김구글"));
        assertThat(signup.statusCode()).as(signup.body()).isEqualTo(201);
        JsonNode user = ApiClient.json(signup).get("user");
        assertThat(user.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(user.get("loginId").isNull()).isTrue();
        assertThat(user.get("socialProviders").get(0).asString()).isEqualTo("GOOGLE");
        assertThat(ApiClient.json(signup).get("accessToken").asString()).isNotBlank();
        eventually(() -> mailGateway.sentTo(SEED_ADMIN_EMAIL).stream()
                .anyMatch(m -> m.body().contains(email) && m.body().contains("Google 계정")));

        JsonNode again = ok(api.post(GOOGLE, idToken(idp.google(sub, email, "김구글"))));
        assertThat(again.get("result").asString()).isEqualTo("LOGGED_IN");
        assertThat(again.get("signupToken").isNull()).isTrue();
        assertThat(again.get("tokens").get("user").get("id").asLong()).isEqualTo(user.get("id").asLong());
    }

    @Test
    void 같은_이메일의_아이디_계정이_있으면_연결하고_로그인한다() {
        TestAccounts.Account account = TestAccounts.signUp(api);
        String sub = newSub();

        JsonNode result = ok(api.post(GOOGLE, idToken(idp.google(sub, account.email(), "홍길동"))));

        assertThat(result.get("result").asString()).isEqualTo("LOGGED_IN");
        JsonNode user = result.get("tokens").get("user");
        assertThat(user.get("id").asLong()).isEqualTo(account.userId());
        assertThat(user.get("loginId").asString()).isEqualTo(account.loginId());
        assertThat(user.get("socialProviders").get(0).asString()).isEqualTo("GOOGLE");
    }

    @Test
    void 같은_이메일이_있는데_제공자가_이메일_인증을_보장하지_않으면_409() {
        TestAccounts.Account account = TestAccounts.signUp(api);
        String token = FakeIdentityProvider.token(idp.signer("google"), FakeIdentityProvider.GOOGLE_ISSUER,
                FakeIdentityProvider.GOOGLE_WEB, newSub(), Duration.ofMinutes(5), Map.of("email", account.email(), "email_verified", false));

        assertFieldError409(api.post(GOOGLE, idToken(token)));
        // 인증 안 된 이메일로는 새로 가입할 수도 없다
        String fresh = FakeIdentityProvider.token(idp.signer("google"), FakeIdentityProvider.GOOGLE_ISSUER,
                FakeIdentityProvider.GOOGLE_WEB, newSub(), Duration.ofMinutes(5), Map.of("email", newSub() + "@x.test", "email_verified", false));
        assertError(api.post(GOOGLE, idToken(fresh)), 401, "SOCIAL_TOKEN_INVALID");
    }

    @Test
    void 반려된_계정은_403() {
        TestAccounts.Account account = TestAccounts.signUp(api);
        jdbc.update("UPDATE users SET approval_status = 'REJECTED', reject_reason = '테스트' WHERE id = ?", account.userId());

        assertError(api.post(GOOGLE, idToken(idp.google(newSub(), account.email(), "홍길동"))), 403, "ACCOUNT_REJECTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM social_accounts WHERE user_id = ?", Integer.class, account.userId())).isZero();
    }

    @Test
    void 위조_만료_다른_대상_다른_발급자_토큰은_401() {
        String sub = newSub();
        Map<String, Object> claims = Map.of("email", sub + "@gmail.test", "email_verified", true);
        String issuer = FakeIdentityProvider.GOOGLE_ISSUER;
        String aud = FakeIdentityProvider.GOOGLE_WEB;

        assertInvalid(GOOGLE, FakeIdentityProvider.token(FakeIdentityProvider.newSigner(), issuer, aud, sub, Duration.ofMinutes(5), claims));
        assertInvalid(GOOGLE, FakeIdentityProvider.token(idp.signer("google"), issuer, aud, sub, Duration.ofMinutes(-5), claims));
        assertInvalid(GOOGLE, FakeIdentityProvider.token(idp.signer("google"), issuer, "someone-else", sub, Duration.ofMinutes(5), claims));
        assertInvalid(GOOGLE, FakeIdentityProvider.token(idp.signer("google"), "https://evil.test", aud, sub, Duration.ofMinutes(5), claims));
        assertInvalid(GOOGLE, idp.apple(sub, sub + "@icloud.test")); // 애플 토큰을 구글로
        assertInvalid(GOOGLE, "not-a-jwt");
        // 서명을 바꾼 토큰
        String good = idp.google(sub, sub + "@gmail.test", "이름");
        assertInvalid(GOOGLE, good.substring(0, good.lastIndexOf('.') + 1) + "AAAA");
    }

    @Test
    void 공개키가_바뀌면_새_목록을_받아_확인한다() {
        Signer rotated = idp.rotate("google");
        String sub = newSub();
        String token = FakeIdentityProvider.token(rotated, FakeIdentityProvider.GOOGLE_ISSUER, FakeIdentityProvider.GOOGLE_IOS,
                sub, Duration.ofMinutes(5), Map.of("email", sub + "@gmail.test", "email_verified", true));

        assertThat(ok(api.post(GOOGLE, idToken(token))).get("result").asString()).isEqualTo("SIGNUP_REQUIRED");
    }

    @Test
    void 애플은_첫_로그인_때_보낸_이름을_쓰고_email_verified_문자열도_인정한다() {
        String sub = newSub();
        String email = sub + "@privaterelay.appleid.test";

        JsonNode first = ok(api.post(APPLE, ApiClient.body(Map.of("idToken", idp.apple(sub, email), "name", "이애플"))));

        assertThat(first.get("result").asString()).isEqualTo("SIGNUP_REQUIRED");
        assertThat(first.get("name").asString()).isEqualTo("이애플");
        HttpResponse<String> signup = api.post(SIGNUP, signupBody(first.get("signupToken").asString(), "이애플"));
        assertThat(signup.statusCode()).as(signup.body()).isEqualTo(201);
        assertThat(ApiClient.json(signup).get("user").get("socialProviders").get(0).asString()).isEqualTo("APPLE");
        // 웹·Android용 Services ID 대상 토큰도 같은 계정으로 로그인
        String webToken = FakeIdentityProvider.token(idp.signer("apple"), FakeIdentityProvider.APPLE_ISSUER,
                FakeIdentityProvider.APPLE_SERVICES, sub, Duration.ofMinutes(5), Map.of("email", email, "email_verified", "true"));
        assertThat(ok(api.post(APPLE, idToken(webToken))).get("result").asString()).isEqualTo("LOGGED_IN");
    }

    @Test
    void 가입_토큰_오류와_중복() {
        assertError(api.post(SIGNUP, signupBody("forged.token.value", "이름")), 401, "SIGNUP_TOKEN_INVALID");

        String sub = newSub();
        String email = sub + "@gmail.test";
        String signupToken = ok(api.post(GOOGLE, idToken(idp.google(sub, email, "이름")))).get("signupToken").asString();
        assertThat(api.post(SIGNUP, signupBody(signupToken, "이름")).statusCode()).isEqualTo(201);
        assertError(api.post(SIGNUP, signupBody(signupToken, "이름")), 409, "SOCIAL_ALREADY_LINKED");

        // 가입 토큰을 받은 뒤 같은 이메일로 다른 사람이 먼저 가입
        String other = newSub();
        String otherEmail = other + "@gmail.test";
        String otherToken = ok(api.post(GOOGLE, idToken(idp.google(other, otherEmail, "이름")))).get("signupToken").asString();
        HttpResponse<String> local = api.post(TestAccounts.SIGNUP,
                TestAccounts.signupBody(TestAccounts.newLoginId(), otherEmail, TestAccounts.PASSWORD));
        assertThat(local.statusCode()).isEqualTo(201);
        assertError(api.post(SIGNUP, signupBody(otherToken, "이름")), 409, "EMAIL_DUPLICATE");

        assertFieldError(api.post(SIGNUP, ApiClient.body(Map.of("signupToken", signupToken, "name", "이름",
                "agreeTerms", false, "agreePrivacy", true))), "INVALID_INPUT", "agreeTerms");
    }

    @Test
    void 제공자는_google_apple만() {
        assertFieldError(api.post("/api/v1/auth/social/kakao", idToken("x")), "INVALID_INPUT", "provider");
        assertFieldError(api.post(GOOGLE, "{}"), "INVALID_INPUT", "idToken");
    }

    @Test
    void Android_애플_로그인_결과는_앱_주소로_넘긴다() throws Exception {
        String form = "code=abc&id_token=eyJ.x.y&state=s1&user=" + java.net.URLEncoder.encode("{\"name\":{\"firstName\":\"애플\"}}", StandardCharsets.UTF_8)
                + "&other=drop";
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + environment.getRequiredProperty("local.server.port")
                        + "/api/v1/auth/apple/callback"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();

        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(303);
        String location = response.headers().firstValue("Location").orElseThrow();
        assertThat(location).startsWith("intent://callback?code=abc&id_token=eyJ.x.y&state=s1&user=")
                .endsWith("#Intent;package=" + FakeIdentityProvider.ANDROID_PACKAGE + ";scheme=signinwithapple;end")
                .doesNotContain("other");
        assertThat(URLDecoder.decode(location, StandardCharsets.UTF_8)).contains("\"firstName\":\"애플\"");
    }

    @Test
    void 소셜로만_가입한_사용자는_ID_토큰으로_탈퇴한다() {
        String sub = newSub();
        String email = sub + "@gmail.test";
        String signupToken = ok(api.post(GOOGLE, idToken(idp.google(sub, email, "탈퇴")))).get("signupToken").asString();
        HttpResponse<String> signup = api.post(SIGNUP, signupBody(signupToken, "탈퇴"));
        String access = ApiClient.json(signup).get("accessToken").asString();
        long userId = ApiClient.json(signup).get("user").get("id").asLong();

        assertFieldError(api.send("DELETE", ME, "{}", access), "INVALID_INPUT", "idToken");
        assertFieldError(api.send("DELETE", ME, ApiClient.body(Map.of("password", "Passw0rd!")), access), "INVALID_INPUT", "idToken");
        // 다른 사람의 소셜 계정 토큰
        assertFieldError(api.send("DELETE", ME, idToken(idp.google(newSub(), "x" + email, "남")), access), "INVALID_INPUT", "idToken");
        assertFieldError(api.send("DELETE", ME, idToken("broken"), access), "INVALID_INPUT", "idToken");

        HttpResponse<String> ok = api.send("DELETE", ME, idToken(idp.google(sub, email, "탈퇴")), access);
        assertThat(ok.statusCode()).as(ok.body()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM social_accounts WHERE user_id = ?", Integer.class, userId)).isZero();
        // 탈퇴 뒤 같은 구글 계정은 다시 가입할 수 있다
        assertThat(ok(api.post(GOOGLE, idToken(idp.google(sub, email, "탈퇴")))).get("result").asString()).isEqualTo("SIGNUP_REQUIRED");
    }

    @Test
    void 아이디_계정은_소셜을_연결했어도_비밀번호로_탈퇴한다() {
        TestAccounts.Account account = TestAccounts.signUp(api);
        String sub = newSub();
        String access = ok(api.post(GOOGLE, idToken(idp.google(sub, account.email(), "홍길동"))))
                .get("tokens").get("accessToken").asString();

        assertFieldError(api.send("DELETE", ME, idToken(idp.google(sub, account.email(), "홍길동")), access), "INVALID_INPUT", "password");
        HttpResponse<String> ok = api.send("DELETE", ME, ApiClient.body(Map.of("password", TestAccounts.PASSWORD)), access);
        assertThat(ok.statusCode()).as(ok.body()).isEqualTo(204);
    }

    private void assertInvalid(String path, String token) {
        assertError(api.post(path, idToken(token)), 401, "SOCIAL_TOKEN_INVALID");
    }

    private static void assertFieldError409(HttpResponse<String> response) {
        assertError(response, 409, "EMAIL_DUPLICATE");
    }

    private static JsonNode ok(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }

    private static String idToken(String token) {
        return ApiClient.body(Map.of("idToken", token));
    }

    private static String signupBody(String signupToken, String name) {
        return ApiClient.body(Map.of("signupToken", signupToken, "name", name, "agreeTerms", true, "agreePrivacy", true));
    }

    private static String newSub() {
        return "sub" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}

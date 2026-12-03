package com.dayseye.server.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 구글·애플 흉내 (테스트 전용, JDK 내장 HTTP 서버). /google/keys, /apple/keys에 공개키 목록(JWKS)을 내고,
 * 그 키로 서명한 ID 토큰을 만들어 준다. 실제 구글·애플·네트워크 없이 소셜 로그인을 시험한다.
 */
public final class FakeIdentityProvider {

    public static final String GOOGLE_ISSUER = "https://accounts.google.com";
    public static final String APPLE_ISSUER = "https://appleid.apple.com";
    /** 테스트 설정의 허용 클라이언트 ID (TestcontainersConfiguration) */
    public static final String GOOGLE_WEB = "test-google-web.apps.googleusercontent.com";
    public static final String GOOGLE_IOS = "test-google-ios.apps.googleusercontent.com";
    public static final String APPLE_BUNDLE = "com.dayseye.test";
    public static final String APPLE_SERVICES = "com.dayseye.signin.test";
    public static final String ANDROID_PACKAGE = "com.dayseye.app";

    private static FakeIdentityProvider instance;

    private final HttpServer server;
    private final Map<String, Signer> signers = new ConcurrentHashMap<>();
    private final AtomicInteger keyRequests = new AtomicInteger();

    /** 서명 키 하나 (kid + RSA 키 쌍) */
    public record Signer(String kid, KeyPair keys) {
    }

    private FakeIdentityProvider() {
        signers.put("google", newSigner());
        signers.put("apple", newSigner());
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
    }

    public static synchronized FakeIdentityProvider instance() {
        if (instance == null) {
            instance = new FakeIdentityProvider();
        }
        return instance;
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    public static Signer newSigner() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return new Signer(UUID.randomUUID().toString(), generator.generateKeyPair());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 키 교체 흉내: 공개키 목록을 새 키로 바꾼다 */
    public Signer rotate(String provider) {
        Signer signer = newSigner();
        signers.put(provider, signer);
        return signer;
    }

    public Signer signer(String provider) {
        return signers.get(provider);
    }

    public int keyRequests() {
        return keyRequests.get();
    }

    /** 구글 ID 토큰 (웹 클라이언트 대상, 이메일 인증됨) */
    public String google(String subject, String email, String name) {
        return token(signer("google"), GOOGLE_ISSUER, GOOGLE_WEB, subject, Duration.ofMinutes(5),
                Map.of("email", email, "email_verified", true, "name", name));
    }

    /** 애플 ID 토큰 (iOS 번들 대상, email_verified는 애플처럼 문자열) */
    public String apple(String subject, String email) {
        return token(signer("apple"), APPLE_ISSUER, APPLE_BUNDLE, subject, Duration.ofMinutes(5),
                Map.of("email", email, "email_verified", "true"));
    }

    /** 원하는 값으로 직접 만든 토큰 (위조·만료·다른 대상 시험용) */
    public static String token(Signer signer, String issuer, String audience, String subject, Duration validFor,
                               Map<String, ?> claims) {
        Instant now = Instant.now();
        JwtBuilder builder = Jwts.builder()
                .header().keyId(signer.kid()).and()
                .issuer(issuer)
                .audience().add(audience).and()
                .subject(subject)
                .issuedAt(Date.from(now.minusSeconds(10)))
                .expiration(Date.from(now.plus(validFor)));
        claims.forEach(builder::claim);
        return builder.signWith(signer.keys().getPrivate(), Jwts.SIG.RS256).compact();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String provider = path.equals("/google/keys") ? "google" : path.equals("/apple/keys") ? "apple" : null;
        keyRequests.incrementAndGet();
        byte[] bytes = (provider == null ? "{}" : jwks(signers.get(provider))).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(provider == null ? 404 : 200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        } finally {
            exchange.close();
        }
    }

    private static String jwks(Signer signer) {
        RSAPublicKey key = (RSAPublicKey) signer.keys().getPublic();
        return """
                {"keys":[{"kty":"RSA","use":"sig","alg":"RS256","kid":"%s","n":"%s","e":"%s"}]}
                """.formatted(signer.kid(), base64Url(key.getModulus()), base64Url(key.getPublicExponent()));
    }

    private static String base64Url(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            bytes = Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

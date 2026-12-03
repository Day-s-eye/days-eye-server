package com.dayseye.server.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * 국립중앙도서관 Open API 흉내 (테스트 전용, JDK 내장 HTTP 서버). /seoji = ISBN 서지정보, /search = 자료검색.
 * 테스트가 응답(상태·본문·지연)을 정하고, 서버가 보낸 쿼리를 확인한다. 같은 스프링 컨텍스트를 쓰는 테스트끼리 함께 쓰므로
 * 각 테스트는 시작할 때 reset()을 부른다.
 */
public final class FakeNationalLibrary {

    private static FakeNationalLibrary instance;

    private final HttpServer server;
    private final Map<String, Reply> replies = new ConcurrentHashMap<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();

    /** 받은 요청 (경로, 쿼리) */
    public record Request(String path, Map<String, String> query) {
    }

    private record Reply(int status, String body, Duration delay) {
    }

    private FakeNationalLibrary() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor()); // 느린 응답이 다음 요청을 막지 않게
        server.start();
    }

    public static synchronized FakeNationalLibrary instance() {
        if (instance == null) {
            instance = new FakeNationalLibrary();
        }
        return instance;
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    public void reset() {
        replies.clear();
        requests.clear();
    }

    /** path(/seoji, /search)의 다음 응답들을 정한다 */
    public void reply(String path, int status, String body) {
        replies.put(path, new Reply(status, body, Duration.ZERO));
    }

    public void replySlowly(String path, Duration delay, String body) {
        replies.put(path, new Reply(200, body, delay));
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        requests.add(new Request(path, parse(exchange.getRequestURI().getRawQuery())));
        Reply reply = replies.getOrDefault(path, new Reply(500, "{}", Duration.ZERO));
        if (!reply.delay().isZero()) {
            try {
                Thread.sleep(reply.delay().toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
        try {
            exchange.sendResponseHeaders(reply.status(), bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        } catch (IOException ignored) {
            // 클라이언트가 시간 초과로 먼저 끊은 경우
        } finally {
            exchange.close();
        }
    }

    private static Map<String, String> parse(String rawQuery) {
        Map<String, String> query = new LinkedHashMap<>();
        if (rawQuery == null) {
            return query;
        }
        for (String pair : rawQuery.split("&")) {
            int i = pair.indexOf('=');
            String key = URLDecoder.decode(i < 0 ? pair : pair.substring(0, i), StandardCharsets.UTF_8);
            String value = i < 0 ? "" : URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8);
            query.put(key, value);
        }
        return query;
    }
}

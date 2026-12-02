package com.dayseye.server.page;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;

/** clientRef: 응답을 못 받고 같은 사진을 다시 보내도 한 번만 저장하고, 목록에서 찾을 수 있다 */
@IntegrationTest
class PageClientRefApiTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;

    ApiClient api;
    LoggedIn owner;
    long bookId;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        bookId = TestProjects.book(api, owner, "재전송");
    }

    @Test
    void 같은_clientRef로_다시_보내면_200과_저장된_페이지를_주고_새로_만들지_않는다() {
        String ref = UUID.randomUUID().toString();

        HttpResponse<String> first = upload(owner, bookId, 1, ref);
        HttpResponse<String> again = upload(owner, bookId, 1, ref);
        HttpResponse<String> otherSeq = upload(owner, bookId, 2, ref);

        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
        assertThat(otherSeq.statusCode()).isEqualTo(200);
        long pageId = ApiClient.json(first).get("id").asLong();
        assertThat(ApiClient.json(first).get("clientRef").asString()).isEqualTo(ref);
        assertThat(ApiClient.json(again).get("id").asLong()).isEqualTo(pageId);
        assertThat(ApiClient.json(otherSeq).get("seq").asInt()).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM pages WHERE book_id = ?", bookId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM page_images WHERE page_id = ?", pageId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM jobs WHERE page_id = ?", pageId)).isEqualTo(1);
    }

    @Test
    void 사진을_다시_보내지_않고_목록과_상세에서_clientRef로_찾을_수_있다() {
        String ref = UUID.randomUUID().toString();
        long pageId = ApiClient.json(upload(owner, bookId, 1, ref)).get("id").asLong();
        TestPages.uploadOk(api, owner, bookId, 2);

        JsonNode items = ApiClient.json(api.get(TestPages.pagesPath(bookId), owner.accessToken())).get("items");
        JsonNode detail = ApiClient.json(api.get(TestPages.pagePath(pageId), owner.accessToken()));

        assertThat(items.get(0).get("clientRef").asString()).isEqualTo(ref);
        assertThat(items.get(1).get("clientRef").isNull()).isTrue();
        assertThat(detail.get("image").get("clientRef").asString()).isEqualTo(ref);
    }

    @Test
    void 같은_순번의_다른_사진이면_409_SEQ_DUPLICATE에_저장된_clientRef가_온다() {
        String ref = UUID.randomUUID().toString();
        upload(owner, bookId, 3, ref);

        HttpResponse<String> response = upload(owner, bookId, 3, UUID.randomUUID().toString());

        ApiAssertions.assertError(response, 409, "SEQ_DUPLICATE");
        assertThat(ApiClient.json(response).get("latest").get("clientRef").asString()).isEqualTo(ref);
    }

    @Test
    void 촬영_단계가_끝난_뒤의_재전송도_처음_결과를_준다() {
        String ref = UUID.randomUUID().toString();
        upload(owner, bookId, 1, ref);
        TestProjects.setStatus(jdbc, bookId, "METADATA_RUNNING");

        assertThat(upload(owner, bookId, 1, ref).statusCode()).isEqualTo(200);
        ApiAssertions.assertError(upload(owner, bookId, 2, UUID.randomUUID().toString()), 409, "INVALID_STATE");
    }

    @Test
    void 다른_책에_쓴_값이면_409이고_다른_사람의_값과는_겹쳐도_된다() {
        String ref = UUID.randomUUID().toString();
        upload(owner, bookId, 1, ref);
        long otherBook = TestProjects.book(api, owner, "다른 책");
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        long othersBook = TestProjects.book(api, other, "남의 책");

        HttpResponse<String> conflict = upload(owner, otherBook, 1, ref);
        HttpResponse<String> othersUpload = upload(other, othersBook, 1, ref);

        ApiAssertions.assertError(conflict, 409, "INVALID_STATE");
        assertThat(ApiClient.json(conflict).get("fields").get(0).get("field").asString()).isEqualTo("clientRef");
        assertThat(othersUpload.statusCode()).isEqualTo(201);
    }

    @Test
    void 재촬영도_같은_clientRef면_새_버전을_만들지_않는다() {
        long pageId = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        long otherPage = TestPages.uploadOk(api, owner, bookId, 2).get("id").asLong();
        String ref = UUID.randomUUID().toString();

        HttpResponse<String> first = replace(pageId, ref);
        HttpResponse<String> again = replace(pageId, ref);

        assertThat(first.statusCode()).as(first.body()).isEqualTo(200);
        assertThat(ApiClient.json(first).get("imageVersion").asInt()).isEqualTo(2);
        assertThat(ApiClient.json(again).get("imageVersion").asInt()).isEqualTo(2);
        assertThat(ApiClient.json(again).get("clientRef").asString()).isEqualTo(ref);
        assertThat(count("SELECT COUNT(*) FROM page_images WHERE page_id = ?", pageId)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM jobs WHERE page_id = ? AND status = 'PENDING'", pageId)).isEqualTo(1);
        ApiAssertions.assertError(replace(otherPage, ref), 409, "INVALID_STATE");
    }

    @Test
    void 형식이_틀리면_400() {
        ApiAssertions.assertError(upload(owner, bookId, 1, "short"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(upload(owner, bookId, 1, "공백 있는 값 1234"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(upload(owner, bookId, 1, "a".repeat(65)), 400, "INVALID_INPUT");
        assertThat(count("SELECT COUNT(*) FROM pages WHERE book_id = ?", bookId)).isZero();
    }

    private HttpResponse<String> upload(LoggedIn user, long book, int seq, String ref) {
        return api.multipart("POST", TestPages.pagesPath(book), user.accessToken(),
                Map.of("seq", String.valueOf(seq), "captureMode", "SINGLE", "clientRef", ref),
                "image", "page.jpg", "image/jpeg", TestPages.jpeg(120, 160));
    }

    private HttpResponse<String> replace(long pageId, String ref) {
        return api.multipart("PUT", TestPages.pagePath(pageId) + "/image", owner.accessToken(),
                Map.of("captureMode", "SINGLE", "clientRef", ref), "image", "page.jpg", "image/jpeg", TestPages.jpeg(130, 170));
    }

    private int count(String sql, long id) {
        return jdbc.queryForObject(sql, Integer.class, id);
    }
}

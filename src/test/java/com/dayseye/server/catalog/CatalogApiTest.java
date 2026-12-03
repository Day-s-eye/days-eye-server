package com.dayseye.server.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeNationalLibrary;
import com.dayseye.server.support.FakeNationalLibrary.Request;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** 도서 검색 API: 국립중앙도서관 응답(가짜 서버)을 명세 모양으로 바꾸는지, 입력 검사, 외부 오류 처리 */
@IntegrationTest
class CatalogApiTest {

    /** 실제 ISBN 서지정보 응답에서 줄인 것 (2026-12-02 호출 결과) */
    static final String SEOJI_ONE = """
            {"TOTAL_COUNT":"1","PAGE_NO":"1","docs":[{"PUBLISHER":"열린책들","EA_ISBN":"9788932917245","TITLE":"어린 왕자",
             "AUTHOR":"앙투안 드 생텍쥐페리","PUBLISH_PREDATE":"20151020","PAGE":"136 p.","EDITION_STMT":"","VOL":"",
             "SERIES_TITLE":"","SERIES_NO":"","SET_ISBN":"","SET_EXPRESSION":"","KDC":"863","SUBJECT":"8",
             "TITLE_URL":"http://www.nl.go.kr/seoji/fu/ecip/dbfiles/CIP_FILES_TBL/4919691_3.jpg",
             "BOOK_TB_CNT":"","BOOK_TB_CNT_URL":""}]}
            """;
    static final String SEOJI_PREFIX = """
            {"TOTAL_COUNT":"2","PAGE_NO":"1","docs":[
             {"EA_ISBN":"97889329172450","TITLE":"다른 책","AUTHOR":"","PUBLISHER":"","PUBLISH_PREDATE":"","PAGE":""},
             {"EA_ISBN":"8915016416","TITLE":"어린왕자","AUTHOR":"저자 : 앙리 생텍쥐베리 저;저자 : 그린이;","PUBLISHER":"(주)삼성출판사",
              "PUBLISH_PREDATE":"","PAGE":"","TITLE_URL":"","BOOK_TB_CNT":"1. 어린 왕자\\n2. 여우","KDC":"","SUBJECT":"8"}]}
            """;
    static final String SEARCH_BRAILLE = """
            {"total":1,"kwd":"","pageNum":1,"pageSize":20,"category":"장애인자료","result":[
             {"titleInfo":"<span class=\\"searching_txt\\">어린이</span>의 다섯 가지 질문 &amp; 대화","typeName":"점자자료",
              "authorInfo":"프리드리히 슈바이처 지음","pubInfo":"샨티","pubYearInfo":"2008","mediaName":"점자자료",
              "detailLink":"/NL/contents/search.do#viewKey=108387786&viewType=AH1","controlNo":"KMO201012569",
              "isbn":"9788991075498"}]}
            """;

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn producer;
    FakeNationalLibrary library = FakeNationalLibrary.instance();

    @BeforeEach
    void setUp() {
        library.reset();
        api = new ApiClient(environment);
        producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
    }

    @Test
    void 제목으로_찾으면_책_추가에_넣을_수_있는_모양으로_준다() {
        library.reply("/seoji", 200, SEOJI_ONE);

        HttpResponse<String> response = get("/books?title=" + enc("어린 왕자") + "&publisher=" + enc("열린책들") + "&page=1&size=5");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode body = ApiClient.json(response);
        assertThat(body.get("page").asInt()).isEqualTo(1);
        assertThat(body.get("size").asInt()).isEqualTo(5);
        assertThat(body.get("totalCount").asLong()).isEqualTo(1);
        JsonNode book = body.get("items").get(0);
        assertThat(book.get("isbn").asString()).isEqualTo("9788932917245");
        assertThat(book.get("title").asString()).isEqualTo("어린 왕자");
        assertThat(book.get("author").asString()).isEqualTo("앙투안 드 생텍쥐페리");
        assertThat(book.get("publishYear").asInt()).isEqualTo(2015);
        assertThat(book.get("publishDate").asString()).isEqualTo("2015-10-20");
        assertThat(book.get("totalPages").asInt()).isEqualTo(136);
        assertThat(book.get("coverUrl").asString()).startsWith("https://www.nl.go.kr/");
        assertThat(book.get("edition").isNull()).isTrue();
        assertThat(book.has("setExpression")).isTrue();

        Map<String, String> sent = library.requests().getFirst().query();
        assertThat(sent).containsEntry("cert_key", "test-key").containsEntry("result_style", "json")
                .containsEntry("title", "어린 왕자").containsEntry("publisher", "열린책들")
                .containsEntry("ebook_yn", "N").containsEntry("page_no", "2").containsEntry("page_size", "5");
    }

    @Test
    void 결과가_없으면_빈_목록() {
        library.reply("/seoji", 200, "{\"TOTAL_COUNT\":\"0\",\"PAGE_NO\":\"1\",\"docs\":[]}");

        JsonNode body = ApiClient.json(get("/books?isbn=9790000000001"));

        assertThat(body.get("items").size()).isZero();
        assertThat(body.get("totalCount").asLong()).isZero();
    }

    @Test
    void 제목과_ISBN이_둘_다_없거나_형식이_틀리면_400() {
        ApiAssertions.assertError(get("/books"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(get("/books?title=%20%20"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(get("/books?isbn=12-34"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(get("/books?title=a&size=51"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(get("/books/abc"), 400, "INVALID_INPUT");
        ApiAssertions.assertError(get("/alternatives"), 400, "INVALID_INPUT");
        assertThat(library.requests()).isEmpty();
    }

    @Test
    void 상세는_ISBN이_정확히_같은_한_권만_주고_24시간_기억한다() {
        library.reply("/seoji", 200, SEOJI_PREFIX);

        JsonNode book = ApiClient.json(get("/books/8915016416"));
        HttpResponse<String> again = get("/books/8915016416");

        assertThat(book.get("title").asString()).isEqualTo("어린왕자");
        assertThat(book.get("author").asString()).isEqualTo("앙리 생텍쥐베리 저;그린이");
        assertThat(book.get("tocText").asString()).contains("여우");
        assertThat(book.get("kdc").isNull()).isTrue();
        assertThat(book.get("coverUrl").isNull()).isTrue();
        assertThat(again.statusCode()).isEqualTo(200);
        assertThat(library.requests()).hasSize(1);
    }

    @Test
    void 상세에_같은_ISBN이_없으면_404() {
        library.reply("/seoji", 200, SEOJI_PREFIX);

        ApiAssertions.assertError(get("/books/9788932917240"), 404, "CATALOG_BOOK_NOT_FOUND");
    }

    @Test
    void 대체자료는_장애인자료에서_찾고_강조_태그를_지운다() {
        library.reply("/search", 200, SEARCH_BRAILLE);

        HttpResponse<String> byIsbn = get("/alternatives?isbn=9788991075498");
        JsonNode body = ApiClient.json(byIsbn);

        assertThat(byIsbn.statusCode()).as(byIsbn.body()).isEqualTo(200);
        assertThat(body.get("totalCount").asLong()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("title").asString()).isEqualTo("어린이의 다섯 가지 질문 & 대화");
        assertThat(item.get("typeName").asString()).isEqualTo("점자자료");
        assertThat(item.get("publishYear").asInt()).isEqualTo(2008);
        assertThat(item.get("detailUrl").asString())
                .isEqualTo("https://www.nl.go.kr/NL/contents/search.do#viewKey=108387786&viewType=AH1");
        assertThat(library.requests().getFirst().query()).containsEntry("key", "test-key")
                .containsEntry("category", "장애인자료").containsEntry("isbnOp", "isbn").containsEntry("isbnCode", "9788991075498");

        get("/alternatives?title=" + enc("어린이의") + "&author=" + enc("슈바이처"));
        Request byTitle = library.requests().get(1);
        assertThat(byTitle.query()).containsEntry("f1", "title").containsEntry("v1", "어린이의")
                .containsEntry("and1", "AND").containsEntry("f2", "author").containsEntry("v2", "슈바이처")
                .doesNotContainKey("isbnCode");
    }

    @Test
    void 외부_오류는_502_시간_초과는_504() {
        library.reply("/seoji", 200, "{\"RESULT\":\"ERROR\",\"ERR_CODE\":\"011\",\"ERR_MESSAGE\":\"유효하지 않은 인증키 값입니다.\"}");
        ApiAssertions.assertError(get("/books?title=a"), 502, "CATALOG_API_ERROR");

        library.reply("/search", 200, "{\"errorCode\":\"012\",\"errorMsg\":\"DATA LIMIT 500\"}");
        ApiAssertions.assertError(get("/alternatives?title=a"), 502, "CATALOG_API_ERROR");

        library.reply("/seoji", 500, "<html>error</html>");
        ApiAssertions.assertError(get("/books?title=a"), 502, "CATALOG_API_ERROR");

        library.reply("/seoji", 200, "not json");
        ApiAssertions.assertError(get("/books?title=a"), 502, "CATALOG_API_ERROR");

        library.replySlowly("/seoji", Duration.ofSeconds(3), SEOJI_ONE);
        ApiAssertions.assertError(get("/books?title=a"), 504, "CATALOG_API_TIMEOUT");
    }

    @Test
    void 승인된_사용자만_쓸_수_있다() {
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        library.reply("/seoji", 200, SEOJI_ONE);

        assertThat(api.get("/api/v1/catalog/books?title=a", admin.accessToken()).statusCode()).isEqualTo(200);
        ApiAssertions.assertError(api.get("/api/v1/catalog/books?title=a"), 401, "UNAUTHORIZED");
    }

    private HttpResponse<String> get(String path) {
        return api.get("/api/v1/catalog" + path, producer.accessToken());
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

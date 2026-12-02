package com.dayseye.server.catalog.service;

import com.dayseye.server.catalog.dto.CatalogAlternative;
import com.dayseye.server.catalog.dto.CatalogAlternativeList;
import com.dayseye.server.catalog.dto.CatalogBook;
import com.dayseye.server.catalog.dto.CatalogBookDetail;
import com.dayseye.server.catalog.dto.CatalogBookPage;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 도서 검색 (국립중앙도서관 Open API). 책 추가 화면에서 도서 정보를 채우는 데만 쓰고 DB에 저장하지 않는다.
 * - 외부 값은 전부 문자열이라 여기서 정리한다: 빈 문자열은 null, 숫자 변환 실패도 null, HTML 강조 태그는 지움,
 *   표지·상세 주소는 https로 (http로 오지만 https로도 열림, 앱·웹이 https 페이지에서 쓰게)
 * - 설계: docs/api/도서_검색_설계.md
 */
@Service
@RequiredArgsConstructor
public class CatalogService {

    /** 자료검색은 결과 500건 이후 조회가 안 되므로 1쪽만 본다 */
    static final int ALTERNATIVES_LIMIT = 20;
    private static final int CACHE_MAX = 1000;
    private static final String NL_ORIGIN = "https://www.nl.go.kr";
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final Pattern YEAR = Pattern.compile("^(\\d{4})");
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern AUTHOR_LABEL = Pattern.compile("(^|;)\\s*저자\\s*:\\s*");
    private static final DateTimeFormatter YYYYMMDD = DateTimeFormatter.BASIC_ISO_DATE;

    private final NationalLibraryClient client;
    private final CatalogProperties properties;
    private final Clock clock;
    private final Map<String, Cached> detailCache = new ConcurrentHashMap<>();

    /** 서지 검색: title 또는 isbn 필수, 종이책만. page는 0부터 (외부는 1부터) */
    public CatalogBookPage search(String title, String isbn, String author, String publisher, int page, int size) {
        String t = blankToNull(title);
        if (t == null && isbn == null) {
            throw BusinessException.withField(ErrorCode.INVALID_INPUT, "title", "title 또는 isbn 중 하나는 필수입니다");
        }
        Map<String, String> query = new LinkedHashMap<>();
        query.put("page_no", String.valueOf(page + 1));
        query.put("page_size", String.valueOf(size));
        query.put("ebook_yn", "N");
        putIfPresent(query, "title", t);
        putIfPresent(query, "isbn", isbn);
        putIfPresent(query, "author", blankToNull(author));
        putIfPresent(query, "publisher", blankToNull(publisher));

        JsonNode body = client.seoji(query);
        List<CatalogBook> items = new ArrayList<>();
        for (JsonNode doc : body.path("docs")) {
            CatalogBook book = book(doc);
            if (book != null) {
                items.add(book);
            }
        }
        return new CatalogBookPage(items, page, size, toLong(text(body, "TOTAL_COUNT")));
    }

    /** 서지 상세: ISBN이 정확히 같은 한 권 (외부 검색은 앞부분 일치). 24시간 서버 메모리에 기억 */
    public CatalogBookDetail detail(String isbn) {
        Instant now = clock.instant();
        Cached cached = detailCache.get(isbn);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.detail();
        }
        JsonNode body = client.seoji(Map.of("page_no", "1", "page_size", "10", "isbn", isbn));
        for (JsonNode doc : body.path("docs")) {
            CatalogBook book = book(doc);
            if (book != null && isbn.equals(book.isbn())) {
                CatalogBookDetail detail = CatalogBookDetail.of(book, text(doc, "BOOK_TB_CNT"),
                        nlUrl(text(doc, "BOOK_TB_CNT_URL")), text(doc, "KDC"), text(doc, "SUBJECT"));
                remember(isbn, detail, now);
                return detail;
            }
        }
        throw new BusinessException(ErrorCode.CATALOG_BOOK_NOT_FOUND);
    }

    /** 이미 있는 점자·대체자료: isbn이 있으면 ISBN으로, 없으면 제목(+저자)으로 장애인자료에서 찾는다 */
    public CatalogAlternativeList alternatives(String isbn, String title, String author) {
        String t = blankToNull(title);
        if (isbn == null && t == null) {
            throw BusinessException.withField(ErrorCode.INVALID_INPUT, "isbn", "isbn 또는 title 중 하나는 필수입니다");
        }
        Map<String, String> query = new LinkedHashMap<>();
        query.put("category", "장애인자료");
        query.put("detailSearch", "true");
        query.put("pageNum", "1");
        query.put("pageSize", String.valueOf(ALTERNATIVES_LIMIT));
        if (isbn != null) {
            query.put("isbnOp", "isbn");
            query.put("isbnCode", isbn);
        } else {
            query.put("f1", "title");
            query.put("v1", t);
            String a = blankToNull(author);
            if (a != null) {
                query.put("and1", "AND");
                query.put("f2", "author");
                query.put("v2", a);
            }
        }
        JsonNode body = client.search(query);
        List<CatalogAlternative> items = new ArrayList<>();
        for (JsonNode r : body.path("result")) {
            String itemTitle = plain(text(r, "titleInfo"));
            if (itemTitle == null) {
                continue;
            }
            items.add(new CatalogAlternative(itemTitle, plain(text(r, "authorInfo")), plain(text(r, "pubInfo")),
                    year(text(r, "pubYearInfo")), text(r, "typeName"), text(r, "mediaName"), text(r, "isbn"),
                    text(r, "controlNo"), nlUrl(text(r, "detailLink"))));
        }
        return new CatalogAlternativeList(items, Math.max(toLong(text(body, "total")), items.size()));
    }

    /** 서지정보 한 건. 제목이 없으면 버린다 */
    private static CatalogBook book(JsonNode doc) {
        String title = text(doc, "TITLE");
        if (title == null) {
            return null;
        }
        String predate = text(doc, "PUBLISH_PREDATE");
        return new CatalogBook(text(doc, "EA_ISBN"), title, cleanAuthor(text(doc, "AUTHOR")), text(doc, "PUBLISHER"),
                year(predate), date(predate), nlUrl(text(doc, "TITLE_URL")), firstNumber(text(doc, "PAGE")),
                text(doc, "EDITION_STMT"), text(doc, "VOL"), text(doc, "SERIES_TITLE"), text(doc, "SERIES_NO"),
                text(doc, "SET_ISBN"), text(doc, "SET_EXPRESSION"));
    }

    private void remember(String isbn, CatalogBookDetail detail, Instant now) {
        if (detailCache.size() >= CACHE_MAX) {
            detailCache.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
            if (detailCache.size() >= CACHE_MAX) {
                detailCache.clear();
            }
        }
        detailCache.put(isbn, new Cached(detail, now.plus(properties.cacheTtl())));
    }

    // ───────── 외부 값 정리 ─────────

    /** 문자열 값. 없거나 공백뿐이면 null */
    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return blankToNull(value.asString());
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static void putIfPresent(Map<String, String> query, String key, String value) {
        if (value != null) {
            query.put(key, value);
        }
    }

    /** 검색어 강조 태그(<span class="searching_txt">)와 HTML 문자 참조를 지운다 */
    static String plain(String value) {
        if (value == null) {
            return null;
        }
        String text = TAG.matcher(value).replaceAll("")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&amp;", "&");
        return blankToNull(text);
    }

    /** 저자 정리: 앞에 붙는 "저자 :"와 끝의 구분자(;)를 지운다 ("저자 : 가;저자 : 나;" → "가;나") */
    static String cleanAuthor(String value) {
        if (value == null) {
            return null;
        }
        return blankToNull(AUTHOR_LABEL.matcher(value).replaceAll("$1").replaceAll("[;\\s]+$", ""));
    }

    /** "320 p." → 320. 숫자가 없으면 null */
    static Integer firstNumber(String value) {
        if (value == null) {
            return null;
        }
        Matcher m = DIGITS.matcher(value);
        if (!m.find()) {
            return null;
        }
        try {
            return Integer.valueOf(m.group());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 앞 4자리가 연도면 그 값 ("20151020" → 2015, "2008" → 2008) */
    static Integer year(String value) {
        if (value == null) {
            return null;
        }
        Matcher m = YEAR.matcher(value);
        if (!m.find()) {
            return null;
        }
        int year = Integer.parseInt(m.group(1));
        return year >= 1000 ? year : null;
    }

    /** yyyymmdd → 날짜. 형식이 다르면 null */
    static LocalDate date(String value) {
        if (value == null || value.length() != 8) {
            return null;
        }
        try {
            return LocalDate.parse(value, YYYYMMDD);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** 건수. 없거나 숫자가 아니면 0 */
    private static long toLong(String value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** 국립중앙도서관 주소: http는 https로, /로 시작하면 도메인을 붙인다. 주소가 아니면 null */
    static String nlUrl(String value) {
        if (value == null) {
            return null;
        }
        String url = value;
        if (url.startsWith("/")) {
            url = NL_ORIGIN + url;
        } else if (url.startsWith("http://")) {
            url = "https://" + url.substring("http://".length());
        }
        if (!url.startsWith("https://")) {
            return null;
        }
        try {
            URI.create(url);
            return url;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private record Cached(CatalogBookDetail detail, Instant expiresAt) {
    }
}

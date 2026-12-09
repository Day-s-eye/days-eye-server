package com.dayseye.server.page.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.page.dto.TextMark;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 교열 워커의 marks(코드포인트) → content 안의 UTF-16 위치 */
class PageViewsMarksTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void 코드포인트를_UTF16_위치로_바꾼다() {
        String content = "𝄞가 ‘나";   // 𝄞는 UTF-16 두 칸
        List<TextMark> marks = PageViews.proofMarks(json.readTree("""
                {"marks": [{"pos": 3, "len": 1, "kind": "따옴표 짝이 안 맞음", "suggestion": "", "char": "‘"},
                           {"pos": 0, "len": 2, "kind": "넓은 표시", "suggestion": "가", "char": "𝄞가"}]}
                """), content);

        assertThat(marks).containsExactly(
                new TextMark(4, 1, "따옴표 짝이 안 맞음", null, "‘"),
                new TextMark(0, 3, "넓은 표시", "가", "𝄞가"));
    }

    @Test
    void 범위를_벗어나거나_모양이_틀린_것은_뺀다() {
        String content = "가나";
        List<TextMark> marks = PageViews.proofMarks(json.readTree("""
                {"marks": [{"pos": 2, "len": 1}, {"pos": -1, "len": 1}, {"pos": 0, "len": 0}, {"pos": "0", "len": 1},
                           {"pos": 1, "len": 1, "kind": 3}]}
                """), content);

        assertThat(marks).containsExactly(new TextMark(1, 1, null, null, "나"));
        assertThat(PageViews.proofMarks(json.readTree("{}"), content)).isEmpty();
        assertThat(PageViews.proofMarks(null, content)).isEmpty();
    }
}

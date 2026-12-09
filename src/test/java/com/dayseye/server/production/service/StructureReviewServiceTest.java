package com.dayseye.server.production.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.production.dto.BlockType;
import com.dayseye.server.production.dto.MetadataBlock;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 구조 데이터를 쪽으로 나누고, 블록이 실제로 바뀐 쪽만 고르는 규칙 */
class StructureReviewServiceTest {

    @Test
    void 첫_page_mark_앞은_첫_쪽_남는_page_mark_뒤는_마지막_쪽() {
        List<MetadataBlock> blocks = List.of(text("a"), mark("m1"), text("b"), mark("m2"), text("c"), mark("m3"), text("d"));

        List<List<MetadataBlock>> pages = StructureReviewService.byPage(blocks, 2);

        assertThat(pages.get(0)).extracting(MetadataBlock::id).containsExactly("a", "m1", "b");
        assertThat(pages.get(1)).extracting(MetadataBlock::id).containsExactly("m2", "c", "m3", "d");
    }

    @Test
    void 글이나_순서가_바뀐_쪽만_고른다() {
        List<MetadataBlock> before = List.of(mark("m1"), text("a"), mark("m2"), text("b"), text("c"), mark("m3"), text("d"));
        List<MetadataBlock> after = List.of(mark("m1"), text("a").withEdited(true), mark("m2"), text("c"), text("b"),
                mark("m3"), new MetadataBlock("d", BlockType.HEADING, 2, "d 글", null, false, null, null, null, false, true));

        assertThat(StructureReviewService.changedPages(before, after, 3)).containsExactly(1, 2);
    }

    @Test
    void 확인_필요_표시만_바뀐_것은_바뀐_것이_아니다() {
        List<MetadataBlock> before = List.of(mark("m1"), text("a"));
        List<MetadataBlock> after = List.of(mark("m1"),
                new MetadataBlock("a", BlockType.PARAGRAPH, null, "a 글", null, false, null, null, null, true, false));

        assertThat(StructureReviewService.changedPages(before, after, 1)).isEmpty();
        assertThat(StructureReviewService.changedPages(before, after, 0)).isEmpty();
    }

    @Test
    void 블록을_더하거나_지운_쪽은_바뀐_것() {
        List<MetadataBlock> before = List.of(mark("m1"), text("a"), mark("m2"), text("b"));
        List<MetadataBlock> after = List.of(mark("m1"), text("a"), text("new"), mark("m2"));

        assertThat(StructureReviewService.changedPages(before, after, 2)).containsExactly(0, 1);
    }

    private static MetadataBlock mark(String id) {
        return new MetadataBlock(id, BlockType.PAGE_MARK, null, null, null, false, null, null, null, false, false);
    }

    private static MetadataBlock text(String id) {
        return new MetadataBlock(id, BlockType.PARAGRAPH, null, id + " 글", null, false, null, null, null, false, false);
    }
}

package com.dayseye.server.production.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DAISY 구조의 한 블록. 종류에 해당하지 않는 필드는 null.
 *
 * @param id            블록 고유 id (버전이 바뀌어도 유지). 수정할 때 기준 버전과 같은 id끼리 비교한다
 * @param level         heading일 때 목차 단계 (1~6)
 * @param listType      list_item일 때만 (bullet·number)
 * @param table         table일 때만 (머리글 여부와 칸의 글)
 * @param editedByHuman 검수자가 고친 블록. 서버가 기록하며 요청에 보낸 값은 무시한다
 */
public record MetadataBlock(
        @NotBlank(message = "필수 입력입니다") @Size(max = 40, message = "40자 이하") String id,
        @NotNull(message = "필수 입력입니다") BlockType type,
        @Min(value = 1, message = "1~6") @Max(value = 6, message = "1~6") Integer level,
        String text,
        @Size(max = 20, message = "20자 이하") String pageNo,
        boolean blank,
        String value,
        ListType listType,
        @Valid MetadataTable table,
        boolean needsCheck,
        boolean editedByHuman) {

    /** editedByHuman을 뺀 내용이 같은지 (검수자가 고쳤는지 판단) */
    public boolean sameContent(MetadataBlock other) {
        return withEdited(false).equals(other.withEdited(false));
    }

    /** 확인 필요 표시(needsCheck)와 editedByHuman을 뺀 내용이 같은지 (쪽의 구조가 실제로 바뀌었는지 판단) */
    public boolean sameStructure(MetadataBlock other) {
        return withEdited(false).withNeedsCheck(false).equals(other.withEdited(false).withNeedsCheck(false));
    }

    public MetadataBlock withEdited(boolean edited) {
        return new MetadataBlock(id, type, level, text, pageNo, blank, value, listType, table, needsCheck, edited);
    }

    private MetadataBlock withNeedsCheck(boolean check) {
        return new MetadataBlock(id, type, level, text, pageNo, blank, value, listType, table, check, editedByHuman);
    }

    /** 종류와 맞지 않는 필드: listType은 list_item만, table은 table만 (table 블록은 필수). 맞으면 null */
    public String fieldProblem() {
        if (listType != null && type != BlockType.LIST_ITEM) {
            return "listType은 list_item 블록에만 씁니다";
        }
        if (table != null && type != BlockType.TABLE) {
            return "table은 table 블록에만 씁니다";
        }
        if (table == null && type == BlockType.TABLE) {
            return "table 블록에는 table이 필요합니다";
        }
        return null;
    }
}

package com.dayseye.server.production.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DAISY 구조의 한 블록. 종류에 해당하지 않는 필드는 null.
 *
 * @param id            블록 고유 id (버전이 바뀌어도 유지). 수정할 때 기준 버전과 같은 id끼리 비교한다
 * @param editedByHuman 검수자가 고친 블록. 서버가 기록하며 요청에 보낸 값은 무시한다
 */
public record MetadataBlock(
        @NotBlank(message = "필수 입력입니다") @Size(max = 40, message = "40자 이하") String id,
        @NotNull(message = "필수 입력입니다") BlockType type,
        @Min(value = 1, message = "1~3") @Max(value = 3, message = "1~3") Integer level,
        String text,
        @Size(max = 20, message = "20자 이하") String pageNo,
        boolean blank,
        String value,
        boolean needsCheck,
        boolean editedByHuman) {

    /** editedByHuman을 뺀 내용이 같은지 (검수자가 고쳤는지 판단) */
    public boolean sameContent(MetadataBlock other) {
        return withEdited(false).equals(other.withEdited(false));
    }

    public MetadataBlock withEdited(boolean edited) {
        return new MetadataBlock(id, type, level, text, pageNo, blank, value, needsCheck, edited);
    }
}

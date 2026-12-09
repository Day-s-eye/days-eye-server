package com.dayseye.server.production.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * table 블록의 표 내용.
 *
 * @param headerRow 첫 줄이 머리글인지
 * @param headerCol 첫 칸이 머리글인지
 * @param rows      줄마다 칸의 글 (빈 칸은 빈 문자열)
 */
public record MetadataTable(
        boolean headerRow,
        boolean headerCol,
        @NotNull(message = "필수 입력입니다") @Size(min = 1, max = 200, message = "1~200줄")
        List<@NotNull(message = "필수 입력입니다") @Size(min = 1, max = 30, message = "1~30칸")
                List<@NotNull(message = "필수 입력입니다") String>> rows) {
}

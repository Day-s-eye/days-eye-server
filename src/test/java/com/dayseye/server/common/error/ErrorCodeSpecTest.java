package com.dayseye.server.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** ErrorCode가 명세(docs/api/openapi.yaml의 x-error-codes)와 이름·상태 코드·메시지까지 같은지 */
class ErrorCodeSpecTest {

    @Test
    @SuppressWarnings("unchecked")
    void 오류_코드는_명세의_x_error_codes와_같다() throws Exception {
        Map<String, Map<String, Object>> spec;
        try (Reader reader = Files.newBufferedReader(Path.of("docs/api/openapi.yaml"))) {
            Map<String, Object> openapi = new Yaml().load(reader);
            spec = (Map<String, Map<String, Object>>) openapi.get("x-error-codes");
        }
        Map<String, String> fromSpec = spec.entrySet().stream().collect(Collectors.toMap(
                Map.Entry::getKey, e -> e.getValue().get("status") + " " + e.getValue().get("message")));
        Map<String, String> fromCode = Arrays.stream(ErrorCode.values()).collect(Collectors.toMap(
                Enum::name, c -> c.status().value() + " " + c.message()));

        assertThat(fromCode).hasSize(42).isEqualTo(fromSpec);
    }
}

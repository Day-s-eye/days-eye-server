package com.dayseye.server.catalog;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.catalog.service.CatalogProperties;
import com.dayseye.server.catalog.service.NationalLibraryClient;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 키가 설정되지 않으면 외부를 부르지 않고 503 CATALOG_NOT_CONFIGURED */
class NationalLibraryClientTest {

    @Test
    void 키가_비어_있으면_CATALOG_NOT_CONFIGURED() {
        for (String key : new String[] {null, "", "  "}) {
            NationalLibraryClient client = new NationalLibraryClient(new CatalogProperties(key,
                    URI.create("http://127.0.0.1:9/seoji"), URI.create("http://127.0.0.1:9/search"),
                    Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofHours(24)), JsonMapper.builder().build());

            assertThatThrownBy(() -> client.seoji(Map.of("isbn", "9788932917245")))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> org.assertj.core.api.Assertions.assertThat(e.errorCode()).isEqualTo(ErrorCode.CATALOG_NOT_CONFIGURED));
            assertThatThrownBy(() -> client.search(Map.of("kwd", "a"))).isInstanceOf(BusinessException.class);
        }
    }
}

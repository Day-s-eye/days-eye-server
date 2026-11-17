package com.dayseye.server.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.common.error.ErrorResponseWriter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/** 운영 전용 CloudFront 헤더 검증 필터 */
class CloudFrontOriginFilterTest {

    private static final String HEADER = "X-Origin-Verify";
    private static final String SECRET = "cloudfront-origin-secret-for-test";

    private final CloudFrontOriginFilter filter =
            new CloudFrontOriginFilter(HEADER, SECRET, new ErrorResponseWriter(JsonMapper.builder().build()));

    @Test
    void 헤더가_없거나_값이_다르면_403_FORBIDDEN() throws Exception {
        assertBlocked(request("/api/v1/projects", null));
        assertBlocked(request("/api/v1/projects", "wrong-value"));
    }

    @Test
    void 값이_맞으면_통과한다() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request("/api/v1/projects", SECRET), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void health는_서버_안_cron이_부르므로_검사하지_않는다() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request("/api/v1/health", null), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void 비밀값이_짧으면_시작하지_않는다() {
        assertThatThrownBy(() -> new CloudFrontOriginFilter(HEADER, "short", null))
                .isInstanceOf(IllegalStateException.class);
    }

    private void assertBlocked(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"code\":\"FORBIDDEN\"");
    }

    private static MockHttpServletRequest request(String path, String headerValue) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (headerValue != null) {
            request.addHeader(HEADER, headerValue);
        }
        return request;
    }
}

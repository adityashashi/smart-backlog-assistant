package com.smartbacklog.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {

    static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    static final String SIXTY_FOUR = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    final RequestIdFilter filter = new RequestIdFilter();

    @ParameterizedTest
    @ValueSource(strings = {"abc", "client-req.42", "A_b-C.d", SIXTY_FOUR})
    void validIdIsEchoedAndSetInMdcDuringTheRequest(String id) throws Exception {
        var seen = new AtomicReference<String>();
        var response = run(id, seen);

        assertThat(response.getHeader("X-Request-Id")).isEqualTo(id);
        assertThat(seen.get()).isEqualTo(id);
        assertThat(MDC.get("requestId")).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "../etc", "a b", "id\nInjected: x", SIXTY_FOUR + "a"})
    void missingOrInvalidIdIsReplacedByAUuid(String id) throws Exception {
        var seen = new AtomicReference<String>();
        var response = run(id, seen);

        var replaced = response.getHeader("X-Request-Id");
        assertThat(replaced).matches(UUID);
        assertThat(seen.get()).isEqualTo(replaced);
        assertThat(MDC.get("requestId")).isNull();
    }

    private MockHttpServletResponse run(String id, AtomicReference<String> seen) throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/health");
        if (id != null) request.addHeader("X-Request-Id", id);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                seen.set(MDC.get("requestId"));
            }
        });
        return response;
    }
}

package com.smartbacklog.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * MockMvc never enforces multipart limits, so this runs against the real embedded Tomcat. The document limit is
 * raised from the 5 MB default to prove the multipart limits follow {@code app.limits}.
 */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {"app.ai.mode=mock", "app.limits.max-file-bytes=6MB"})
class UploadLimitsConfigTest {

    private static final int MB = 1024 * 1024;

    @Value("${local.server.port}")
    int port;

    @Test
    void uploadOverTheDocumentLimitIsInputTooLarge() {
        var body = upload(6 * MB + 1);

        assertThat(body.get("type").asString()).isEqualTo("urn:smart-backlog:problem:input-too-large");
        assertThat(body.get("title").asString()).isEqualTo("Input too large");
        assertThat(body.get("status").asInt()).isEqualTo(413);
        assertThat(body.get("detail").asString()).contains("6 MB per document", "1 MB per backlog");
        assertThat(body.get("instance").asString()).isEqualTo("/api/analyze");
        assertThat(body.get("requestId").asString()).isEqualTo("upload-1");
        assertThat(body.get("retryable").asBoolean()).isFalse();
    }

    @Test
    void uploadUnderTheRaisedLimitPassesTheMultipartResolver() {
        // 5.5 MB of NUL bytes: past the multipart resolver, the reader rejects it as binary.
        var body = upload(5 * MB + MB / 2);

        assertThat(body.get("type").asString()).isEqualTo("urn:smart-backlog:problem:unsupported-file-type");
    }

    private JsonNode upload(int bytes) {
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("document", new ByteArrayResource(new byte[bytes]) {
            @Override
            public String getFilename() {
                return "big.md";
            }
        });
        var json = RestClient.create("http://localhost:" + port)
                .post()
                .uri("/api/analyze")
                .header("X-Request-Id", "upload-1")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .exchange((request, response) -> {
                    assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
                    return response.bodyTo(String.class);
                });
        return JsonMapper.builder().build().readTree(json);
    }
}

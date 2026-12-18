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
import tools.jackson.databind.json.JsonMapper;

/** MockMvc never enforces multipart limits, so this one runs against the real embedded Tomcat. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "app.ai.mode=mock")
class ApiExceptionHandlerUploadLimitTest {

    @Value("${local.server.port}")
    int port;

    @Test
    void uploadOverFiveMegabytesIsInputTooLarge() {
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("document", new ByteArrayResource(new byte[6 * 1024 * 1024]) {
            @Override
            public String getFilename() {
                return "big.md";
            }
        });

        var response = RestClient.create("http://localhost:" + port)
                .post()
                .uri("/api/analyze")
                .header("X-Request-Id", "upload-1")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .exchange((request, res) -> new Object[] {
                    res.getStatusCode().value(), res.getHeaders().getContentType(), res.bodyTo(String.class)
                });

        assertThat(response[0]).isEqualTo(413);
        assertThat(response[1]).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        var body = JsonMapper.builder().build().readTree((String) response[2]);
        assertThat(body.get("type").asString()).isEqualTo("urn:smart-backlog:problem:input-too-large");
        assertThat(body.get("title").asString()).isEqualTo("Input too large");
        assertThat(body.get("status").asInt()).isEqualTo(413);
        assertThat(body.get("detail").asString()).contains("5 MB", "7 MB");
        assertThat(body.get("instance").asString()).isEqualTo("/api/analyze");
        assertThat(body.get("requestId").asString()).isEqualTo("upload-1");
        assertThat(body.get("retryable").asBoolean()).isFalse();
    }
}

package com.smartbacklog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.ai.mode=mock")
class SmartBacklogApplicationTests {

    @Test
    void contextLoads() {}

    @ParameterizedTest
    @ValueSource(strings = {"--input=notes.md", "--input", "--eval", "--eval=true", "--spring.profiles.active=cli"})
    void cliArgumentsSelectTheCliProfile(String arg) {
        assertThat(SmartBacklogApplication.isCli(new String[] {"--out=out/x", arg}))
                .isTrue();
    }

    @Test
    void anythingElseStartsTheWebServer() {
        assertThat(SmartBacklogApplication.isCli(new String[] {})).isFalse();
        assertThat(SmartBacklogApplication.isCli(new String[] {"--server.port=9090", "--spring.profiles.active=web"}))
                .isFalse();
    }
}

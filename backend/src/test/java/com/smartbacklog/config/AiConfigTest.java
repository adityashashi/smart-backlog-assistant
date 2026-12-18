package com.smartbacklog.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.smartbacklog.ai.MockBacklogAiClient;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class AiConfigTest {

    private static final AiConfig WITH_KEY = new AiConfig(name -> "sk-test-key");
    private static final AiConfig WITHOUT_KEY = new AiConfig(name -> null);
    private static final AiConfig BLANK_KEY = new AiConfig(name -> "  ");

    @Test
    void autoWithAKeyResolvesToLive(CapturedOutput output) {
        assertThat(WITH_KEY.resolveMode(props("auto").ai())).isEqualTo("live");
        assertThat(output)
                .contains(
                        "ai.mode.resolved mode=live model=test-model effort=medium promptVersion=v1 reason=api-key-present");
    }

    @Test
    void autoWithoutAKeyResolvesToMockWithAWarning(CapturedOutput output) {
        assertThat(WITHOUT_KEY.resolveMode(props("auto").ai())).isEqualTo("mock");
        assertThat(BLANK_KEY.resolveMode(props("auto").ai())).isEqualTo("mock");
        assertThat(output)
                .contains("WARN")
                .contains("ai.mode.resolved mode=mock promptVersion=v1 reason=ANTHROPIC_API_KEY not set;"
                        + " serving recorded responses");
    }

    @Test
    void liveWithoutAKeyFailsStartup() {
        assertThatIllegalStateException()
                .isThrownBy(() -> WITHOUT_KEY.resolveMode(props("live").ai()))
                .withMessage("APP_AI_MODE=live requires ANTHROPIC_API_KEY");
        assertThatIllegalStateException()
                .isThrownBy(() -> BLANK_KEY.resolveMode(props("live").ai()));
    }

    @Test
    void liveWithAKeyResolvesToLive(CapturedOutput output) {
        assertThat(WITH_KEY.resolveMode(props("live").ai())).isEqualTo("live");
        assertThat(output).contains("ai.mode.resolved mode=live");
    }

    @Test
    void mockIsMockWhateverTheKey(CapturedOutput output) {
        assertThat(WITH_KEY.resolveMode(props("mock").ai())).isEqualTo("mock");
        assertThat(WITHOUT_KEY.resolveMode(props("mock").ai())).isEqualTo("mock");
        assertThat(output).contains("ai.mode.resolved mode=mock promptVersion=v1 reason=configured");
    }

    @Test
    void anUnknownModeFailsStartup() {
        assertThatIllegalStateException()
                .isThrownBy(() -> WITH_KEY.resolveMode(props("offline").ai()))
                .withMessageContaining("offline");
    }

    @Test
    void mockModeBuildsTheMockClient() {
        var client =
                WITH_KEY.backlogAiClient(props("mock"), JsonMapper.builder().build());

        assertThat(client).isInstanceOf(MockBacklogAiClient.class);
        assertThat(client.mode()).isEqualTo("mock");
    }

    private static AppProperties props(String mode) {
        var zero = BigDecimal.ZERO;
        return new AppProperties(
                new AppProperties.Ai(
                        mode,
                        "test-model",
                        "medium",
                        16000,
                        Duration.ofMinutes(5),
                        0,
                        true,
                        "v1",
                        new AppProperties.Price(zero, zero, zero, zero)),
                new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200),
                ""); // empty = the repo's samples/, which holds generic.json
    }
}

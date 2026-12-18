package com.smartbacklog.config;

import com.smartbacklog.ai.BacklogAiClient;
import com.smartbacklog.ai.LiveBacklogAiClient;
import com.smartbacklog.ai.MockBacklogAiClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Resolves the AI mode at startup (SDD §7.2, D-20) and creates the one {@link BacklogAiClient} bean. */
@Configuration(proxyBeanMethods = false)
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    private final boolean keyPresent;

    // Only presence is kept: the SDK reads the key itself through fromEnv().
    public AiConfig(@Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        this.keyPresent = !apiKey.isBlank();
    }

    @Bean
    BacklogAiClient backlogAiClient(AppProperties props, JsonMapper jsonMapper) {
        if (resolveMode(props.ai()).equals("live")) {
            return LiveBacklogAiClient.fromEnv(props);
        }
        // Mock mode builds no SDK client at all, so it needs neither a key nor network access.
        return new MockBacklogAiClient(props, jsonMapper);
    }

    /** "live" or "mock". */
    String resolveMode(AppProperties.Ai ai) {
        var mode = ai.mode();
        if (mode.equals("mock")) {
            log.info("ai.mode.resolved mode=mock promptVersion={} reason=configured", ai.promptVersion());
            return "mock";
        }
        if (!mode.equals("auto") && !mode.equals("live")) {
            throw new IllegalStateException("app.ai.mode must be auto, live or mock, not '" + mode + "'");
        }
        if (keyPresent) {
            log.info(
                    "ai.mode.resolved mode=live model={} effort={} promptVersion={} reason=api-key-present",
                    ai.model(),
                    ai.effort(),
                    ai.promptVersion());
            return "live";
        }
        if (mode.equals("live")) {
            throw new IllegalStateException("APP_AI_MODE=live requires ANTHROPIC_API_KEY");
        }
        log.warn(
                "ai.mode.resolved mode=mock promptVersion={} reason=ANTHROPIC_API_KEY not set; serving canned"
                        + " responses",
                ai.promptVersion());
        return "mock";
    }
}

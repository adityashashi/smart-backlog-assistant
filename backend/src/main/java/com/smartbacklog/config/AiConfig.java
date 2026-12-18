package com.smartbacklog.config;

import com.smartbacklog.ai.BacklogAiClient;
import com.smartbacklog.ai.LiveBacklogAiClient;
import com.smartbacklog.ai.MockBacklogAiClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Resolves the AI mode at startup (SDD §7.2, D-20) and creates the one {@link BacklogAiClient} bean. */
@Configuration(proxyBeanMethods = false)
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    /** Seam so tests choose whether the key is present without touching the real environment. */
    interface EnvReader {
        String get(String name);
    }

    private final EnvReader env;

    public AiConfig() {
        this(System::getenv);
    }

    AiConfig(EnvReader env) {
        this.env = env;
    }

    @Bean
    BacklogAiClient backlogAiClient(AppProperties props, JsonMapper jsonMapper) {
        if (resolveMode(props.ai()).equals("live")) {
            return LiveBacklogAiClient.fromEnv(props);
        }
        // Mock mode builds no SDK client at all, so it needs neither a key nor network access.
        return new MockBacklogAiClient(props, jsonMapper);
    }

    /** "live" or "mock". Only the key's presence is read; the SDK reads the key itself. */
    String resolveMode(AppProperties.Ai ai) {
        var mode = ai.mode();
        if (mode.equals("mock")) {
            log.info("ai.mode.resolved mode=mock promptVersion={} reason=configured", ai.promptVersion());
            return "mock";
        }
        if (!mode.equals("auto") && !mode.equals("live")) {
            throw new IllegalStateException("app.ai.mode must be auto, live or mock, not '" + mode + "'");
        }
        var key = env.get("ANTHROPIC_API_KEY");
        if (key != null && !key.isBlank()) {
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
                "ai.mode.resolved mode=mock promptVersion={} reason=ANTHROPIC_API_KEY not set; serving recorded"
                        + " responses",
                ai.promptVersion());
        return "mock";
    }
}

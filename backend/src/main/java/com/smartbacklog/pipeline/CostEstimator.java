package com.smartbacklog.pipeline;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.TokenUsage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/** Token usage × configured prices (SDD §7.6). */
@Component
public class CostEstimator {

    private final AppProperties.Price price;

    public CostEstimator(AppProperties props) {
        this.price = props.ai().price();
    }

    public BigDecimal estimate(TokenUsage usage) {
        // Tokens × USD per million tokens is micro-dollars; input tokens already exclude cached ones.
        var microDollars = price.inputPerMtok()
                .multiply(BigDecimal.valueOf(usage.inputTokens()))
                .add(price.cacheWritePerMtok().multiply(BigDecimal.valueOf(usage.cacheCreationInputTokens())))
                .add(price.cacheReadPerMtok().multiply(BigDecimal.valueOf(usage.cacheReadInputTokens())))
                .add(price.outputPerMtok().multiply(BigDecimal.valueOf(usage.outputTokens())));
        return microDollars.movePointLeft(6).setScale(4, RoundingMode.HALF_UP);
    }
}

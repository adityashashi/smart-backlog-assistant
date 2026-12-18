package com.smartbacklog.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.TokenUsage;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class CostEstimatorTest {

    private final CostEstimator estimator = new CostEstimator(props("4.00", "20.00", "5.00", "0.20"));

    @Test
    void weighsEachTokenKindByItsConfiguredPrice() {
        // 4210 × 4 + 5876 × 20 + 0 × 5 + 2304 × 0.20 = 134,820.8 µ$ → 0.1348208
        assertThat(estimator.estimate(new TokenUsage(4210, 5876, 0, 2304))).isEqualTo(new BigDecimal("0.1348"));
    }

    @Test
    void cacheWritesUseTheCacheWritePrice() {
        assertThat(estimator.estimate(new TokenUsage(0, 0, 1_000_000, 0))).isEqualTo(new BigDecimal("5.0000"));
    }

    @Test
    void roundsHalfUpToFourDecimals() {
        // 250 × 0.20 / 1e6 = 0.00005 exactly: HALF_UP gives 0.0001 where HALF_EVEN would give 0.0000.
        assertThat(estimator.estimate(new TokenUsage(0, 0, 0, 250))).isEqualTo(new BigDecimal("0.0001"));
    }

    @Test
    void zeroUsageCostsNothing() {
        assertThat(estimator.estimate(new TokenUsage(0, 0, 0, 0))).isEqualTo(new BigDecimal("0.0000"));
    }

    @Test
    void pricesComeFromConfiguration() {
        var custom = new CostEstimator(props("1.00", "2.00", "3.00", "4.00"));

        assertThat(custom.estimate(new TokenUsage(1_000_000, 1_000_000, 1_000_000, 1_000_000)))
                .isEqualTo(new BigDecimal("10.0000"));
    }

    private static AppProperties props(String input, String output, String cacheWrite, String cacheRead) {
        var price = new AppProperties.Price(
                new BigDecimal(input), new BigDecimal(output), new BigDecimal(cacheWrite), new BigDecimal(cacheRead));
        return new AppProperties(
                new AppProperties.Ai(
                        "mock", "test-model", "medium", 16000, Duration.ofMinutes(5), 0, true, "v1", price),
                new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200),
                "/tmp");
    }
}

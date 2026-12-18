package com.smartbacklog.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Pins the output schema the live client sends (SDD §4.2 UNVERIFIED items): property order is
 * what makes the model ground requirements before it writes stories, and enum lists keep values parseable.
 */
@WireMockTest
class SchemaShapeTest {

    private static JsonNode schema;

    @BeforeAll
    static void captureSchema(WireMockRuntimeInfo wm) {
        LiveBacklogAiClientTest.stub(200, "messages-success.json");
        var sdk = AnthropicOkHttpClient.builder()
                .baseUrl(wm.getHttpBaseUrl())
                .apiKey("sk-test-key")
                .maxRetries(0)
                .build();
        var client = new LiveBacklogAiClient(sdk, LiveBacklogAiClientTest.props("medium", true));
        client.analyze(LiveBacklogAiClientTest.REQUEST);
        client.destroy();
        schema = LiveBacklogAiClientTest.sentBody().at("/output_config/format/schema");
    }

    @Test
    void topLevelGroundsBeforeItWritesStories() {
        assertThat(propertyNames(schema))
                .containsExactly("summary", "stories", "backlogAnalysis", "openQuestions", "assumptions");
        assertThat(schema.get("required").valueStream().map(JsonNode::asString))
                .containsExactly("summary", "stories", "backlogAnalysis", "openQuestions", "assumptions");
        assertThat(propertyNames(property(schema, "summary")))
                .containsExactly("overview", "keyRequirements", "outOfScope");
        assertThat(propertyNames(items(property(property(schema, "summary"), "keyRequirements"))))
                .containsExactly("id", "statement", "sourceQuote", "kind");
    }

    @Test
    void storyFieldsKeepTheSddOrder() {
        assertThat(propertyNames(story()))
                .containsExactly(
                        "id",
                        "title",
                        "role",
                        "goal",
                        "benefit",
                        "description",
                        "acceptanceCriteria",
                        "priority",
                        "priorityRationale",
                        "category",
                        "estimate",
                        "sourceRefs",
                        "relatedBacklogIds");
        assertThat(propertyNames(items(property(story(), "acceptanceCriteria"))))
                .containsExactly("given", "when", "then");
    }

    @Test
    void enumsBecomeSchemaEnumsOfTheConstantNames() {
        assertThat(enumValues(property(story(), "priority"))).containsExactly("MUST", "SHOULD", "COULD", "WONT");
        assertThat(enumValues(property(story(), "category")))
                .containsExactly("FEATURE", "BUG", "TECH_DEBT", "UX", "SECURITY", "PERFORMANCE", "INFRA", "DOCS");
        assertThat(enumValues(property(story(), "estimate"))).containsExactly("XS", "S", "M", "L", "XL");
        assertThat(enumValues(property(items(property(property(schema, "summary"), "keyRequirements")), "kind")))
                .containsExactly("FUNCTIONAL", "NON_FUNCTIONAL", "CONSTRAINT");
    }

    private static JsonNode story() {
        return items(property(schema, "stories"));
    }

    private static List<String> propertyNames(JsonNode node) {
        return resolve(node).get("properties").propertyNames().stream().toList();
    }

    private static JsonNode property(JsonNode node, String name) {
        return resolve(resolve(node).get("properties").get(name));
    }

    private static JsonNode items(JsonNode node) {
        return resolve(resolve(node).get("items"));
    }

    private static List<String> enumValues(JsonNode node) {
        return resolve(node).get("enum").valueStream().map(JsonNode::asString).toList();
    }

    /** The generator may hoist reused types into {@code $defs}; follow local references. */
    private static JsonNode resolve(JsonNode node) {
        var ref = node.path("$ref");
        return ref.isMissingNode() ? node : resolve(schema.at(ref.asString().substring(1)));
    }
}

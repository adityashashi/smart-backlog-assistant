# Messages API fixtures

Canned Anthropic Messages API **HTTP response bodies** for WireMock tests of the real SDK wiring
(`docs/research/01-anthropic-java-sdk.md` §9). A test stubs `POST /v1/messages` with one of these files,
points the client at WireMock (`AnthropicOkHttpClient.builder().baseUrl(wm.getHttpBaseUrl()).apiKey("sk-test-key").maxRetries(0)`),
and asserts the typed result or the mapped error.

| File | Scenario |
|------|----------|
| `messages-minimal.json` | Smallest valid structured-output reply: an empty `thinking` block (Opus 5.5 default `display: "omitted"`) followed by a `text` block whose value is the result JSON encoded as a string. Its payload shape is illustrative only; replace it with one matching the real output schema once the model records exist. |

Planned additions: refusal (`stop_reason: "refusal"`), truncation (`stop_reason: "max_tokens"`), and error bodies for 400/429/500
(`{"type":"error","error":{"type":"rate_limit_error","message":"..."},"request_id":"req_test"}`).

Rules:

- SDK 3.x sends `Authorization: Bearer <key>`, not `x-api-key`; match on that header.
- Never commit a response captured with a real key in its headers; these files hold bodies only.
- Do not add OkHttp 5 / `mockwebserver3` to the test classpath (it clashes with the SDK's OkHttp 4.12).

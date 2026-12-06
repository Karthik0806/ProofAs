package dev.proofas;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TestInboxTest {
    private final UUID attempt = UUID.randomUUID();
    private final String messageId = TestInbox.messageId(attempt);
    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://mailpit:8025");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final TestInbox inbox = new TestInbox(builder.build());

    @Test
    void readsTheTextMailpitCaptured() {
        server.expect(queryParam("query", "message-id:" + messageId)).andRespond(withSuccess(
                "{\"messages\":[{\"ID\":\"capture1\",\"MessageID\":\"" + messageId + "\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://mailpit:8025/api/v1/message/capture1")).andRespond(withSuccess("""
                {"ID":"capture1","MessageID":"%s","Subject":"Edited subject","Text":"Edited body",
                 "To":[{"Address":"preview@example.test"}]}
                """.formatted(messageId), MediaType.APPLICATION_JSON));
        assertThat(inbox.find(attempt)).isEqualTo(new TestInbox.CapturedMessage(
                "Edited subject", "Edited body", "preview@example.test"));
        server.verify();
    }

    @Test
    void ignoresUnrelatedSearchResults() {
        server.expect(queryParam("query", "message-id:" + messageId)).andRespond(withSuccess(
                "{\"messages\":[{\"ID\":\"capture1\",\"MessageID\":\"another@example.test\"}]}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> inbox.find(attempt)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
        server.verify();
    }
}

package dev.proofas;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
class TestInbox {
    static final String RECIPIENT = "preview@example.test";
    private final RestClient mailpit;

    @Autowired
    TestInbox(@Value("${proofas.mailpit-url}") String url) {
        var transport = new SimpleClientHttpRequestFactory();
        transport.setConnectTimeout(Duration.ofSeconds(2));
        transport.setReadTimeout(Duration.ofSeconds(3));
        mailpit = RestClient.builder().baseUrl(url).requestFactory(transport).build();
    }

    TestInbox(RestClient mailpit) {
        this.mailpit = mailpit;
    }

    static String messageId(UUID attempt) {
        return attempt + "@proofas.example.test";
    }

    CapturedMessage find(UUID attempt) {
        String expectedId = messageId(attempt);
        try {
            var search = mailpit.get().uri(builder -> builder.path("/api/v1/search")
                    .queryParam("query", "message-id:" + expectedId).queryParam("limit", 5).build())
                    .retrieve().body(Search.class);
            if (search != null && search.messages() != null) {
                for (var result : search.messages()) {
                    if (!expectedId.equals(result.messageId()) || result.id() == null
                            || !result.id().matches("[a-zA-Z0-9]+")) {
                        continue;
                    }
                    var message = mailpit.get().uri("/api/v1/message/{id}", result.id())
                            .retrieve().body(MailpitMessage.class);
                    if (message != null && expectedId.equals(message.messageId()) && message.to() != null
                            && message.to().size() == 1 && RECIPIENT.equals(message.to().getFirst().address())) {
                        return new CapturedMessage(message.subject(), message.text(), RECIPIENT);
                    }
                }
            }
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The local test inbox is unavailable. Try again shortly.");
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Mailpit has no captured copy for this attempt.");
    }

    record CapturedMessage(String subject, String body, String recipient) {}
    private record Search(List<SearchResult> messages) {}
    private record SearchResult(@JsonProperty("ID") String id, @JsonProperty("MessageID") String messageId) {}
    private record Address(@JsonProperty("Address") String address) {}
    private record MailpitMessage(@JsonProperty("MessageID") String messageId, @JsonProperty("Subject") String subject,
                                  @JsonProperty("Text") String text, @JsonProperty("To") List<Address> to) {}
}

package dev.proofas;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.mock.web.MockHttpSession;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkspaceApiTest {
    private final ProfileStore profiles = mock(ProfileStore.class);
    private final Directory directory = mock(Directory.class);
    private final Outreach outreach = mock(Outreach.class);
    private final ObjectMapper json = new ObjectMapper();
    private MockMvc web;
    private final UUID owner = UUID.randomUUID();
    private final TestInbox inbox = mock(TestInbox.class);
    private MockHttpSession session;

    @BeforeEach
    void prepareWorkspace() throws Exception {
        when(profiles.get(any())).thenReturn(Profile.empty());
        WorkspaceApi api = new WorkspaceApi(profiles, new ResumeReader("pdftotext"), directory,
                new Matching(), outreach, inbox);
        web = MockMvcBuilders.standaloneSetup(api).setControllerAdvice(new ApiErrors())
                .addFilters(new WorkspaceFilter()).build();
        session = new MockHttpSession();
        session.setAttribute(Accounts.ACCOUNT, new SessionAccount(owner, "user@example.test"));
    }

    @Test
    void importsTheSampleAndUsesItsSavedFactsForRankingAndDrafting() throws Exception {
        byte[] sample;
        try (var stream = getClass().getResourceAsStream("/static/sample-resume.txt")) {
            sample = stream.readAllBytes();
        }
        String data = web.perform(multipart("/api/resume").file(new MockMultipartFile(
                        "file", "sample-resume.txt", "text/plain", sample))
                .session(session).header("X-ProofAs-Request", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.education").value("IIT Bombay"))
                .andReturn().getResponse().getContentAsString();
        Profile profile = json.readValue(data, Profile.class);
        when(profiles.save(owner, profile)).thenReturn(profile);
        when(profiles.get(owner)).thenReturn(profile);

        web.perform(put("/api/profile").session(session).header("X-ProofAs-Request", "1")
                        .contentType(MediaType.APPLICATION_JSON).content(data))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Riya Rao"));
        verify(profiles).save(eq(owner), eq(profile));

        Founder founder = new Founder("ri", "Ritesh Arora", "Co-founder", "IIT Bombay", "Built BrowserStack",
                "https://www.browserstack.com/company", List.of("Testing automation"), "BrowserStack", "Mumbai",
                "Developer tools", "cross-browser testing", "https://www.browserstack.com/",
                "https://www.browserstack.com/company", List.of("Developer tools"));
        when(directory.all()).thenReturn(List.of(founder));
        when(directory.get("ri")).thenReturn(founder);

        web.perform(get("/api/matches").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].score").value(11));
        web.perform(get("/api/founders/ri/draft").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subject").value("A quick question about BrowserStack"));
    }

    @Test
    void onlyOpensMailpitPreviewForTheOwner() throws Exception {
        UUID attempt = UUID.randomUUID();
        OutreachRow row = new OutreachRow("ri", "Ritesh", "BrowserStack", "Edited subject", "Edited text",
                "TEST_SENT", Outcome.NONE, "", attempt, OffsetDateTime.now(), OffsetDateTime.now());
        when(outreach.find(owner, "ri")).thenReturn(Optional.of(row));
        when(inbox.find(attempt)).thenReturn(new TestInbox.CapturedMessage("Edited subject", "Edited text", TestInbox.RECIPIENT));

        web.perform(get("/api/outreach/ri/preview")).andExpect(status().isUnauthorized());
        MockHttpSession other = new MockHttpSession();
        other.setAttribute(Accounts.ACCOUNT, new SessionAccount(UUID.randomUUID(), "other@example.test"));
        web.perform(get("/api/outreach/ri/preview").session(other)).andExpect(status().isNotFound());
        web.perform(get("/api/outreach/ri/preview").session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.body").value("Edited text"));
        verify(inbox).find(attempt);
    }

    @Test
    void rejectsCrossOriginStyleMutationsAndIncompleteProfiles() throws Exception {
        web.perform(put("/api/profile").session(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        web.perform(put("/api/profile").session(session).header("X-ProofAs-Request", "1")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}

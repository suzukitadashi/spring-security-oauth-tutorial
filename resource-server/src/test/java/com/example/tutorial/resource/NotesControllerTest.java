package com.example.tutorial.resource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class NotesControllerTest {
    @Autowired MockMvc mvc;

    @Test
    void publicEndpointIsOpen() throws Exception {
        mvc.perform(get("/api/public")).andExpect(status().isOk());
    }

    @Test
    void notesRequireToken() throws Exception {
        mvc.perform(get("/api/notes")).andExpect(status().isUnauthorized());
    }

    @Test
    void readScopeCanListNotes() throws Exception {
        mvc.perform(get("/api/notes").with(jwt().authorities(() -> "SCOPE_notes.read")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notes").isArray());
    }

    @Test
    void readScopeCannotCreateNote() throws Exception {
        mvc.perform(post("/api/notes").with(jwt().authorities(() -> "SCOPE_notes.read"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void writeScopeCanCreateNote() throws Exception {
        mvc.perform(post("/api/notes").with(jwt().authorities(() -> "SCOPE_notes.write"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hello\"}"))
            .andExpect(status().isCreated());
    }

    @Test
    void adminEndpointRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/admin/stats").with(jwt().authorities(() -> "SCOPE_notes.read")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/stats").with(jwt().authorities(() -> "ROLE_ADMIN")))
            .andExpect(status().isOk());
    }
}

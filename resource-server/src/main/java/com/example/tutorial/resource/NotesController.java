package com.example.tutorial.resource;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@RestController
@RequestMapping("/api")
public class NotesController {
    private final List<String> notes = new CopyOnWriteArrayList<>(List.of("最初のメモ"));

    @GetMapping("/public")
    Map<String, String> publicInfo() { return Map.of("message", "誰でも見られる"); }

    @GetMapping("/notes")
    @PreAuthorize("hasAuthority('SCOPE_notes.read')")
    Map<String, Object> list(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("subject", jwt.getSubject(), "notes", notes);
    }

    @PostMapping("/notes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCOPE_notes.write')")
    Map<String, Object> create(@RequestBody Map<String, String> body) {
        notes.add(body.getOrDefault("text", ""));
        return Map.of("notes", notes);
    }

    @GetMapping("/admin/stats")
    Map<String, Object> stats() { return Map.of("count", notes.size()); }
}

package com.example.tutorial.resource;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 【雛形】メモAPI（リソースサーバー）。
 * 完成形（解答例）は solution ブランチの同ファイルを見てください。
 */
@RestController
@RequestMapping("/api")
public class NotesController {
    // 学習用のインメモリストア（初期値1件）
    private final List<String> notes = new CopyOnWriteArrayList<>(List.of("最初のメモ"));

    /**
     * TODO 第6章（docs/06-resource-server.md）: 誰でも見られる公開情報を返す。
     * "message" キーの Map を実装する（認可は SecurityConfig 側で /api/public を公開する）。
     */
    @GetMapping("/public")
    Map<String, String> publicInfo() {
        // プレースホルダ
        return Map.of("message", "TODO: 第6章で実装する");
    }

    /**
     * TODO 第6章（docs/06-resource-server.md）: メモ一覧を返す。
     * - @PreAuthorize("hasAuthority('SCOPE_notes.read')") を付ける
     * - @AuthenticationPrincipal Jwt から subject を取り出し、notes と一緒に Map で返す
     */
    @GetMapping("/notes")
    Map<String, Object> list(@AuthenticationPrincipal Jwt jwt) {
        // プレースホルダ
        return Map.of("message", "TODO: 第6章で実装する");
    }

    /**
     * TODO 第6章（docs/06-resource-server.md）: メモを追加する。
     * - @PreAuthorize("hasAuthority('SCOPE_notes.write')") を付ける
     * - リクエストボディの "text" を notes に追加し、201 Created で一覧を返す
     */
    @PostMapping("/notes")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> create(@RequestBody Map<String, String> body) {
        // プレースホルダ: 追加はしない
        return Map.of("message", "TODO: 第6章で実装する");
    }

    /**
     * TODO 第6章（docs/06-resource-server.md）: 管理者用にメモ件数を返す。
     * 認可（ROLE_ADMIN）は SecurityConfig 側の /api/admin/** 設定で行う。
     * "count" キーで notes の件数を返す Map を実装する。
     */
    @GetMapping("/admin/stats")
    Map<String, Object> stats() {
        // プレースホルダ
        return Map.of("message", "TODO: 第6章で実装する");
    }
}

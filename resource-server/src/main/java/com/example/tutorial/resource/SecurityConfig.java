package com.example.tutorial.resource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 【雛形】リソースサーバーのセキュリティ設定。
 * 完成形（解答例）は solution ブランチの同ファイルを見てください。
 *
 * TODO 第6章（docs/06-resource-server.md）: クラスに @EnableMethodSecurity を付け、
 * NotesController の @PreAuthorize を有効化する。
 */
@Configuration
public class SecurityConfig {

    /**
     * TODO 第6章（docs/06-resource-server.md）: JWT検証用フィルタチェーンを実装する。
     * - セッションは STATELESS
     * - CSRF無効化（BearerトークンAPIはセッションCookieを使わないため。第8章）
     * - /api/public は公開、/api/admin/** は ROLE_ADMIN、それ以外は認証必須
     * - oauth2ResourceServer の jwt に下記 jwtConverter() を設定する
     */
    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(c -> c.disable()) // BearerトークンAPIはセッションCookieを使わないため無効化（第8章）
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/public").permitAll()
                .requestMatchers("/api/admin/**").hasAuthority("ROLE_ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter())));
        return http.build();
    }

    /**
     * TODO 第6章（docs/06-resource-server.md）: JWTから権限への変換を実装する。
     * JwtGrantedAuthoritiesConverter で scope クレームを SCOPE_xxx に変換し、
     * さらに roles クレーム（認可サーバーが付与）を権限として追加する。
     */
    Converter<Jwt, AbstractAuthenticationToken> jwtConverter() {
        // プレースホルダ: デフォルト変換のみ（rolesクレームは取り込まれない）
        return new JwtAuthenticationConverter();
    }
}

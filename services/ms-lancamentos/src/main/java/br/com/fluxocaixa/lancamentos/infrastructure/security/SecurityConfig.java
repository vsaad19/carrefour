package br.com.fluxocaixa.lancamentos.infrastructure.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] PUBLICOS = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus",
            "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/dev/token"
    };

    @Bean
    SecurityFilterChain filtros(HttpSecurity http) throws Exception {
        return http
                // API sem sessao e sem cookie: nao ha superficie para CSRF.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(req -> req
                        .requestMatchers(PUBLICOS).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .headers(h -> h.frameOptions(f -> f.deny()))
                .build();
    }

    @Bean
    JwtAuthenticationConverter conversorDeAutoridades() {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::autoridades);
        return converter;
    }

    static Collection<GrantedAuthority> autoridades(Jwt jwt) {
        List<String> papeis = jwt.getClaimAsStringList("roles");
        if (papeis == null) {
            return List.of();
        }
        return papeis.stream()
                .map(p -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + p))
                .toList();
    }

    /**
     * Em producao o decoder vem do issuer-uri (JWKS do Keycloak, chaves rotacionadas).
     * O segredo simetrico existe so para que o ambiente local suba com um comando.
     */
    @Bean
    @ConditionalOnProperty(name = "app.security.jwt.segredo")
    JwtDecoder decoderSimetrico(
            @org.springframework.beans.factory.annotation.Value("${app.security.jwt.segredo}") String segredo) {
        var chave = new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(chave).build();
    }
}

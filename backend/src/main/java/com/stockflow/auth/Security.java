package com.stockflow.auth;

import static org.springframework.http.HttpMethod.*;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.util.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class Security {
  @Bean
  BCryptPasswordEncoder passwords() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  SecretKey key(@Value("${JWT_SECRET}") String secret) {
    if (secret.length() < 32) throw new IllegalStateException("Set JWT_SECRET (32+ characters)");
    return new SecretKeySpec(
        secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256");
  }

  @Bean
  JwtEncoder encoder(SecretKey key) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  @Bean
  JwtDecoder decoder(SecretKey key, Accounts accounts) {
    var decoder = NimbusJwtDecoder.withSecretKey(key).build();
    OAuth2TokenValidator<Jwt> valid =
        j ->
            accounts
                    .findById(Long.valueOf(j.getSubject()))
                    .filter(
                        a ->
                            a.isActive()
                                && a.getRevision() == ((Number) j.getClaim("rev")).longValue()
                                && a.getRole().equals(j.getClaimAsString("role")))
                    .isPresent()
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), valid));
    return decoder;
  }

  @Bean
  SecurityFilterChain chain(HttpSecurity http) throws Exception {
    String p = "/api/v1/";
    return http.csrf(c -> c.disable())
        .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            c ->
                c.requestMatchers(
                        "/actuator/health", "/actuator/prometheus",
                        p + "health", p + "auth/login", p + "auth/refresh", p + "auth/logout")
                    .permitAll()
                    .requestMatchers(p + "auth/**")
                    .authenticated()
                    .requestMatchers(p + "users/**", p + "activities/**")
                    .hasRole("ADMIN")
                    .requestMatchers(
                        GET,
                        p + "products/**",
                        p + "categories/**",
                        p + "warehouses/**",
                        p + "inventory/**",
                        p + "customers/**",
                        p + "suppliers/**",
                        p + "sales/**",
                        p + "purchases/**")
                    .authenticated()
                    .requestMatchers(p + "warehouses/**")
                    .hasRole("ADMIN")
                    .requestMatchers(POST, p + "sales", p + "purchases")
                    .authenticated()
                    .anyRequest()
                    .hasAnyRole("ADMIN", "MANAGER"))
        .oauth2ResourceServer(
            c ->
                c.jwt(
                    j ->
                        j.jwtAuthenticationConverter(
                            t ->
                                new JwtAuthenticationToken(
                                    t,
                                    List.of(
                                        new SimpleGrantedAuthority(
                                            "ROLE_" + t.getClaimAsString("role")))))))
        .build();
  }
}

package com.addressbook;

import java.time.*;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;
import jakarta.servlet.http.*;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

@Configuration
class Security implements WebMvcConfigurer {
    @Bean
    SecretKey key() throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("HmacSHA256");
        generator.init(256);
        return generator.generateKey();
    }

    @Bean
    JwtEncoder encoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder decoder(SecretKey key, SessionRepository sessions) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(new JwtTimestampValidator(Duration.ZERO));
        return raw -> {
            Jwt jwt = decoder.decode(raw);
            boolean valid = sessions.existsBySidAndAccountUsernameAndAccountRoleAndAccountEnabledTrueAndExpiresAfter(
                UUID.fromString(jwt.getId()),jwt.getSubject(),jwt.getClaimAsString("role"),Instant.now());
            if (!valid) throw new BadJwtException("Session expired");
            return jwt;
        };
    }

    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        String addresses = "/api/addresses/**";
        return http.csrf(c->c.disable())
            .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a->a
                .requestMatchers(HttpMethod.POST,"/api/auth/login","/api/auth/refresh","/api/auth/logout").permitAll()
                .requestMatchers("/api/users/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET,addresses).authenticated()
                .requestMatchers(HttpMethod.POST,addresses).hasAnyRole("ADMIN","USER")
                .requestMatchers(HttpMethod.PUT,addresses).hasAnyRole("ADMIN","USER")
                .requestMatchers(HttpMethod.DELETE,addresses).hasRole("ADMIN")
                .requestMatchers("/api/**").denyAll()
                .anyRequest().permitAll())
            .oauth2ResourceServer(o->o.jwt(j->j.jwtAuthenticationConverter(jwt->
                new JwtAuthenticationToken(jwt,List.of(new SimpleGrantedAuthority("ROLE_"+jwt.getClaimAsString("role")))))))
            .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'self'; frame-ancestors 'none'; base-uri 'none'")))
            .build();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
                var user = request.getUserPrincipal();
                org.slf4j.LoggerFactory.getLogger("audit").info("user={} method={} route={} id={} status={}",
                    user==null?request.getAttribute("actor"):user.getName(), request.getMethod(),
                    request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE),
                    request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE),response.getStatus());
            }
        }).addPathPatterns("/api/**");
    }
}

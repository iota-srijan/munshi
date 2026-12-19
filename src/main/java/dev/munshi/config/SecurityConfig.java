package dev.munshi.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/** One shop, one login. Without a password in the configuration the app does not start, so it is never open by accident. */
@Configuration
@ConditionalOnWebApplication
public class SecurityConfig {

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/chat.html", "/api/demo-chat/**", "/style.css", "/app.js", "/actuator/health", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(f -> f.defaultSuccessUrl("/", true))
                .exceptionHandling(e -> e.defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/api/**")))
                .csrf(CsrfConfigurer::spa)
                .build();
    }

    @Bean
    UserDetailsService users(MunshiProperties properties) {
        if (properties.password() == null || properties.password().isBlank()) {
            throw new IllegalStateException("Set MUNSHI_PASSWORD, the shopkeeper's login password");
        }
        return new InMemoryUserDetailsManager(User.withUsername("shop")
                .password(PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(properties.password())).roles("SHOP").build());
    }
}

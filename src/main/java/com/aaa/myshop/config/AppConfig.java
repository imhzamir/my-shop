package com.aaa.myshop.config;

import jakarta.servlet.DispatcherType;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.session.HttpSessionEventPublisher;

@Configuration
@EnableConfigurationProperties(ShopProperties.class)
public class AppConfig {

    @Bean
    Clock clock(ShopProperties shop) {
        return Clock.system(shop.zone());
    }

    /** Staff may open only what is listed here. Every other page, including any added later, is for admins. */
    @Bean
    SecurityFilterChain security(HttpSecurity http, SessionRegistry sessions, Clock clock) throws Exception {
        LoginLimit limit = new LoginLimit(clock);
        var welcome = new SavedRequestAwareAuthenticationSuccessHandler(); // goes to the page first asked for, or to "/"
        return http
                .addFilterBefore(limit, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/login", "/app.css", "/app.js", "/theme.js", "/charts.js", "/favicon.svg", "/icons.svg",
                                "/fonts/**").permitAll()
                        .requestMatchers("/products/new").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/", "/sales", "/sales/new", "/sales/products", "/sales/customers", "/sales/{id}", "/products",
                                "/products/{code}", "/products/{code}/qr.svg", "/labels", "/account",
                                "/customers", "/customers/{id}", "/online", "/cash/count")
                        .hasAnyRole("ADMIN", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/sales", "/labels/print", "/account", "/customers/{id}/payments", "/online/{id}/move", "/cash/count")
                        .hasAnyRole("ADMIN", "STAFF")
                        .anyRequest().hasRole("ADMIN"))
                .formLogin(f -> f.loginPage("/login").successHandler((request, response, login) -> {
                    limit.succeeded(request);
                    welcome.onAuthenticationSuccess(request, response, login);
                }).permitAll())
                .logout(l -> l.logoutSuccessUrl("/login?logout"))
                // No limit on logins; the registry lets UserService end the sessions of a changed account.
                .sessionManagement(s -> s.maximumSessions(-1).sessionRegistry(sessions).expiredUrl("/login?expired"))
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }
}

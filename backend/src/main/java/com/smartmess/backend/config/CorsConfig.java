package com.smartmess.backend.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * The cross origin configuration of the API.
 *
 * <p>Only the AppSumo endpoints may be reached with credentials. The
 * AppSumo link start request is the one request that needs the
 * browser to accept the HttpOnly ticket cookie, so the credentialed
 * response is scoped to the AppSumo paths and every other endpoint
 * keeps the plain, credential free behaviour it had before.
 *
 * <p>The origins are listed explicitly. A wildcard origin is
 * rejected by the browser when credentials are allowed, and Spring
 * refuses the combination outright, so the list has to name the
 * frontend origins.
 *
 * <p>The AppSumo pattern is registered first because
 * {@link UrlBasedCorsConfigurationSource} resolves a request against
 * the registered patterns in registration order and returns the first
 * match. It does not prefer the most specific pattern and it does not
 * combine configurations, so a general pattern registered first would
 * shadow the AppSumo one completely and the credentialed response
 * headers would never be sent.
 */
@Configuration
public class CorsConfig {

    /*
     * The origins that may reach the API.
     */
    private static final List<String> ALLOWED_ORIGINS = List.of(
            "http://localhost:5173",
            "https://smart-mess-client.onrender.com"
    );

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration appSumo = new CorsConfiguration();

        appSumo.setAllowedOrigins(ALLOWED_ORIGINS);
        appSumo.setAllowedMethods(
                List.of("GET", "POST", "PUT", "OPTIONS")
        );
        appSumo.setAllowedHeaders(List.of("*"));
        appSumo.setAllowCredentials(true);
        appSumo.setMaxAge(3600L);

        CorsConfiguration general = new CorsConfiguration();

        general.setAllowedOrigins(ALLOWED_ORIGINS);
        general.setAllowedMethods(List.of("*"));
        general.setAllowedHeaders(List.of("*"));
        general.setAllowCredentials(false);
        general.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        /*
         * The AppSumo pattern comes first. See the class comment for
         * why the order matters.
         */
        source.registerCorsConfiguration("/api/appsumo/**", appSumo);
        source.registerCorsConfiguration("/**", general);

        return source;
    }
}

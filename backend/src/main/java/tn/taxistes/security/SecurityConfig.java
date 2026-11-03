package tn.taxistes.security;

import java.util.List;

import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import tn.taxistes.common.TaxistesProperties;

/**
 * Stateless API. Everything a citizen needs to report and browse is public; account-bound
 * endpoints ({@code /me/**}, flags) require one of our own ES256 JWTs, issued by the account module.
 * Staff endpoints ({@code /api/v1/admin/**}) have their own chain, see {@code StaffSecurityConfig}.
 */
@Configuration
@EnableWebSecurity
class SecurityConfig {

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
		http
			.csrf(csrf -> csrf.disable())
			.cors(Customizer.withDefaults())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth
				// let the container's error page through, or every unhandled 5xx surfaces as a 401
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.GET,
						"/api/v1/incident-types", "/api/v1/areas", "/api/v1/areas/**", "/api/v1/stats/**",
						"/api/v1/reports", "/api/v1/reports/heatmap", "/api/v1/reports/*",
						"/api/v1/taxis/lookup",
						"/api/v1/taxis/ranking",
						"/api/v1/taxis/*/reports",
						"/api/v1/rights",
						"/api/v1/pois",
						"/actuator/health", "/actuator/health/**",
						"/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
						"/swagger-ui.html", "/swagger-ui/**").permitAll()
				// apps revalidate the gazetteer with HEAD before downloading it
				.requestMatchers(HttpMethod.HEAD, "/api/v1/areas/bundle").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/reports", "/api/v1/auth/**").permitAll()
				// evidence uploads carry their own token (X-Evidence-Token), handed out with the new report
				.requestMatchers(HttpMethod.POST, "/api/v1/reports/*/evidence").permitAll()
				.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
				.anyRequest().authenticated())
			.oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
		return http.build();
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(TaxistesProperties props) {
		CorsConfiguration cors = new CorsConfiguration();
		cors.setAllowedOrigins(props.security().corsAllowedOrigins());
		cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
		cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept-Language",
				"X-Install-Id", "X-Client-Platform", "X-Turnstile-Token"));
		cors.setExposedHeaders(List.of("Location", "Retry-After"));
		cors.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", cors);
		return source;
	}
}

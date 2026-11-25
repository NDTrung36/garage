package vn.garage.identity.infrastructure;

import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import org.springframework.core.env.Environment;
import com.fasterxml.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfiguration {
    @Bean AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception { return config.getAuthenticationManager(); }
    @Bean HttpSessionCsrfTokenRepository csrfTokenRepository() {
        var repository = new HttpSessionCsrfTokenRepository(); repository.setHeaderName("X-CSRF-TOKEN"); return repository;
    }

    @Bean SecurityFilterChain securityFilterChain(HttpSecurity http, SessionValidityService validity, HttpSessionCsrfTokenRepository csrfRepo,
            Clock clock, ObjectMapper objectMapper, Environment environment) throws Exception {
        var csrfHandler = new CsrfTokenRequestAttributeHandler();
        boolean secureCookie = Boolean.parseBoolean(environment.getProperty("server.servlet.session.cookie.secure", "false"));
        http.csrf(csrf -> csrf.csrfTokenRepository(csrfRepo).csrfTokenRequestHandler(csrfHandler)
                .ignoringRequestMatchers(exact("POST", "/api/public/bookings"), exact("POST", "/api/public/lookups")))
            .formLogin(form -> form.disable()).httpBasic(basic -> basic.disable()).logout(logout -> logout.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED).sessionFixation(fix -> fix.changeSessionId()))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, ex) -> writeError(res, 401, "UNAUTHENTICATED", "Cần đăng nhập để tiếp tục."))
                .accessDeniedHandler((req, res, ex) -> writeError(res, 403,
                    ex instanceof org.springframework.security.web.csrf.CsrfException ? "CSRF_INVALID" : "FORBIDDEN",
                    ex instanceof org.springframework.security.web.csrf.CsrfException ? "Yêu cầu bảo mật không hợp lệ. Vui lòng tải lại trang." : "Không có quyền thực hiện thao tác.")))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/auth/csrf", "/api/auth/login", "/api/auth/logout").permitAll()
                .requestMatchers("/api/auth/me").authenticated()
                .requestMatchers("/api/public/**").permitAll()
                .requestMatchers("/error").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/staff/**").hasAnyRole("ADMIN", "STAFF")
                .anyRequest().denyAll())
            .addFilterAfter(new SessionValidityFilter(validity, secureCookie), AnonymousAuthenticationFilter.class);
        Set<String> trusted = Arrays.stream(environment.getProperty("garage.public.trusted-proxies", "").split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).collect(java.util.stream.Collectors.toUnmodifiableSet());
        http.addFilterAfter(new PublicBookingRateLimitFilter(trusted, clock, objectMapper), CsrfFilter.class);
        return http.build();
    }

    private static void writeError(jakarta.servlet.http.HttpServletResponse response, int status, String code, String message) throws java.io.IOException {
        response.setStatus(status); response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
    private static RequestMatcher exact(String method, String path) {
        return request -> method.equals(request.getMethod())
                && path.equals(request.getRequestURI().substring(request.getContextPath().length()));
    }
}

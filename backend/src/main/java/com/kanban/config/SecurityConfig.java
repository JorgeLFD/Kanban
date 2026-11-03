package com.kanban.config;

import com.kanban.auth.service.KanbanUserDetailsService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Configuracion central de Spring Security.
 *
 * Decisiones:
 * - Sesiones de servidor (no JWT): la cookie JSESSIONID identifica la sesion.
 *   HttpOnly=true: JavaScript no puede leerla (proteccion XSS).
 *   Secure=true en produccion: solo se envia por HTTPS.
 * - CSRF habilitado: protege contra ataques Cross-Site Request Forgery.
 *   Usamos CookieCsrfTokenRepository con cookie XSRF-TOKEN legible por JS
 *   para que Angular pueda leerla y enviarla como cabecera X-XSRF-TOKEN.
 * - Punto de entrada 401: en lugar de redirigir al login (comportamiento
 *   por defecto para navegadores), devolvemos 401 JSON para peticiones API.
 * - BCrypt con strength 12: balance entre seguridad y rendimiento.
 *   Strength 10 es el minimo aceptable; 12 es la recomendacion actual.
 * - @EnableMethodSecurity: permite usar @PreAuthorize en controladores
 *   para proteccion a nivel de metodo (util para endpoints de ADMIN).
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final KanbanUserDetailsService userDetailsService;

    public SecurityConfig(KanbanUserDetailsService userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    /**
     * Encoder de contrasenas.
     * BCrypt con strength 12: cada hash incluye su propio salt aleatorio;
     * dos usuarios con la misma contrasena tendran hashes diferentes.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /**
     * AuthenticationManager explicito, necesario para que AuthController
     * pueda invocar la autenticacion programaticamente en el endpoint de login.
     */
    @Bean
    public AuthenticationManager authenticationManager() {
        // En Spring Security 6+, DaoAuthenticationProvider recibe UserDetailsService
        // en el constructor. El PasswordEncoder se configura aparte.
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return new ProviderManager(provider);
    }

    /**
     * Cadena de filtros de seguridad principal.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        // --- CSRF ---
        // CookieCsrfTokenRepository escribe la cookie XSRF-TOKEN (legible por JS).
        // Angular HttpClient la lee automaticamente y la envia como X-XSRF-TOKEN.
        // CsrfTokenRequestAttributeHandler es el handler moderno de Spring Security 6+.
        CookieCsrfTokenRepository csrfRepo = CookieCsrfTokenRepository.withHttpOnlyFalse();
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();

        http
            // CSRF
            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfRepo)
                .csrfTokenRequestHandler(csrfHandler)
            )

            // Autorizacion de endpoints
            .authorizeHttpRequests(auth -> auth
                // Actuator health: publico (necesario para Docker healthcheck y monitoring)
                .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                // Login: publico (es el punto de entrada)
                .requestMatchers("/api/auth/login").permitAll()
                // Todo lo demas requiere autenticacion
                .anyRequest().authenticated()
            )

            // Punto de entrada: devolver 401 en lugar de redirigir a /login
            // Esto es correcto para una API REST consumida por Angular
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
            )

            // Gestion de sesion
            .sessionManagement(session -> session
                // IF_REQUIRED: Spring crea sesion cuando es necesario (tras login exitoso)
                .sessionCreationPolicy(
                    org.springframework.security.config.http.SessionCreationPolicy.IF_REQUIRED)
            )

            // Cookie de sesion: configuracion de seguridad
            .sessionManagement(session -> session
                .sessionFixation().migrateSession() // regenera el ID de sesion tras login
            );

        return http.build();
    }
}

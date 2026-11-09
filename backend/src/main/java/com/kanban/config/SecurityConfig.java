package com.kanban.config;

import com.kanban.auth.service.KanbanUserDetailsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.DeferredCsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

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
     * Registro de sesiones activas.
     * Permite a UserService invalidar las sesiones de un usuario cuando
     * su cuenta es desactivada.
     *
     * SessionRegistryImpl mantiene el registro en memoria. Es suficiente
     * para un monolito con una sola instancia. Si en el futuro se despliegan
     * multiples instancias, habra que sustituirlo por una implementacion
     * distribuida (Spring Session + Redis, por ejemplo).
     *
     * Para que el registro se actualice automaticamente, Spring Security
     * necesita que la gestion de sesiones use maximumSessions() con este
     * SessionRegistry, o que se registre HttpSessionEventPublisher en el
     * contenedor de servlets.
     */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /**
     * Cadena de filtros de seguridad principal.
     *
     * CSRF — configuracion SPA oficial (Spring Security 7.x):
     * .csrf(csrf -> csrf.spa()) configura:
     *   - CookieCsrfTokenRepository: escribe la cookie XSRF-TOKEN con HttpOnly=false
     *     para que Angular pueda leerla y enviarla como cabecera X-XSRF-TOKEN.
     *   - Handler hibrido (SpaCsrfTokenRequestHandler): aplica proteccion BREACH (XOR)
     *     para atributos de peticion, pero acepta el token sin enmascarar cuando
     *     llega como cabecera HTTP (caso de Angular). Compatible con Angular HttpClient.
     *
     * CsrfCookieFilter (filtro adicional):
     *   .spa() NO escribe la cookie proactivamente en todas las respuestas.
     *   Solo la escribe cuando el token es accedido durante el procesamiento.
     *   Para SPAs necesitamos que la cookie este disponible desde la primera
     *   peticion (incluyendo el GET /api/auth/me inicial que devuelve 401).
     *   Este filtro fuerza la carga del token en cada peticion, lo que provoca
     *   que CookieCsrfTokenRepository escriba la cookie en la respuesta.
     *   Es el patron recomendado en la documentacion oficial de Spring Security
     *   para integraciones SPA.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        // Repositorio compartido entre la configuracion CSRF y el filtro.
        // Usar la misma instancia garantiza que el filtro accede al mismo
        // repositorio que gestiona los tokens en la cadena de seguridad.
        var csrfRepo = org.springframework.security.web.csrf.CookieCsrfTokenRepository.withHttpOnlyFalse();

        http
            // CSRF: configuracion oficial SPA (Spring Security 7.0+, Spring Security 7.1.2 aqui).
            //
            // .spa() configura internamente SpaCsrfTokenRequestHandler, que es un handler
            // hibrido:
            //   - Para atributos de request (formularios HTML): aplica XOR al token
            //     (proteccion BREACH: evita que el token en el HTML permita ataques de
            //     compresion como BREACH aunque la respuesta viaje comprimida).
            //   - Para la cabecera X-XSRF-TOKEN (caso Angular): acepta el token sin
            //     enmascarar, que es exactamente el valor que Angular lee de la cookie.
            //
            // .csrfTokenRepository(csrfRepo) anula el repositorio que .spa() crea
            // internamente por la instancia compartida. Necesario para que CsrfCookieFilter
            // acceda al mismo repositorio que gestiona los tokens en la cadena de seguridad.
            .csrf(csrf -> csrf
                .spa()
                .csrfTokenRepository(csrfRepo)
            )

            // Escribe proactivamente la cookie XSRF-TOKEN en cada respuesta.
            // Necesario para que Angular disponga del token desde la primera peticion.
            .addFilterAfter(new CsrfCookieFilter(csrfRepo), CsrfFilter.class)

            // Autorizacion de endpoints
            .authorizeHttpRequests(auth -> auth
                // Actuator health: publico (necesario para Docker healthcheck y monitoring)
                .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                // Login: publico (es el punto de entrada)
                .requestMatchers("/api/auth/login").permitAll()
                // Establecer contrasena con token de invitacion: publico
                // El usuario todavia no esta autenticado cuando accede por primera vez
                .requestMatchers("/api/users/set-password").permitAll()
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
                .sessionFixation().migrateSession() // regenera el ID de sesion tras login
            );

        return http.build();
    }

    /**
     * Filtro que fuerza la escritura de la cookie XSRF-TOKEN en cada peticion.
     *
     * Por que es necesario:
     *   CookieCsrfTokenRepository usa carga diferida (DeferredCsrfToken): la cookie
     *   solo se escribe cuando el token es accedido durante el procesamiento de la
     *   peticion. En respuestas 401 (usuario no autenticado) el token no se accede
     *   —el AuthenticationEntryPoint devuelve directamente— y la cookie no se escribe.
     *   Angular necesita la cookie XSRF-TOKEN desde la primera peticion
     *   (el GET /api/auth/me inicial que devuelve 401) para poder incluirla en
     *   la cabecera X-XSRF-TOKEN del siguiente POST de login.
     *
     * Solucion:
     *   El filtro recibe el CookieCsrfTokenRepository por constructor e invoca
     *   loadDeferredToken(request, response).get() directamente sobre el repositorio.
     *   Esto fuerza la generacion y escritura de la cookie en cada respuesta,
     *   independientemente de si el token fue accedido por otros componentes.
     *
     * Por que no es un problema de seguridad:
     *   La cookie XSRF-TOKEN es intencionadamente legible por JS (HttpOnly=false).
     *   La proteccion CSRF funciona porque un sitio externo no puede leer la cookie
     *   gracias a la politica Same-Origin del navegador.
     *
     * Referencia: documentacion oficial Spring Security, seccion SPA + CookieCsrf.
     */
    static final class CsrfCookieFilter extends OncePerRequestFilter {

        private final org.springframework.security.web.csrf.CookieCsrfTokenRepository repository;

        CsrfCookieFilter(org.springframework.security.web.csrf.CookieCsrfTokenRepository repository) {
            this.repository = repository;
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain) throws ServletException, IOException {
            // Carga el token directamente desde el repositorio.
            // Si no existe cookie XSRF-TOKEN, genera un token nuevo y lo escribe
            // en la respuesta. Si ya existe, la carga sin modificarla.
            repository.loadDeferredToken(request, response).get();
            filterChain.doFilter(request, response);
        }
    }
}

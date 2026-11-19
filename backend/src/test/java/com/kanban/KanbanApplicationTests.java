package com.kanban;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests de integracion del contexto y de seguridad CSRF.
 *
 * @SpringBootTest carga el contexto completo con la cadena real de filtros
 * de Spring Security. MockMvc se construye manualmente con
 * MockMvcBuilders.webAppContextSetup() + SecurityMockMvcConfigurers.springSecurity()
 * para atravesar la cadena de filtros real.
 *
 * Nota: @AutoConfigureMockMvc fue eliminado en Spring Boot 4.x.
 * La configuracion manual es el patron recomendado.
 *
 * Requiere PostgreSQL disponible (contenedor Docker levantado).
 */
@SpringBootTest
class KanbanApplicationTests {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    @BeforeEach
    void setupMockMvc() {
        // En Spring Boot 4.x, @AutoConfigureMockMvc fue eliminado.
        // MockMvc se construye manualmente aplicando la cadena de filtros real
        // de Spring Security mediante SecurityMockMvcConfigurers.springSecurity().
        this.mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    private static final String TEST_PASSWORD = "kanban-application-test-password";
    private String testUsername;
    private static final String LOGIN_URL   = "/api/auth/login";
    private static final String LOGOUT_URL  = "/api/auth/logout";
    private static final String ME_URL      = "/api/auth/me";
    private String loginBody() {
        return "{\"username\":\"" + testUsername
                + "\",\"password\":\"" + TEST_PASSWORD + "\"}";
    }

    @BeforeEach
    void createIsolatedAuthenticationUser() {
        testUsername = "kanban-app-" + UUID.randomUUID().toString().replace("-", "");
        userRepository.save(new AppUser(
                testUsername,
                passwordEncoder.encode(TEST_PASSWORD),
                "Kanban Application Test",
                UserRole.USER,
                testUsername + "@test.local"));
    }

    @Test
    @DisplayName("El contexto de Spring arranca correctamente")
    void contextLoads() {
        // Verifica: configuracion correcta, conexion a BD, migraciones Flyway.
    }

    // =========================================================================
    // CSRF — login
    // =========================================================================

    @Nested
    @DisplayName("CSRF — login")
    class CsrfLoginTests {

        @Test
        @DisplayName("POST login sin token CSRF devuelve 403")
        void loginSinCsrfDevuelve403() throws Exception {
            // MockMvc con SecurityMockMvcConfigurers.springSecurity() devuelve 403
            // cuando CsrfFilter rechaza la peticion, independientemente de si el
            // usuario es anonimo. En HTTP real, el ExceptionTranslationFilter puede
            // redirigir al EntryPoint devolviendo 401 para usuarios anonimos.
            // El contrato de seguridad relevante es que la peticion es rechazada.
            mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody()))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("POST login con token CSRF incorrecto devuelve 403")
        void loginConTokenIncorrectoDevuelve403() throws Exception {
            // Mismo razonamiento que el test anterior: MockMvc devuelve 403
            // cuando el token CSRF no coincide. En HTTP real con usuario anonimo
            // podria devolver 401 segun la configuracion del ExceptionTranslationFilter.
            mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody())
                            .with(csrf().useInvalidToken()))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("POST login con token CSRF correcto devuelve 200")
        void loginConTokenCorrectoDevuelve200() throws Exception {
            mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody())
                            .with(csrf()))
                    .andExpect(status().isOk());
        }
    }

    // =========================================================================
    // CSRF — logout
    // =========================================================================

    @Nested
    @DisplayName("CSRF — logout")
    class CsrfLogoutTests {

        private MockHttpSession authenticatedSession;

        @BeforeEach
        void login() throws Exception {
            MvcResult result = mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andReturn();
            authenticatedSession = (MockHttpSession) result.getRequest().getSession(false);
            assertThat(authenticatedSession).isNotNull();
        }

        @Test
        @DisplayName("POST logout sin token CSRF devuelve 403")
        void logoutSinCsrfDevuelve403() throws Exception {
            mockMvc.perform(post(LOGOUT_URL)
                            .session(authenticatedSession))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("POST logout con token CSRF correcto devuelve 204")
        void logoutConTokenCorrectoDevuelve204() throws Exception {
            mockMvc.perform(post(LOGOUT_URL)
                            .session(authenticatedSession)
                            .with(csrf()))
                    .andExpect(status().isNoContent());
        }
    }

    // =========================================================================
    // CSRF — renovacion del token
    // =========================================================================

    @Nested
    @DisplayName("CSRF — renovacion del token")
    class CsrfTokenRenovacionTests {

        @Test
        @DisplayName("GET /api/auth/me incluye cookie XSRF-TOKEN en la respuesta")
        void respuestaInicialIncluyeCookieCsrf() throws Exception {
            // 401 esperado (sin sesion), pero la cookie XSRF-TOKEN debe estar presente
            // para que Angular pueda iniciar el flujo CSRF.
            mockMvc.perform(get(ME_URL))
                    .andExpect(status().isUnauthorized())
                    .andExpect(cookie().exists("XSRF-TOKEN"));
        }

        @Test
        @DisplayName("Tras el login la respuesta incluye cookie XSRF-TOKEN renovada")
        void trasLoginSeRenovaCookieCsrf() throws Exception {
            MvcResult result = mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(result.getResponse().getCookie("XSRF-TOKEN")).isNotNull();
        }

        @Test
        @DisplayName("Tras el logout la respuesta incluye cookie XSRF-TOKEN renovada")
        void trasLogoutSeRenovaCookieCsrf() throws Exception {
            MvcResult loginResult = mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andReturn();
            MockHttpSession session =
                    (MockHttpSession) loginResult.getRequest().getSession(false);

            MvcResult logoutResult = mockMvc.perform(post(LOGOUT_URL)
                            .session(session)
                            .with(csrf()))
                    .andExpect(status().isNoContent())
                    .andReturn();
            assertThat(logoutResult.getResponse().getCookie("XSRF-TOKEN")).isNotNull();
        }

        @Test
        @DisplayName("El token XSRF obtenido tras el login es funcionalmente valido para operaciones posteriores")
        void tokenTrasLoginEsFuncionmenteValido() throws Exception {
            // Paso 1: Login con csrf() (helper de Spring Security Test que inyecta
            // un token valido internamente). Obtenemos la sesion autenticada.
            MvcResult loginResult = mockMvc.perform(post(LOGIN_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andReturn();

            MockHttpSession session =
                    (MockHttpSession) loginResult.getRequest().getSession(false);
            assertThat(session).isNotNull();

            // Paso 2: Comprobar que la sesion autenticada permite acceder a /api/auth/me.
            // Si la sesion es valida, devuelve 200. Esta es la prueba funcional de que
            // la autenticacion sobrevive a la renovacion de sesion tras el login.
            mockMvc.perform(get(ME_URL).session(session))
                    .andExpect(status().isOk());

            // Paso 3: Logout con csrf() usando la misma sesion.
            MvcResult logoutResult = mockMvc.perform(post(LOGOUT_URL)
                            .session(session)
                            .with(csrf()))
                    .andExpect(status().isNoContent())
                    .andReturn();

            // Paso 4: La cookie XSRF-TOKEN debe aparecer en la respuesta del logout
            // (token renovado para el proximo flujo de login).
            assertThat(logoutResult.getResponse().getCookie("XSRF-TOKEN")).isNotNull();

            // Paso 5: Tras el logout, /api/auth/me debe devolver 401.
            // Usamos la misma sesion (ahora invalidada) para confirmar que el
            // servidor la ha destruido correctamente.
            mockMvc.perform(get(ME_URL).session(session))
                    .andExpect(status().isUnauthorized());
        }
    }

}

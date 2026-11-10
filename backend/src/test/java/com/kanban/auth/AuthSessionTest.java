package com.kanban.auth;

import tools.jackson.databind.ObjectMapper;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

/**
 * Pruebas de sesion: /me y /logout.
 * Requiere PostgreSQL corriendo: docker compose up -d
 *
 * En Spring Boot 4, MockMvc no se registra como bean automaticamente con
 * @SpringBootTest. Lo construimos manualmente con MockMvcBuilders.webAppContextSetup()
 * + springSecurity() para que los filtros de seguridad esten activos en los tests.
 */
@SpringBootTest
@Transactional
class AuthSessionTest {

    @Autowired WebApplicationContext wac;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private static final String USERNAME = "testsession";
    private static final String PASSWORD = "contrasena_session_123";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(wac)
                .apply(springSecurity())
                .build();

        AppUser u = new AppUser(
                USERNAME,
                passwordEncoder.encode(PASSWORD),
                "Test Session",
                UserRole.USER,
                USERNAME + "@test.local"
        );
        userRepository.save(u);
    }

    @Test
    void me_sinSesion_devuelve401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void me_conSesionActiva_devuelveUsuario() throws Exception {
        // Login para obtener sesion
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();

        // Reutilizar la sesion en /me
        // MockMvc trabaja con MockHttpSession, que implementa HttpSession
        org.springframework.mock.web.MockHttpSession session =
                (org.springframework.mock.web.MockHttpSession) loginResult.getRequest().getSession();
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(USERNAME))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void logout_sinSesion_devuelve401() throws Exception {
        // Sin sesion activa, Spring Security rechaza la peticion con 401.
        // No hay nada que cerrar: el comportamiento correcto es negar el acceso.
        mockMvc.perform(post("/api/auth/logout")
                        .with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logout_conSesionActiva_devuelve204() throws Exception {
        // Login
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();

        // Logout con la sesion obtenida
        org.springframework.mock.web.MockHttpSession logoutSession =
                (org.springframework.mock.web.MockHttpSession) loginResult.getRequest().getSession();
        mockMvc.perform(post("/api/auth/logout")
                        .with(csrf())
                        .session(logoutSession))
                .andExpect(status().isNoContent());
    }

    @Test
    void passwordHashNoExpuestoEnRespuestaLogin() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void sesionExistente_dejaDeAccederTrasDesactivarUsuario() throws Exception {
        AppUser admin = new AppUser("sessionadmin", passwordEncoder.encode("adminpass"),
                "Session Admin", UserRole.ADMIN, "sessionadmin@test.local");
        userRepository.save(admin);

        MvcResult userLogin = mockMvc.perform(post("/api/auth/login")
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        org.springframework.mock.web.MockHttpSession userSession =
                (org.springframework.mock.web.MockHttpSession) userLogin.getRequest().getSession();

        mockMvc.perform(get("/api/auth/me").session(userSession))
                .andExpect(status().isOk());

        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "sessionadmin", "password", "adminpass"))))
                .andExpect(status().isOk()).andReturn();
        org.springframework.mock.web.MockHttpSession adminSession =
                (org.springframework.mock.web.MockHttpSession) adminLogin.getRequest().getSession();

        AppUser target = userRepository.findByUsername(USERNAME).orElseThrow();
        mockMvc.perform(put("/api/users/" + target.getId() + "/active")
                        .with(csrf()).session(adminSession).param("value", "false"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").session(userSession))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }
}

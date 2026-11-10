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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Pruebas del endpoint POST /api/auth/login.
 * Requiere PostgreSQL corriendo: docker compose up -d
 *
 * En Spring Boot 4, MockMvc no se registra como bean automaticamente con
 * @SpringBootTest. Lo construimos manualmente con MockMvcBuilders.webAppContextSetup()
 * + springSecurity() para que los filtros de seguridad esten activos en los tests.
 */
@SpringBootTest
@Transactional
class AuthLoginTest {

    @Autowired WebApplicationContext wac;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private static final String USERNAME = "testlogin";
    private static final String PASSWORD = "contrasena_test_123";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(wac)
                .apply(springSecurity())
                .build();

        AppUser u = new AppUser(
                USERNAME,
                passwordEncoder.encode(PASSWORD),
                "Test Login",
                UserRole.USER,
                USERNAME + "@test.local"
        );
        userRepository.save(u);
    }

    @Test
    void loginCorrecto_devuelve200YUsuario() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(USERNAME))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void loginConContrasenaIncorrecta_devuelve401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", "mal"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginConUsuarioInexistente_devuelve401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "noexiste", "password", "cualquiera"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginConUsuarioDesactivado_devuelve401() throws Exception {
        userRepository.findByUsername(USERNAME).ifPresent(u -> {
            u.setActive(false);
            userRepository.save(u);
        });
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginSinCsrf_devuelve403() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", USERNAME, "password", PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void loginConCamposVacios_devuelve400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "", "password", ""))))
                .andExpect(status().isBadRequest());
    }
}

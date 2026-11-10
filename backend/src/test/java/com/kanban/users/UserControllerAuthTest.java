package com.kanban.users;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests de integracion para los endpoints de gestion de usuarios.
 * Verifican que la autorizacion (ADMIN vs USER vs anonimo) funciona correctamente.
 * Usan @Transactional para revertir los cambios en BD tras cada test.
 *
 * Nota Spring Boot 4.x: @AutoConfigureMockMvc fue eliminada. MockMvc debe
 * construirse manualmente con MockMvcBuilders.webAppContextSetup() + springSecurity()
 * para que los filtros de seguridad esten activos.
 */
@SpringBootTest
@Transactional
class UserControllerAuthTest {

    @Autowired
    private WebApplicationContext wac;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(wac)
                .apply(springSecurity())
                .build();
    }

    // --- GET /api/users: solo ADMIN ---

    @Test
    @WithMockUser(roles = "ADMIN")
    void listUsers_comAdmin_devuelve200() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    @WithMockUser(roles = "USER")
    void listUsers_comUser_devuelve403() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void listUsers_sinAutenticar_devuelve401() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    // --- POST /api/users: solo ADMIN ---

    @Test
    @WithMockUser(roles = "ADMIN")
    void createUser_comAdmin_creaUsuario() throws Exception {
        String body = "{\"username\":\"testuser01\",\"email\":\"testuser01@test.com\",\"displayName\":\"Test User 01\",\"role\":\"USER\"}";
        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("testuser01"))
                .andExpect(jsonPath("$.email").value("testuser01@test.com"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void createUser_comUser_devuelve403() throws Exception {
        String body = "{\"username\":\"testuser02\",\"email\":\"testuser02@test.com\",\"displayName\":\"Test User 02\",\"role\":\"USER\"}";
        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createUser_sinEmail_devuelve400() throws Exception {
        String body = "{\"username\":\"sinmail\",\"email\":\"\",\"displayName\":\"Sin Mail\",\"role\":\"USER\"}";
        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    // --- PUT /api/users/{id}/active: solo ADMIN ---

    @Test
    @WithMockUser(roles = "USER")
    void setActive_comUser_devuelve403() throws Exception {
        mockMvc.perform(put("/api/users/" + java.util.UUID.randomUUID() + "/active")
                        .with(csrf())
                        .param("value", "false"))
                .andExpect(status().isForbidden());
    }

    // --- POST /api/users/set-password: publico ---

    @Test
    void setPassword_tokenInvalido_devuelve400() throws Exception {
        String body = "{\"username\":\"noexiste\",\"token\":\"tokenFalso\",\"newPassword\":\"Pass123!\"}";
        mockMvc.perform(post("/api/users/set-password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    // --- POST /api/users/me/password: autenticado ---

    @Test
    void changePassword_sinAutenticar_devuelve401() throws Exception {
        String body = "{\"currentPassword\":\"vieja\",\"newPassword\":\"nueva456\"}";
        mockMvc.perform(post("/api/users/me/password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());
    }
}
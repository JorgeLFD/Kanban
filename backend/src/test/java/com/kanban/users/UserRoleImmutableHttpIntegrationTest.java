package com.kanban.users;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-004: el rol de una cuenta se elige al crearla y no cambia nunca. Sin transacción envolvente: cada petición
 * confirma su cambio y el rol se lee directamente de la base, no de la caché de Hibernate.
 */
@SpringBootTest
class UserRoleImmutableHttpIntegrationTest {
    @Autowired WebApplicationContext wac;
    @Autowired UserRepository userRepository;
    @Autowired JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private final List<UUID> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();
    }

    @AfterEach
    void cleanUp() {
        created.forEach(userRepository::deleteById);
    }

    @Test
    void unUsuarioNoPasaAAdministradorAunqueSeEnvieElRol() throws Exception {
        AppUser target = create("rol-user", UserRole.USER);

        edit(target, "ADMIN", "Nombre Cambiado");

        assertThat(roleInDatabase(target)).isEqualTo("USER");
        assertThat(jdbc.queryForObject("select display_name from app_user where id = ?", String.class, target.getId()))
                .isEqualTo("Nombre Cambiado");
    }

    @Test
    void unAdministradorNoPasaAUsuarioAunqueSeEnvieElRol() throws Exception {
        AppUser target = create("rol-admin", UserRole.ADMIN);

        edit(target, "USER", "Admin Cambiado");

        assertThat(roleInDatabase(target)).isEqualTo("ADMIN");
    }

    @Test
    void editarSinRolFuncionaYLoDejaIgual() throws Exception {
        AppUser target = create("rol-sin", UserRole.USER);
        String body = "{\"email\":\"" + target.getEmail() + "\",\"displayName\":\"Sin Rol\"}";

        mockMvc.perform(put("/api/users/" + target.getId()).with(csrf()).with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.displayName").value("Sin Rol"));

        assertThat(roleInDatabase(target)).isEqualTo("USER");
    }

    private void edit(AppUser target, String role, String displayName) throws Exception {
        String body = "{\"email\":\"" + target.getEmail() + "\",\"displayName\":\"" + displayName
                + "\",\"role\":\"" + role + "\"}";
        mockMvc.perform(put("/api/users/" + target.getId()).with(csrf()).with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value(target.getRole().name()));
    }

    private AppUser create(String prefix, UserRole role) {
        String username = prefix + "-" + System.nanoTime();
        AppUser user = userRepository.saveAndFlush(
                AppUser.newUser(username, username + "@test.com", "Nombre " + prefix, role));
        created.add(user.getId());
        return user;
    }

    private String roleInDatabase(AppUser user) {
        return jdbc.queryForObject("select role from app_user where id = ?", String.class, user.getId());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return user("rol-test-admin").roles("ADMIN");
    }
}

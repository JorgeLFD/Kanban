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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * «Mi cuenta» (docs/mi-cuenta-especificacion.md, criterios 2 a 6, 9, 11, 13 y 14). Sin transacción envolvente: cada
 * petición confirma su cambio, los datos se leen de la base con JDBC y las sesiones salen de logins reales, para que
 * pasen por el {@code SessionRegistry} y por {@code ActiveUserFilter} como en la aplicación.
 */
@SpringBootTest
class MyAccountHttpIntegrationTest {
    private static final String PASSWORD = "contrasena-inicial-1";
    private static final String NEW_PASSWORD = "contrasena-nueva-22";

    @Autowired WebApplicationContext wac;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private final String s = UUID.randomUUID().toString().substring(0, 8);
    private AppUser ana;
    private AppUser luis;
    private AppUser admin;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();
        ana = create("ma-ana-" + s, "Ana", UserRole.USER);
        luis = create("ma-luis-" + s, "Luis", UserRole.USER);
        admin = create("ma-admin-" + s, "Admin", UserRole.ADMIN);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from app_user where username like ?", "ma-%-" + s);
    }

    // ------------------------------------------------------------------ nombre visible (criterios 5, 6, 11)

    @Test
    void cambiaSuNombreVisibleYSeVeEnMe() throws Exception {
        MockHttpSession session = login(ana);

        putJson("/api/users/me", "{\"displayName\":\"  Ana María  \"}", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Ana María"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        assertThat(displayName(ana)).isEqualTo("Ana María");
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.displayName").value("Ana María"));
    }

    @Test
    void elAdministradorTambienCambiaSuNombre() throws Exception {
        putJson("/api/users/me", "{\"displayName\":\"Admin Nuevo\"}", login(admin))
                .andExpect(status().isOk());

        assertThat(displayName(admin)).isEqualTo("Admin Nuevo");
    }

    @Test
    void unNombreVacioSoloEspaciosOLargoNoSeAcepta() throws Exception {
        MockHttpSession session = login(ana);

        for (String body : new String[] {
                "{\"displayName\":\"\"}", "{\"displayName\":\"   \"}", "{}",
                "{\"displayName\":\"" + "x".repeat(101) + "\"}"}) {
            putJson("/api/users/me", body, session)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(displayName(ana)).isEqualTo("Ana");

        putJson("/api/users/me", "{\"displayName\":\"" + "x".repeat(100) + "\"}", session)
                .andExpect(status().isOk());
    }

    @Test
    void soloCambiaLaCuentaDeLaSesionAunqueElCuerpoNombreAOtro() throws Exception {
        String body = "{\"id\":\"" + luis.getId() + "\",\"username\":\"" + luis.getUsername()
                + "\",\"role\":\"ADMIN\",\"email\":\"otro@test.local\",\"displayName\":\"Cambiado\"}";

        putJson("/api/users/me", body, login(ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(ana.getUsername()))
                .andExpect(jsonPath("$.role").value("USER"));

        assertThat(displayName(ana)).isEqualTo("Cambiado");
        assertThat(displayName(luis)).isEqualTo("Luis");
        assertThat(jdbc.queryForObject("select email from app_user where id = ?", String.class, ana.getId()))
                .isEqualTo(ana.getEmail());
    }

    @Test
    void sinSesionNoSeTocaNada() throws Exception {
        mockMvc.perform(put("/api/users/me").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Nadie\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/users/me/preferences").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"showMoveArrows\":true}"))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ opciones (criterios 7, 9, 14)

    @Test
    void laOpcionDeFlechasEmpiezaApagadaTambienEnUnaCuentaAnterior() throws Exception {
        // Una cuenta insertada sin mencionar la columna, como las que ya existían antes de V11.
        String username = "ma-vieja-" + s;
        jdbc.update("""
                insert into app_user(id, username, password_hash, email, display_name, role, active, created_at,
                    updated_at)
                values (?, ?, ?, ?, 'Vieja', 'USER', true, now(), now())
                """, UUID.randomUUID(), username, passwordEncoder.encode(PASSWORD), username + "@test.local");

        mockMvc.perform(get("/api/auth/me").session(login(username)))
                .andExpect(jsonPath("$.preferences.showMoveArrows").value(false));
        mockMvc.perform(get("/api/auth/me").session(login(ana)))
                .andExpect(jsonPath("$.preferences.showMoveArrows").value(false));
    }

    @Test
    void encenderYApagarLaOpcionSeGuardaYSigueEnOtroInicioDeSesion() throws Exception {
        putJson("/api/users/me/preferences", "{\"showMoveArrows\":true}", login(ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferences.showMoveArrows").value(true));

        assertThat(showMoveArrows(ana)).isTrue();
        MockHttpSession otroNavegador = login(ana);
        mockMvc.perform(get("/api/auth/me").session(otroNavegador))
                .andExpect(jsonPath("$.preferences.showMoveArrows").value(true));
        assertThat(showMoveArrows(luis)).isFalse();

        putJson("/api/users/me/preferences", "{\"showMoveArrows\":false}", otroNavegador)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferences.showMoveArrows").value(false));
        assertThat(showMoveArrows(ana)).isFalse();
    }

    @Test
    void laOpcionEsObligatoria() throws Exception {
        MockHttpSession session = login(ana);
        for (String body : new String[] {"{}", "{\"showMoveArrows\":null}"}) {
            putJson("/api/users/me/preferences", body, session)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    void elAdministradorNoTieneLaOpcionDeFlechas() throws Exception {
        putJson("/api/users/me/preferences", "{\"showMoveArrows\":true}", login(admin))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));

        assertThat(showMoveArrows(admin)).isFalse();
    }

    // ------------------------------------------------------------------ contraseña (criterios 2, 3, 4, 13)

    @Test
    void cambiarLaContrasenaCierraLasDemasSesionesYConservaLaActual() throws Exception {
        MockHttpSession actual = login(ana);
        MockHttpSession otroNavegador = login(ana);
        MockHttpSession otroUsuario = login(luis);

        changePassword(actual, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me").session(actual)).andExpect(status().isOk());
        mockMvc.perform(get("/api/boards").session(otroNavegador))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        mockMvc.perform(get("/api/auth/me").session(otroNavegador)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").session(otroUsuario)).andExpect(status().isOk());
    }

    @Test
    void despuesSeEntraConLaNuevaYNoConLaAntigua() throws Exception {
        changePassword(login(ana), PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        loginWith(ana.getUsername(), PASSWORD).andExpect(status().isUnauthorized());
        loginWith(ana.getUsername(), NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void conLaActualMalNoCambiaNadaNiCierraSesiones() throws Exception {
        MockHttpSession actual = login(ana);
        MockHttpSession otroNavegador = login(ana);
        String hash = passwordHash(ana);

        changePassword(actual, "no-es-la-actual", NEW_PASSWORD)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("WRONG_CURRENT_PASSWORD"));

        assertThat(passwordHash(ana)).isEqualTo(hash);
        mockMvc.perform(get("/api/auth/me").session(otroNavegador)).andExpect(status().isOk());
    }

    @Test
    void unaContrasenaNuevaCortaNoSeAcepta() throws Exception {
        String hash = passwordHash(ana);

        changePassword(login(ana), PASSWORD, "1234567")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(passwordHash(ana)).isEqualTo(hash);
    }

    @Test
    void elAdministradorTambienCambiaSuContrasena() throws Exception {
        MockHttpSession otra = login(admin);

        changePassword(login(admin), PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/users").session(otra)).andExpect(status().isUnauthorized());
        loginWith(admin.getUsername(), NEW_PASSWORD).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ ayudantes

    private AppUser create(String username, String displayName, UserRole role) {
        return users.save(new AppUser(username, passwordEncoder.encode(PASSWORD), displayName, role,
                username + "@test.local"));
    }

    private MockHttpSession login(AppUser user) throws Exception {
        return login(user.getUsername());
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession) loginWith(username, PASSWORD).andExpect(status().isOk())
                .andReturn().getRequest().getSession();
    }

    private ResultActions loginWith(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }

    private ResultActions changePassword(MockHttpSession session, String current, String next) throws Exception {
        return mockMvc.perform(post("/api/users/me/password").with(csrf()).session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    private ResultActions putJson(String url, String body, MockHttpSession session) throws Exception {
        return mockMvc.perform(put(url).with(csrf()).session(session)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String displayName(AppUser user) {
        return jdbc.queryForObject("select display_name from app_user where id = ?", String.class, user.getId());
    }

    private boolean showMoveArrows(AppUser user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select show_move_arrows from app_user where id = ?",
                Boolean.class, user.getId()));
    }

    private String passwordHash(AppUser user) {
        return jdbc.queryForObject("select password_hash from app_user where id = ?", String.class, user.getId());
    }
}

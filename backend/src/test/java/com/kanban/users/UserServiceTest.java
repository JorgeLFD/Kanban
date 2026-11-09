package com.kanban.users;

import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.dto.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import com.kanban.users.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios del UserService.
 * Usan Mockito para aislar la logica del servicio de la BD.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private SessionRegistry sessionRegistry;

    private PasswordEncoder passwordEncoder;
    private UserService userService;

    @BeforeEach
    void setUp() {
        // Usamos BCrypt real para que matches() funcione correctamente
        passwordEncoder = new BCryptPasswordEncoder(4); // strength 4: mas rapido en tests
        userService = new UserService(userRepository, passwordEncoder, sessionRegistry);
    }

    // -------------------------------------------------------------------------
    // listAll
    // -------------------------------------------------------------------------

    @Test
    void listAll_devuelveTodosLosUsuarios() {
        AppUser u1 = usuario("alice", "alice@test.com", UserRole.USER);
        AppUser u2 = usuario("bob", "bob@test.com", UserRole.ADMIN);
        when(userRepository.findAll()).thenReturn(List.of(u1, u2));

        List<UserAdminResponse> result = userService.listAll();

        assertThat(result).hasSize(2);
        assertThat(result).extracting(UserAdminResponse::username)
                .containsExactly("alice", "bob");
    }

    // -------------------------------------------------------------------------
    // createUser
    // -------------------------------------------------------------------------

    @Test
    void createUser_creaCorrectamente() {
        CreateUserRequest req = new CreateUserRequest("carol", "carol@test.com", "Carol", UserRole.USER);
        when(userRepository.existsByUsername("carol")).thenReturn(false);
        when(userRepository.existsByEmail("carol@test.com")).thenReturn(false);
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        UserAdminResponse result = userService.createUser(req);

        assertThat(result.username()).isEqualTo("carol");
        assertThat(result.email()).isEqualTo("carol@test.com");
        assertThat(result.role()).isEqualTo(UserRole.USER);
        verify(userRepository).save(any(AppUser.class));
    }

    @Test
    void createUser_rechazaUsernameRepetido() {
        CreateUserRequest req = new CreateUserRequest("alice", "otro@test.com", "Alice", UserRole.USER);
        when(userRepository.existsByUsername("alice")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(req))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS));
        verify(userRepository, never()).save(any());
    }

    @Test
    void createUser_rechazaEmailRepetido() {
        CreateUserRequest req = new CreateUserRequest("nuevo", "duplicado@test.com", "Nuevo", UserRole.USER);
        when(userRepository.existsByUsername("nuevo")).thenReturn(false);
        when(userRepository.existsByEmail("duplicado@test.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(req))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS));
    }

    // -------------------------------------------------------------------------
    // setActive
    // -------------------------------------------------------------------------

    @Test
    void setActive_desactivaUsuarioNormal() {
        UUID id = UUID.randomUUID();
        AppUser user = usuario("dave", "dave@test.com", UserRole.USER);
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
        when(sessionRegistry.getAllPrincipals()).thenReturn(List.of());

        UserAdminResponse result = userService.setActive(id, false, "admin");

        assertThat(result.active()).isFalse();
    }

    @Test
    void setActive_impideDesactivarUltimoAdmin() {
        UUID id = UUID.randomUUID();
        AppUser admin = usuario("admin", "admin@test.com", UserRole.ADMIN);
        when(userRepository.findById(id)).thenReturn(Optional.of(admin));
        when(userRepository.countActiveAdmins()).thenReturn(1L);

        assertThatThrownBy(() -> userService.setActive(id, false, "admin"))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.LAST_ACTIVE_ADMIN));
    }

    @Test
    void setActive_impideQueAdminSeDesactiveASiMismo() {
        UUID id = UUID.randomUUID();
        AppUser admin = usuario("admin", "admin@test.com", UserRole.ADMIN);
        when(userRepository.findById(id)).thenReturn(Optional.of(admin));
        // 2 admins activos: no se bloquea por ultimo admin, sino por auto-desactivacion
        when(userRepository.countActiveAdmins()).thenReturn(2L);

        assertThatThrownBy(() -> userService.setActive(id, false, "admin"))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.SELF_DEACTIVATION));
    }

    // -------------------------------------------------------------------------
    // updateUser
    // -------------------------------------------------------------------------

    @Test
    void updateUser_impideRebajarUltimoAdmin() {
        UUID id = UUID.randomUUID();
        AppUser admin = usuario("admin", "admin@test.com", UserRole.ADMIN);
        when(userRepository.findById(id)).thenReturn(Optional.of(admin));
        when(userRepository.existsByEmailAndIdNot(anyString(), any())).thenReturn(false);
        when(userRepository.countActiveAdmins()).thenReturn(1L);

        UpdateUserRequest req = new UpdateUserRequest("admin@test.com", "Admin", UserRole.USER);

        assertThatThrownBy(() -> userService.updateUser(id, req))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.LAST_ACTIVE_ADMIN));
    }

    // -------------------------------------------------------------------------
    // changePassword
    // -------------------------------------------------------------------------

    @Test
    void changePassword_cambiaCorrectamente() {
        AppUser user = usuario("eve", "eve@test.com", UserRole.USER);
        String oldHash = passwordEncoder.encode("vieja123");
        user.setPasswordHash(oldHash);
        when(userRepository.findByUsername("eve")).thenReturn(Optional.of(user));

        ChangePasswordRequest req = new ChangePasswordRequest("vieja123", "nueva456");
        userService.changePassword("eve", req);

        assertThat(passwordEncoder.matches("nueva456", user.getPasswordHash())).isTrue();
    }

    @Test
    void changePassword_rechazaContrasenaActualIncorrecta() {
        AppUser user = usuario("frank", "frank@test.com", UserRole.USER);
        user.setPasswordHash(passwordEncoder.encode("correcta"));
        when(userRepository.findByUsername("frank")).thenReturn(Optional.of(user));

        ChangePasswordRequest req = new ChangePasswordRequest("incorrecta", "nueva456");

        assertThatThrownBy(() -> userService.changePassword("frank", req))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.WRONG_CURRENT_PASSWORD));
    }

    // -------------------------------------------------------------------------
    // generateInvitationToken / setPasswordWithToken
    // -------------------------------------------------------------------------

    @Test
    void generateInvitationToken_generaTokenYHashea() {
        UUID id = UUID.randomUUID();
        AppUser user = usuario("grace", "grace@test.com", UserRole.USER);
        when(userRepository.findById(id)).thenReturn(Optional.of(user));

        InvitationTokenResponse resp = userService.generateInvitationToken(id);

        assertThat(resp.token()).isNotBlank();
        assertThat(resp.username()).isEqualTo("grace");
        // El token en la respuesta coincide con el hash almacenado en la entidad
        assertThat(passwordEncoder.matches(resp.token(), user.getInvitationTokenHash())).isTrue();
        assertThat(user.getInvitationTokenExpiresAt()).isNotNull();
    }

    @Test
    void setPasswordWithToken_estableceContrasenaYBorraToken() {
        AppUser user = usuario("henry", "henry@test.com", UserRole.USER);
        String token = "tokenSeguro123456";
        user.setInvitationTokenHash(passwordEncoder.encode(token));
        user.setInvitationTokenExpiresAt(java.time.Instant.now().plusSeconds(3600));
        when(userRepository.findByUsername("henry")).thenReturn(Optional.of(user));

        SetPasswordRequest req = new SetPasswordRequest("henry", token, "NuevaPass1!");
        userService.setPasswordWithToken(req);

        assertThat(passwordEncoder.matches("NuevaPass1!", user.getPasswordHash())).isTrue();
        assertThat(user.getInvitationTokenHash()).isNull();
        assertThat(user.getInvitationTokenExpiresAt()).isNull();
        assertThat(user.isActive()).isTrue();
    }

    @Test
    void setPasswordWithToken_rechazaTokenCaducado() {
        AppUser user = usuario("ivan", "ivan@test.com", UserRole.USER);
        String token = "tokenCaducado";
        user.setInvitationTokenHash(passwordEncoder.encode(token));
        user.setInvitationTokenExpiresAt(java.time.Instant.now().minusSeconds(1)); // ya expiro
        when(userRepository.findByUsername("ivan")).thenReturn(Optional.of(user));

        SetPasswordRequest req = new SetPasswordRequest("ivan", token, "NuevaPass1!");

        assertThatThrownBy(() -> userService.setPasswordWithToken(req))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.INVITATION_TOKEN_EXPIRED));
    }

    @Test
    void setPasswordWithToken_rechazaTokenIncorrecto() {
        AppUser user = usuario("julia", "julia@test.com", UserRole.USER);
        user.setInvitationTokenHash(passwordEncoder.encode("tokenReal"));
        user.setInvitationTokenExpiresAt(java.time.Instant.now().plusSeconds(3600));
        when(userRepository.findByUsername("julia")).thenReturn(Optional.of(user));

        SetPasswordRequest req = new SetPasswordRequest("julia", "tokenFalso", "NuevaPass1!");

        assertThatThrownBy(() -> userService.setPasswordWithToken(req))
                .isInstanceOf(KanbanException.class)
                .satisfies(ex -> assertThat(((KanbanException) ex).getCode())
                        .isEqualTo(ErrorCode.INVITATION_TOKEN_INVALID));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private AppUser usuario(String username, String email, UserRole role) {
        AppUser u = new AppUser(username, email, username + " Display", role);
        return u;
    }
}
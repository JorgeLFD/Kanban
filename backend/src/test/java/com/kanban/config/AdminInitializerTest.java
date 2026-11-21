package com.kanban.config;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminInitializerTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;

    @Test
    void creaAdministradorConEmailExplicito() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("hashed");

        new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", "admin@example.com", "Administrador")
                .run(new DefaultApplicationArguments());

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(captor.capture());
        AppUser saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("admin");
        assertThat(saved.getEmail()).isEqualTo("admin@example.com");
        assertThat(saved.getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getRole()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    void faltaEmail_fallaConMensajeClaro() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);

        AdminInitializer initializer = new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", "", "Administrador");
        DefaultApplicationArguments arguments = new DefaultApplicationArguments();
        assertThatThrownBy(() -> initializer.run(arguments))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");

        verify(userRepository, never()).save(any());
    }

    @Test
    void emailInvalido_fallaConMensajeClaro() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);

        AdminInitializer initializer = new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", "no-es-email", "Administrador");
        DefaultApplicationArguments arguments = new DefaultApplicationArguments();
        assertThatThrownBy(() -> initializer.run(arguments))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");

        verify(userRepository, never()).save(any());
    }

    @Test
    void emailValidoEnLimiteDe255Caracteres_seAcepta() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("hashed");
        String email = "a".repeat(64) + "@" + "b".repeat(188) + ".c";

        new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", email, "Administrador")
                .run(new DefaultApplicationArguments());

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo(email);
        assertThat(email).hasSize(255);
    }

    @Test
    void emailConPuntosAdicionalesEnDominio_conservaComportamientoOriginal() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("hashed");

        for (String email : new String[]{"admin@..com", "admin@example..com", "admin@example.."}) {
            new AdminInitializer(userRepository, passwordEncoder,
                    "admin", "secret", email, "Administrador")
                    .run(new DefaultApplicationArguments());
        }

        verify(userRepository, times(3)).save(any(AppUser.class));
    }

    @Test
    void emailDe256Caracteres_seRechaza() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
        String email = "a".repeat(64) + "@" + "b".repeat(188) + ".cc";

        AdminInitializer initializer = new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", email, "Administrador");
        DefaultApplicationArguments arguments = new DefaultApplicationArguments();

        assertThat(email).hasSize(256);
        assertThatThrownBy(() -> initializer.run(arguments))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");
        verify(userRepository, never()).save(any());
    }

    @Test
    void emailConEstructuraInvalida_seRechaza() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);

        for (String email : new String[]{
                "@example.com",
                "admin@.com",
                "admin@example.",
                "admin@@example.com",
                "admin example.com",
                "admin@example.com extra"
        }) {
            AdminInitializer initializer = new AdminInitializer(userRepository, passwordEncoder,
                    "admin", "secret", email, "Administrador");
            DefaultApplicationArguments arguments = new DefaultApplicationArguments();

            assertThatThrownBy(() -> initializer.run(arguments))
                    .as("email=%s", email)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ADMIN_EMAIL");
        }

        verify(userRepository, never()).save(any());
    }

    @Test
    void administradorExistente_noValidaConfiguracionNiSobrescribe() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(true);

        new AdminInitializer(userRepository, passwordEncoder,
                "", "", "", "")
                .run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }
}
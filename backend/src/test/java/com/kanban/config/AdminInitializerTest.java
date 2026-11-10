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

        assertThatThrownBy(() -> new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", "", "Administrador")
                .run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");

        verify(userRepository, never()).save(any());
    }

    @Test
    void emailInvalido_fallaConMensajeClaro() {
        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);

        assertThatThrownBy(() -> new AdminInitializer(userRepository, passwordEncoder,
                "admin", "secret", "no-es-email", "Administrador")
                .run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");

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
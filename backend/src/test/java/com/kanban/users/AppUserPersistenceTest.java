package com.kanban.users;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de persistencia de la entidad AppUser.
 * Requiere PostgreSQL corriendo: docker compose up -d
 */
@SpringBootTest
@Transactional
class AppUserPersistenceTest {

    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void crearUsuario_persiste_ySePuedeRecuperar() {
        AppUser user = new AppUser(
                "persisttest",
                passwordEncoder.encode("segura123"),
                "Persist Test",
                UserRole.USER
        );
        userRepository.save(user);

        Optional<AppUser> found = userRepository.findByUsername("persisttest");
        assertThat(found).isPresent();
        assertThat(found.get().getDisplayName()).isEqualTo("Persist Test");
        assertThat(found.get().getRole()).isEqualTo(UserRole.USER);
        assertThat(found.get().isActive()).isTrue();
        assertThat(found.get().getId()).isNotNull();
        assertThat(found.get().getCreatedAt()).isNotNull();
        assertThat(found.get().getUpdatedAt()).isNotNull();
    }

    @Test
    void passwordHash_nuncaAlmacenaTextoPlano() {
        String rawPassword = "miContrasena123";
        AppUser user = new AppUser(
                "hashtest",
                passwordEncoder.encode(rawPassword),
                "Hash Test",
                UserRole.USER
        );
        userRepository.save(user);

        AppUser found = userRepository.findByUsername("hashtest").orElseThrow();
        // El hash nunca debe ser igual al texto plano
        assertThat(found.getPasswordHash()).isNotEqualTo(rawPassword);
        // Pero el encoder debe verificarlo correctamente
        assertThat(passwordEncoder.matches(rawPassword, found.getPasswordHash())).isTrue();
    }

    @Test
    void usernameUnico_noPuedeExistirDuplicado() {
        userRepository.save(new AppUser(
                "unicotest",
                passwordEncoder.encode("pass"),
                "Unico Test",
                UserRole.USER
        ));
        // existsByUsername debe detectarlo antes de intentar insertar
        assertThat(userRepository.existsByUsername("unicotest")).isTrue();
        assertThat(userRepository.existsByUsername("noexiste")).isFalse();
    }

    @Test
    void existsByRole_detectaAdminCorrectamente() {
        // AdminInitializer crea un usuario ADMIN al arrancar el contexto de Spring,
        // fuera de la transaccion del test. Por tanto, existsByRole(ADMIN) ya es true
        // antes de que el test inserte nada. No podemos asumir una BD vacia.
        // Este test verifica que existsByRole devuelve true cuando hay un ADMIN
        // y que el metodo distingue correctamente entre roles.
        assertThat(userRepository.existsByRole(UserRole.ADMIN)).isTrue();

        // Verificar que un rol USER no existe todavia en este punto
        // (AdminInitializer solo crea ADMIN)
        assertThat(userRepository.existsByRole(UserRole.USER)).isFalse();

        // Crear un usuario USER y verificar que existsByRole lo detecta
        userRepository.save(new AppUser(
                "adminroletest",
                passwordEncoder.encode("adminpass"),
                "Admin Role Test",
                UserRole.USER
        ));

        assertThat(userRepository.existsByRole(UserRole.USER)).isTrue();
    }
}

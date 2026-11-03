package com.kanban.config;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Inicializador del administrador inicial.
 *
 * Se ejecuta una sola vez al arrancar la aplicacion, despues de que
 * Flyway haya aplicado las migraciones y el contexto este listo.
 *
 * Estrategia:
 * - Lee las credenciales del administrador desde variables de entorno.
 * - Si ya existe un usuario ADMIN en la base de datos, no hace nada.
 * - Si no existe ningun ADMIN y las variables de entorno estan definidas,
 *   crea el administrador inicial.
 * - Si no existe ningun ADMIN y las variables no estan definidas,
 *   registra un aviso pero NO falla el arranque.
 * - Nunca imprime la contrasena en los logs.
 * - Nunca sobrescribe un administrador existente.
 *
 * Variables de entorno requeridas (solo en el primer arranque):
 *   ADMIN_USERNAME    — nombre de usuario del primer administrador
 *   ADMIN_PASSWORD    — contrasena del primer administrador
 *   ADMIN_DISPLAY_NAME — nombre visible (opcional; usa ADMIN_USERNAME si no se define)
 *
 * Una vez creado el administrador, estas variables pueden eliminarse
 * del entorno de desarrollo sin afectar al funcionamiento.
 */
@Component
public class AdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean adminExists = userRepository.existsByRole(UserRole.ADMIN);

        if (adminExists) {
            log.info("AdminInitializer: ya existe un administrador. No se realiza ninguna accion.");
            return;
        }

        String username = System.getenv("ADMIN_USERNAME");
        String password = System.getenv("ADMIN_PASSWORD");
        String displayName = System.getenv("ADMIN_DISPLAY_NAME");

        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            log.warn("AdminInitializer: no existe ningun administrador y las variables "
                    + "ADMIN_USERNAME / ADMIN_PASSWORD no estan definidas. "
                    + "Define estas variables de entorno para crear el primer administrador.");
            return;
        }

        if (displayName == null || displayName.isBlank()) {
            displayName = username;
        }

        AppUser admin = new AppUser(
                username,
                passwordEncoder.encode(password),
                displayName,
                UserRole.ADMIN
        );
        userRepository.save(admin);

        // Nunca registramos la contrasena, ni siquiera el hash
        log.info("AdminInitializer: administrador inicial creado con username='{}'", username);
    }
}

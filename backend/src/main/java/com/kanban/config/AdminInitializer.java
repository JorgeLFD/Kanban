package com.kanban.config;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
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
 * - Si no existe ningun ADMIN y falta alguna variable requerida,
 *   falla el arranque con un mensaje claro.
 * - Nunca imprime la contrasena en los logs.
 * - Nunca sobrescribe un administrador existente.
 *
 * Variables de entorno requeridas (solo en el primer arranque):
 *   ADMIN_USERNAME    — nombre de usuario del primer administrador
 *   ADMIN_PASSWORD    — contrasena del primer administrador
 *   ADMIN_EMAIL       — correo electronico del primer administrador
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
    private final String adminUsername;
    private final String adminPassword;
    private final String adminEmail;
    private final String adminDisplayName;

    public AdminInitializer(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${ADMIN_USERNAME:}") String adminUsername,
            @Value("${ADMIN_PASSWORD:}") String adminPassword,
            @Value("${ADMIN_EMAIL:}") String adminEmail,
            @Value("${ADMIN_DISPLAY_NAME:}") String adminDisplayName) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
        this.adminEmail = adminEmail;
        this.adminDisplayName = adminDisplayName;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean adminExists = userRepository.existsByRole(UserRole.ADMIN);

        if (adminExists) {
            log.info("AdminInitializer: ya existe un administrador. No se realiza ninguna accion.");
            return;
        }

        String username = adminUsername;
        String password = adminPassword;
        String email = adminEmail;
        String displayName = adminDisplayName;

        if (username == null || username.isBlank()
                || password == null || password.isBlank()
                || email == null || email.isBlank()) {
            throw new IllegalStateException(
                    "AdminInitializer: no existe ningun administrador. Define "
                    + "ADMIN_USERNAME, ADMIN_PASSWORD y ADMIN_EMAIL para crear el primero.");
        }

        if (!isValidEmail(email)) {
            throw new IllegalStateException(
                    "AdminInitializer: ADMIN_EMAIL no es un correo electronico valido.");
        }

        if (displayName == null || displayName.isBlank()) {
            displayName = username;
        }

        AppUser admin = new AppUser(
                username,
                passwordEncoder.encode(password),
                displayName,
                UserRole.ADMIN,
                email
        );
        userRepository.save(admin);

        // Nunca registramos la contrasena, ni siquiera el hash
        log.info("AdminInitializer: administrador inicial creado con username='{}'", username);
    }

    private static boolean isValidEmail(String email) {
        if (email.length() > 255) {
            return false;
        }

        int atIndex = email.indexOf('@');
        if (atIndex <= 0 || atIndex != email.lastIndexOf('@')) {
            return false;
        }

        int domainStart = atIndex + 1;
        int dotIndex = email.indexOf('.', domainStart + 1);
        if (dotIndex <= domainStart || dotIndex >= email.length() - 1) {
            return false;
        }

        for (int i = 0; i < email.length(); i++) {
            char character = email.charAt(i);
            if (isRegexWhitespace(character)) {
                return false;
            }
        }

        return true;
    }

    private static boolean isRegexWhitespace(char character) {
        return character == ' '
                || character == '\t'
                || character == '\n'
                || character == '\u000B'
                || character == '\f'
                || character == '\r';
    }
}

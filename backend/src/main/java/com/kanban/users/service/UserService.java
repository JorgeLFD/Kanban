package com.kanban.users.service;

import com.kanban.auth.dto.UserResponse;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.dto.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Servicio de gestion global de usuarios.
 *
 * Reglas de negocio:
 * - Unicidad de username y email.
 * - Proteccion del ultimo administrador activo.
 * - El token de invitacion se almacena como hash BCrypt.
 * - Nunca se devuelven passwordHash ni tokens en respuestas.
 */
@Service
@Transactional(readOnly = true)
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final int TOKEN_BYTES = 32;
    private static final long TOKEN_TTL_HOURS = 72;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistry sessionRegistry;

    public UserService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       SessionRegistry sessionRegistry) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionRegistry = sessionRegistry;
    }

    public List<UserAdminResponse> listAll() {
        return userRepository.findAll().stream()
                .map(UserAdminResponse::from)
                .toList();
    }

    public UserAdminResponse findById(UUID id) {
        return UserAdminResponse.from(requireUser(id));
    }

    @Transactional
    public UserAdminResponse createUser(CreateUserRequest req) {
        if (userRepository.existsByUsername(req.username())) {
            throw new KanbanException(ErrorCode.USERNAME_ALREADY_EXISTS, HttpStatus.CONFLICT);
        }
        if (userRepository.existsByEmail(req.email())) {
            throw new KanbanException(ErrorCode.EMAIL_ALREADY_EXISTS, HttpStatus.CONFLICT);
        }
        AppUser user = AppUser.newUser(
                req.username(), req.email(), req.displayName(), req.role());
        userRepository.save(user);
        log.info("Usuario creado: username='{}', role={}", user.getUsername(), user.getRole());
        return UserAdminResponse.from(user);
    }

    @Transactional
    public UserAdminResponse updateUser(UUID id, UpdateUserRequest req) {
        AppUser user = requireUser(id);
        if (userRepository.existsByEmailAndIdNot(req.email(), id)) {
            throw new KanbanException(ErrorCode.EMAIL_ALREADY_EXISTS, HttpStatus.CONFLICT);
        }
        // El rol no se edita: se fija al crear la cuenta (ADR-004).
        user.setEmail(req.email());
        user.setDisplayName(req.displayName());
        return UserAdminResponse.from(user);
    }

    @Transactional
    public UserAdminResponse setActive(UUID id, boolean active, String requestingUsername) {
        AppUser user = requireUser(id);
        if (!active) {
            // La proteccion del ultimo administrador tiene prioridad sobre
            // la proteccion de auto-desactivacion: si un admin intenta
            // desactivarse a si mismo siendo el unico, el mensaje debe
            // indicar el motivo real (unico admin), no el secundario.
            if (user.getRole() == UserRole.ADMIN && userRepository.countActiveAdmins() <= 1) {
                throw new KanbanException(ErrorCode.LAST_ACTIVE_ADMIN, HttpStatus.CONFLICT);
            }
            if (user.getUsername().equals(requestingUsername)) {
                throw new KanbanException(ErrorCode.SELF_DEACTIVATION, HttpStatus.CONFLICT);
            }
        }
        user.setActive(active);
        if (!active) { expireUserSessions(user.getUsername(), null); }
        log.info("Usuario '{}' {}.", user.getUsername(), active ? "activado" : "desactivado");
        return UserAdminResponse.from(user);
    }

    @Transactional
    public InvitationTokenResponse generateInvitationToken(UUID id) {
        AppUser user = requireUser(id);
        String token = generateSecureToken();
        Instant expiresAt = Instant.now().plusSeconds(TOKEN_TTL_HOURS * 3600);
        user.setInvitationTokenHash(passwordEncoder.encode(token));
        user.setInvitationTokenExpiresAt(expiresAt);
        log.info("Token de invitacion generado para usuario '{}'", user.getUsername());
        String expiresAtStr = DateTimeFormatter.ISO_OFFSET_DATE_TIME
                .format(expiresAt.atOffset(ZoneOffset.UTC));
        return new InvitationTokenResponse(user.getUsername(), token, expiresAtStr);
    }

    @Transactional
    public void setPasswordWithToken(SetPasswordRequest req) {
        AppUser user = userRepository.findByUsername(req.username())
                .orElseThrow(() -> new KanbanException(ErrorCode.INVITATION_TOKEN_INVALID, HttpStatus.BAD_REQUEST));
        if (user.getInvitationTokenHash() == null || user.getInvitationTokenExpiresAt() == null) {
            throw new KanbanException(ErrorCode.INVITATION_TOKEN_INVALID, HttpStatus.BAD_REQUEST);
        }
        if (user.getInvitationTokenExpiresAt().isBefore(Instant.now())) {
            throw new KanbanException(ErrorCode.INVITATION_TOKEN_EXPIRED, HttpStatus.BAD_REQUEST);
        }
        if (!passwordEncoder.matches(req.token(), user.getInvitationTokenHash())) {
            throw new KanbanException(ErrorCode.INVITATION_TOKEN_INVALID, HttpStatus.BAD_REQUEST);
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.clearInvitationToken();
        user.setActive(true);
        log.info("Contrasena establecida mediante token para usuario '{}'", user.getUsername());
    }

    /**
     * El propio usuario cambia su contrasena. Si la actual es correcta, se marcan como caducadas sus demas sesiones
     * (otros navegadores y dispositivos) y se conserva {@code currentSessionId}, la de la peticion (especificacion
     * «Mi cuenta», P4). {@code SecurityConfig.ActiveUserFilter} rechaza con 401 la siguiente peticion de una sesion
     * caducada.
     */
    @Transactional
    public void changePassword(String username, String currentSessionId, ChangePasswordRequest req) {
        AppUser user = requireUser(username);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new KanbanException(ErrorCode.WRONG_CURRENT_PASSWORD, HttpStatus.UNPROCESSABLE_ENTITY);
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        expireUserSessions(username, currentSessionId);
        log.info("Contrasena cambiada para usuario '{}'", username);
    }

    /** El propio usuario cambia su nombre visible desde «Mi cuenta». */
    @Transactional
    public UserResponse updateMyAccount(String username, UpdateMyAccountRequest req) {
        AppUser user = requireUser(username);
        user.setDisplayName(req.displayName().strip());
        return UserResponse.from(user);
    }

    /** El propio usuario guarda sus opciones de la interfaz. Solo USER: el ADMIN no mueve tareas (P2). */
    @Transactional
    public UserResponse updatePreferences(String username, UpdatePreferencesRequest req) {
        AppUser user = requireUser(username);
        user.setShowMoveArrows(req.showMoveArrows());
        return UserResponse.from(user);
    }

    private AppUser requireUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new KanbanException(ErrorCode.USER_NOT_FOUND, HttpStatus.NOT_FOUND));
    }

    private AppUser requireUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new KanbanException(ErrorCode.USER_NOT_FOUND, HttpStatus.NOT_FOUND));
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Marca como caducadas las sesiones de {@code username}, salvo {@code keepSessionId} (puede ser null). */
    private void expireUserSessions(String username, String keepSessionId) {
        sessionRegistry.getAllPrincipals().stream()
                .filter(UserDetails.class::isInstance)
                .map(p -> (UserDetails) p)
                .filter(u -> u.getUsername().equals(username))
                .flatMap(u -> sessionRegistry.getAllSessions(u, false).stream())
                .filter(si -> !si.getSessionId().equals(keepSessionId))
                .forEach(SessionInformation::expireNow);
        log.info("Sesiones expiradas para usuario '{}'", username);
    }
}

package com.kanban.users.controller;

import com.kanban.auth.dto.UserResponse;
import com.kanban.users.dto.*;
import com.kanban.users.service.UserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controlador REST para la gestion global de usuarios.
 *
 * Endpoints de administracion (requieren rol ADMIN):
 *   GET    /api/users               — listar todos
 *   GET    /api/users/{id}          — detalle de uno
 *   POST   /api/users               — crear usuario
 *   PUT    /api/users/{id}          — editar datos
 *   PUT    /api/users/{id}/active   — activar/desactivar
 *   POST   /api/users/{id}/invitation-token — generar token
 *
 * Endpoints del propio usuario (requieren autenticacion):
 *   PUT    /api/users/me                     — cambiar el nombre visible («Mi cuenta»)
 *   PUT    /api/users/me/preferences         — opciones de la interfaz (solo USER)
 *   POST   /api/users/me/password            — cambiar contrasena (cierra las demas sesiones)
 *
 * Endpoint publico (sin autenticacion):
 *   POST   /api/users/set-password           — establecer contrasena con token
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserAdminResponse> listAll() {
        return userService.listAll();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserAdminResponse findById(@PathVariable UUID id) {
        return userService.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public UserAdminResponse createUser(@Valid @RequestBody CreateUserRequest request) {
        return userService.createUser(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserAdminResponse updateUser(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request) {
        return userService.updateUser(id, request);
    }

    @PutMapping("/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    public UserAdminResponse setActive(
            @PathVariable UUID id,
            @RequestParam boolean value,
            @AuthenticationPrincipal UserDetails principal) {
        return userService.setActive(id, value, principal.getUsername());
    }

    @PostMapping("/{id}/invitation-token")
    @PreAuthorize("hasRole('ADMIN')")
    public InvitationTokenResponse generateInvitationToken(@PathVariable UUID id) {
        return userService.generateInvitationToken(id);
    }

    /**
     * Establece la contrasena inicial mediante token de invitacion.
     * Publico: el usuario todavia no esta autenticado cuando accede por primera vez.
     */
    @PostMapping("/set-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setPasswordWithToken(@Valid @RequestBody SetPasswordRequest request) {
        userService.setPasswordWithToken(request);
    }

    /**
     * «Mi cuenta»: el propio usuario cambia su nombre visible. El usuario sale siempre de la sesion.
     */
    @PutMapping("/me")
    public UserResponse updateMyAccount(
            @Valid @RequestBody UpdateMyAccountRequest request,
            @AuthenticationPrincipal UserDetails principal) {
        return userService.updateMyAccount(principal.getUsername(), request);
    }

    /**
     * «Mi cuenta»: opciones de la interfaz. Solo USER; el ADMIN no mueve tareas (especificacion P2).
     */
    @PutMapping("/me/preferences")
    @PreAuthorize("hasRole('USER')")
    public UserResponse updatePreferences(
            @Valid @RequestBody UpdatePreferencesRequest request,
            @AuthenticationPrincipal UserDetails principal) {
        return userService.updatePreferences(principal.getUsername(), request);
    }

    /**
     * El propio usuario cambia su contrasena. Requiere autenticacion. Cierra sus demas sesiones y conserva esta.
     */
    @PostMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal UserDetails principal,
            HttpSession session) {
        userService.changePassword(principal.getUsername(), session.getId(), request);
    }
}

package com.kanban.auth.controller;

import com.kanban.auth.dto.LoginRequest;
import com.kanban.auth.dto.UserResponse;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.ErrorResponse;
import com.kanban.shared.exception.GlobalExceptionHandler;
import com.kanban.users.entity.AppUser;
import com.kanban.users.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador REST para autenticacion.
 * POST /api/auth/login  — autentica y crea sesion
 * POST /api/auth/logout — invalida la sesion
 * GET  /api/auth/me     — devuelve el usuario autenticado
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final SessionRegistry sessionRegistry;

    public AuthController(AuthenticationManager authenticationManager,
                          UserRepository userRepository,
                          SessionRegistry sessionRegistry) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.sessionRegistry = sessionRegistry;
    }

    /**
     * POST /api/auth/login
     * 200 OK + UserResponse si las credenciales son correctas.
     * 401 Unauthorized si son incorrectas o el usuario esta desactivado.
     * No revelamos el motivo exacto para evitar enumeracion de usuarios.
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.username(), request.password()));

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            httpRequest.getSession(true);
            httpRequest.changeSessionId();
            new HttpSessionSecurityContextRepository().saveContext(context, httpRequest, httpResponse);
            sessionRegistry.registerNewSession(
                    httpRequest.getSession(false).getId(), authentication.getPrincipal());

            AppUser appUser = userRepository.findByUsername(authentication.getName())
                    .orElseThrow(() -> new IllegalStateException(
                            "Usuario autenticado no encontrado: " + authentication.getName()));
            return ResponseEntity.ok(UserResponse.from(appUser));
        } catch (DisabledException ex) {
            // Las credenciales eran correctas pero la cuenta esta desactivada.
            // Podemos revelar este motivo especifico porque el usuario ya ha
            // demostrado conocer la contrasena correcta.
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ErrorResponse.of(ErrorCode.ACCOUNT_DISABLED,
                            GlobalExceptionHandler.messageFor(ErrorCode.ACCOUNT_DISABLED)));
        } catch (AuthenticationException ex) {
            // Credenciales incorrectas u otro error de autenticacion.
            // Mensaje generico para no revelar si el usuario existe.
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ErrorResponse.of(ErrorCode.INVALID_CREDENTIALS,
                            GlobalExceptionHandler.messageFor(ErrorCode.INVALID_CREDENTIALS)));
        }
    }

    /**
     * POST /api/auth/logout
     * Invalida la sesion del servidor. Devuelve 204 No Content.
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    /**
     * GET /api/auth/me
     * Devuelve los datos del usuario de la sesion activa.
     * 401 automatico de Spring Security si no hay sesion.
     */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserDetails userDetails) {
        AppUser appUser = userRepository.findByUsername(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException(
                        "Usuario autenticado no encontrado: " + userDetails.getUsername()));
        return ResponseEntity.ok(UserResponse.from(appUser));
    }
}

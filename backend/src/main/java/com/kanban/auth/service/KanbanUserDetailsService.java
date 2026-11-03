package com.kanban.auth.service;

import com.kanban.users.entity.AppUser;
import com.kanban.users.repository.UserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Implementacion de UserDetailsService de Spring Security.
 *
 * Spring Security llama a loadUserByUsername() durante el proceso de
 * autenticacion para obtener los datos del usuario desde nuestra BD.
 *
 * Decisiones:
 * - Si el usuario no existe, lanzamos UsernameNotFoundException.
 *   Spring Security convierte esto en un error 401 generico, sin revelar
 *   si el usuario existe o no (evita enumeracion de usuarios).
 * - Si el usuario esta desactivado, devolvemos un UserDetails con
 *   enabled=false. Spring Security rechazara el login con DisabledException.
 * - El rol se convierte a "ROLE_ADMIN" o "ROLE_USER" porque Spring Security
 *   espera el prefijo "ROLE_" para los metodos hasRole().
 * - @Transactional(readOnly=true): operacion de solo lectura, permite
 *   optimizaciones en el pool de conexiones.
 */
@Service
public class KanbanUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public KanbanUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        AppUser appUser = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Usuario no encontrado: " + username));

        // Spring Security usa "ROLE_" + nombre del rol para los checks de autorizacion
        String authority = "ROLE_" + appUser.getRole().name();

        return User.builder()
                .username(appUser.getUsername())
                .password(appUser.getPasswordHash())
                .authorities(List.of(new SimpleGrantedAuthority(authority)))
                .disabled(!appUser.isActive())
                .accountExpired(false)
                .credentialsExpired(false)
                .accountLocked(false)
                .build();
    }
}

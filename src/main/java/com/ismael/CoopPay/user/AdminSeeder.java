package com.ismael.CoopPay.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.ismael.CoopPay.user.domain.User;
import com.ismael.CoopPay.user.domain.UserRepository;
import com.ismael.CoopPay.user.domain.UserRole;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Cria o administrador inicial (user com role ADMIN) a partir de ADMIN_EMAIL / ADMIN_PASSWORD (.env).
 * A senha é hasheada com Argon2. Idempotente: se o e-mail já existe, não faz nada.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminSeeder implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.email:}")
    private String email;

    @Value("${app.admin.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            log.warn("ADMIN_EMAIL/ADMIN_PASSWORD não definidos: administrador inicial não será criado");
            return;
        }
        if (userRepository.existsByEmail(email)) {
            log.info("Administrador inicial já existe, nada a fazer");
            return;
        }
        userRepository.save(new User(null, email, passwordEncoder.encode(password), UserRole.ADMIN));
        log.info("Administrador inicial criado");
    }
}

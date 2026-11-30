package com.ismael.CoopPay.auth;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ismael.CoopPay.associate.domain.Associate;
import com.ismael.CoopPay.associate.domain.AssociateRepository;
import com.ismael.CoopPay.shared.exception.InvalidCredentialsException;
import com.ismael.CoopPay.user.domain.User;
import com.ismael.CoopPay.user.domain.UserRepository;
import com.ismael.CoopPay.user.domain.UserRole;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final AssociateRepository associateRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final MeterRegistry meterRegistry;

    /** Hash descartável: com e-mail inexistente ainda gastamos o mesmo tempo de verificação (evita enumerar e-mails pelo tempo de resposta). */
    private final String dummyHash;

    public AuthService(UserRepository userRepository, AssociateRepository associateRepository,
            PasswordEncoder passwordEncoder, JwtService jwtService, MeterRegistry meterRegistry) {
        this.userRepository = userRepository;
        this.associateRepository = associateRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.meterRegistry = meterRegistry;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public record LoginResult(String accessToken, long expiresIn) {
    }

    @Transactional(readOnly = true)
    public LoginResult login(String email, String password) {
        User user = userRepository.findByEmail(email).orElse(null);
        boolean matches = passwordEncoder.matches(password, user != null ? user.getPasswordHash() : dummyHash);
        if (user == null || !matches) {
            meterRegistry.counter("cooppay.auth.logins", "result", "failure").increment();
            log.warn("Falha de login: credenciais inválidas");
            throw new InvalidCredentialsException();
        }

        UUID associateId = user.getRole() == UserRole.ASSOCIATE
                ? associateRepository.findByUserId(user.getId()).map(Associate::getId).orElse(null)
                : null;

        meterRegistry.counter("cooppay.auth.logins", "result", "success").increment();
        log.info("Login realizado: userId={}, role={}", user.getId(), user.getRole());
        return new LoginResult(jwtService.issue(user, associateId), jwtService.expiresInSeconds());
    }
}

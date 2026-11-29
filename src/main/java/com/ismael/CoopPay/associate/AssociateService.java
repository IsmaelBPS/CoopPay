package com.ismael.CoopPay.associate;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ismael.CoopPay.associate.domain.Associate;
import com.ismael.CoopPay.associate.domain.AssociateRepository;
import com.ismael.CoopPay.associate.domain.AssociateType;
import com.ismael.CoopPay.shared.exception.ResourceConflictException;
import com.ismael.CoopPay.shared.exception.ResourceNotFoundException;
import com.ismael.CoopPay.user.domain.User;
import com.ismael.CoopPay.user.domain.UserRepository;
import com.ismael.CoopPay.user.domain.UserRole;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssociateService {

    private final AssociateRepository associateRepository;
    private final UserRepository userRepository;
    private final MeterRegistry meterRegistry;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public Associate create(String name, String email, String password, AssociateType type) {
        if (userRepository.existsByEmail(email)) {
            throw new ResourceConflictException("Email já cadastrado: " + email);
        }
        User user = userRepository.save(new User(null, email, passwordEncoder.encode(password), UserRole.ASSOCIATE));
        Associate saved = associateRepository.save(new Associate(null, user.getId(), name, email, type));
        meterRegistry.counter("cooppay.associates.operations", "action", "created").increment();
        log.info("Associado criado: associateId={}, type={}", saved.getId(), saved.getType());
        return saved;
    }

    @Transactional(readOnly = true)
    public Associate findById(UUID id) {
        return associateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Associado não encontrado: " + id));
    }

    @Transactional
    public Associate update(UUID id, String name, String email, AssociateType type) {
        Associate associate = findById(id);
        if (!associate.getEmail().equals(email)) {
            if (userRepository.existsByEmail(email)) {
                throw new ResourceConflictException("Email já cadastrado: " + email);
            }
            User user = userRepository.findById(associate.getUserId()).orElseThrow();
            user.setEmail(email);
            userRepository.save(user);
        }
        associate.setName(name);
        associate.setEmail(email);
        associate.setType(type);
        Associate updated = associateRepository.update(associate);
        meterRegistry.counter("cooppay.associates.operations", "action", "updated").increment();
        log.info("Associado atualizado: associateId={}, type={}", updated.getId(), updated.getType());
        return updated;
    }

    @Transactional
    public void delete(UUID id) {
        Associate associate = findById(id);
        associateRepository.delete(associate);
        userRepository.deleteById(associate.getUserId());
        meterRegistry.counter("cooppay.associates.operations", "action", "deleted").increment();
        log.info("Associado removido: associateId={}", id);
    }
}

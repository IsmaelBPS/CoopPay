package com.ismael.CoopPay.auth;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import com.ismael.CoopPay.account.domain.AccountRepository;

import lombok.RequiredArgsConstructor;

/**
 * Regras de "dono do recurso" usadas em @PreAuthorize("@accessPolicy...").
 * ADMIN acessa tudo; ASSOCIATE só o que pertence ao associateId do próprio token.
 */
@Component("accessPolicy")
@RequiredArgsConstructor
public class AccessPolicy {

    private final AccountRepository accountRepository;

    public boolean canAccessAssociate(Authentication authentication, UUID associateId) {
        return isAdmin(authentication) || isOwner(authentication, associateId);
    }

    public boolean canAccessAccount(Authentication authentication, UUID accountId) {
        if (isAdmin(authentication)) {
            return true;
        }
        // Conta inexistente também nega (403), para não revelar quais ids existem.
        return accountRepository.findById(accountId)
                .map(account -> isOwner(authentication, account.getAssociateId()))
                .orElse(false);
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private boolean isOwner(Authentication authentication, UUID associateId) {
        if (authentication == null || associateId == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            return false;
        }
        return associateId.toString().equals(jwt.getClaimAsString(JwtService.ASSOCIATE_ID_CLAIM));
    }
}

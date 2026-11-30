package com.ismael.CoopPay.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.ismael.CoopPay.user.domain.User;

/**
 * Emite o access token. O JWT só é assinado (não criptografado), então leva o mínimo:
 * sub (user id), role, iss, iat/exp e, para associados, associateId.
 */
@Service
public class JwtService {

    public static final String ROLE_CLAIM = "role";
    public static final String ASSOCIATE_ID_CLAIM = "associateId";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration ttl;

    public JwtService(
            JwtEncoder encoder,
            @Value("${app.jwt.issuer:cooppay}") String issuer,
            @Value("${app.jwt.ttl:15m}") Duration ttl) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.ttl = ttl;
    }

    public String issue(User user, UUID associateId) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim(ROLE_CLAIM, user.getRole().name());
        if (associateId != null) {
            claims.claim(ASSOCIATE_ID_CLAIM, associateId.toString());
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    public long expiresInSeconds() {
        return ttl.toSeconds();
    }
}

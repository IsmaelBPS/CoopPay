package com.ismael.CoopPay.shared.config;

import java.io.IOException;
import java.io.InputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

import lombok.extern.slf4j.Slf4j;

/**
 * JWT assinado com RSA (RS256): a chave privada assina no login, a pública valida cada requisição.
 * Chaves em PEM (PKCS#8 / X.509) apontadas por app.jwt.private-key-location / public-key-location.
 * Fora do perfil prod, sem chaves configuradas, gera um par efêmero (tokens morrem a cada restart).
 */
@Slf4j
@Configuration
public class JwtConfig {

    @Bean
    public KeyPair jwtKeyPair(
            @Value("${app.jwt.private-key-location:}") String privateKeyLocation,
            @Value("${app.jwt.public-key-location:}") String publicKeyLocation,
            ResourceLoader resourceLoader,
            Environment environment) throws IOException, NoSuchAlgorithmException {
        if (privateKeyLocation.isBlank() || publicKeyLocation.isBlank()) {
            if (environment.acceptsProfiles(Profiles.of("prod"))) {
                throw new IllegalStateException(
                        "JWT_PRIVATE_KEY_LOCATION e JWT_PUBLIC_KEY_LOCATION são obrigatórios no perfil prod");
            }
            log.warn("Chaves JWT não configuradas: gerando par RSA efêmero (tokens deixam de valer ao reiniciar)");
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        }

        RSAPrivateKey privateKey;
        try (InputStream in = resourceLoader.getResource(privateKeyLocation).getInputStream()) {
            privateKey = RsaKeyConverters.pkcs8().convert(in);
        }
        RSAPublicKey publicKey;
        try (InputStream in = resourceLoader.getResource(publicKeyLocation).getInputStream()) {
            publicKey = RsaKeyConverters.x509().convert(in);
        }
        return new KeyPair(publicKey, privateKey);
    }

    @Bean
    public JwtEncoder jwtEncoder(KeyPair jwtKeyPair) {
        RSAKey jwk = new RSAKey.Builder((RSAPublicKey) jwtKeyPair.getPublic())
                .privateKey(jwtKeyPair.getPrivate())
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
    }

    @Bean
    public JwtDecoder jwtDecoder(KeyPair jwtKeyPair, @Value("${app.jwt.issuer:cooppay}") String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) jwtKeyPair.getPublic()).build();
        OAuth2TokenValidator<Jwt> validator = JwtValidators.createDefaultWithIssuer(issuer);
        decoder.setJwtValidator(validator);
        return decoder;
    }
}

package com.ismael.CoopPay.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.ismael.CoopPay.TestcontainersConfiguration;
import com.ismael.CoopPay.account.AccountService;
import com.ismael.CoopPay.account.domain.Account;
import com.ismael.CoopPay.account.infrastructure.persistence.AccountJPARepository;
import com.ismael.CoopPay.associate.AssociateService;
import com.ismael.CoopPay.associate.domain.Associate;
import com.ismael.CoopPay.associate.domain.AssociateType;
import com.ismael.CoopPay.associate.infrastructure.persistence.AssociateJPARepository;
import com.ismael.CoopPay.user.domain.User;
import com.ismael.CoopPay.user.domain.UserRepository;
import com.ismael.CoopPay.user.domain.UserRole;
import com.ismael.CoopPay.user.infrastructure.persistence.UserJPARepository;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthIntegrationTest {

    private static final String PASSWORD = "secret123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Autowired
    private AssociateService associateService;
    @Autowired
    private AccountService accountService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtDecoder jwtDecoder;
    @Autowired
    private AccountJPARepository accountJpa;
    @Autowired
    private AssociateJPARepository associateJpa;
    @Autowired
    private UserJPARepository userJpa;

    @Value("${app.routes.api-base}")
    private String apiBase;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE ledger_entries, idempotency_keys, accounts");
        accountJpa.deleteAll();
        associateJpa.deleteAll();
        userJpa.deleteAll();
    }

    private String loginBody(String email, String password) {
        return "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}";
    }

    private String login(String email, String password) throws Exception {
        String response = mockMvc.perform(post(apiBase + "/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(response, "$.accessToken");
    }

    private Associate newAssociate(String email) {
        return associateService.create("Assoc", email, PASSWORD, AssociateType.INDIVIDUAL);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void login_shouldIssueRs256Token_withSubRoleIssuerAndAssociateId() throws Exception {
        Associate associate = newAssociate("maria@cooppay.com");

        String response = mockMvc.perform(post(apiBase + "/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody("maria@cooppay.com", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(response, "$.accessToken");

        Jwt jwt = jwtDecoder.decode(token);
        assertThat(jwt.getHeaders().get("alg")).isEqualTo("RS256");
        assertThat(jwt.getSubject()).isEqualTo(associate.getUserId().toString());
        assertThat(jwt.<String>getClaim("iss")).isEqualTo("cooppay");
        assertThat(jwt.<String>getClaim("role")).isEqualTo("ASSOCIATE");
        assertThat(jwt.<String>getClaim("associateId")).isEqualTo(associate.getId().toString());
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
        assertThat(jwt.getClaims()).doesNotContainKeys("email", "password", "passwordHash");

        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertThat(payload).doesNotContain("maria@cooppay.com");
    }

    @Test
    void login_shouldIssueAdminTokenWithoutAssociateId() throws Exception {
        userRepository.save(new User(null, "admin@cooppay.com", passwordEncoder.encode(PASSWORD), UserRole.ADMIN));

        Jwt jwt = jwtDecoder.decode(login("admin@cooppay.com", PASSWORD));

        assertThat(jwt.<String>getClaim("role")).isEqualTo("ADMIN");
        assertThat(jwt.getClaims()).doesNotContainKey("associateId");
    }

    @Test
    void login_shouldReturn401WithSameBody_forWrongPasswordAndUnknownEmail() throws Exception {
        newAssociate("maria@cooppay.com");

        String wrongPassword = mockMvc.perform(post(apiBase + "/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody("maria@cooppay.com", "wrong-pass")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Credenciais inválidas"))
                .andReturn().getResponse().getContentAsString();
        String unknownEmail = mockMvc.perform(post(apiBase + "/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody("ghost@cooppay.com", PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Credenciais inválidas"))
                .andReturn().getResponse().getContentAsString();

        assertThat(com.jayway.jsonpath.JsonPath.<String>read(wrongPassword, "$.detail"))
                .isEqualTo(com.jayway.jsonpath.JsonPath.<String>read(unknownEmail, "$.detail"));
    }

    @Test
    void login_shouldReturn400_whenPayloadIsBlank() throws Exception {
        mockMvc.perform(post(apiBase + "/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody("", "")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void protectedRoute_shouldReturn401ProblemJson_withoutTokenOrWithInvalidToken() throws Exception {
        UUID anyId = UUID.randomUUID();

        mockMvc.perform(get(apiBase + "/accounts/{id}", anyId))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get(apiBase + "/accounts/{id}", anyId).header("Authorization", bearer("not-a-jwt")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedRoute_shouldReturn401_forExpiredToken() throws Exception {
        Associate associate = newAssociate("maria@cooppay.com");
        Account account = accountService.open(associate.getId());
        String expired = sign(keyPair(), Instant.now().minusSeconds(3600), Instant.now().minusSeconds(1800),
                associate.getUserId(), "ASSOCIATE", associate.getId(), true);

        mockMvc.perform(get(apiBase + "/accounts/{id}", account.getId()).header("Authorization", bearer(expired)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedRoute_shouldReturn401_forTokenSignedWithAnotherKey() throws Exception {
        Associate associate = newAssociate("maria@cooppay.com");
        Account account = accountService.open(associate.getId());
        String forged = sign(keyPair(), Instant.now(), Instant.now().plusSeconds(600),
                associate.getUserId(), "ADMIN", null, true);

        mockMvc.perform(get(apiBase + "/accounts/{id}", account.getId()).header("Authorization", bearer(forged)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void associate_shouldAccessOwnAccount_butNotOthersNorAdminRoutes() throws Exception {
        Associate maria = newAssociate("maria@cooppay.com");
        Associate joao = newAssociate("joao@cooppay.com");
        Account mariaAccount = accountService.open(maria.getId());
        Account joaoAccount = accountService.open(joao.getId());
        String token = bearer(login("maria@cooppay.com", PASSWORD));

        mockMvc.perform(get(apiBase + "/accounts/{id}", mariaAccount.getId()).header("Authorization", token))
                .andExpect(status().isOk());
        mockMvc.perform(get(apiBase + "/accounts/{id}/balance", mariaAccount.getId()).header("Authorization", token))
                .andExpect(status().isOk());
        mockMvc.perform(get(apiBase + "/ledger/accounts/{id}", mariaAccount.getId()).header("Authorization", token))
                .andExpect(status().isOk());
        mockMvc.perform(get(apiBase + "/associates/{id}", maria.getId()).header("Authorization", token))
                .andExpect(status().isOk());

        mockMvc.perform(get(apiBase + "/accounts/{id}", joaoAccount.getId()).header("Authorization", token))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(post(apiBase + "/accounts/{id}/deposit", joaoAccount.getId()).header("Authorization", token)
                        .header("Idempotency-Key", "k-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\": 10}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(apiBase + "/ledger/accounts/{id}", joaoAccount.getId()).header("Authorization", token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(apiBase + "/associates/{id}", joao.getId()).header("Authorization", token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(apiBase + "/associates").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"email\":\"x@cooppay.com\",\"password\":\"secret123\",\"type\":\"INDIVIDUAL\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(apiBase + "/accounts").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"associateId\": \"" + maria.getId() + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(apiBase + "/ledger/{id}", UUID.randomUUID()).header("Authorization", token))
                .andExpect(status().isForbidden());
    }

    @Test
    void associate_shouldGet403_forUnknownAccount_notRevealingExistence() throws Exception {
        newAssociate("maria@cooppay.com");
        String token = bearer(login("maria@cooppay.com", PASSWORD));

        mockMvc.perform(get(apiBase + "/accounts/{id}", UUID.randomUUID()).header("Authorization", token))
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_shouldAccessAnyAccount_andAdminRoutes() throws Exception {
        userRepository.save(new User(null, "admin@cooppay.com", passwordEncoder.encode(PASSWORD), UserRole.ADMIN));
        Associate maria = newAssociate("maria@cooppay.com");
        Account account = accountService.open(maria.getId());
        String token = bearer(login("admin@cooppay.com", PASSWORD));

        mockMvc.perform(get(apiBase + "/accounts/{id}", account.getId()).header("Authorization", token))
                .andExpect(status().isOk());
        mockMvc.perform(get(apiBase + "/associates/{id}", maria.getId()).header("Authorization", token))
                .andExpect(status().isOk());
        mockMvc.perform(get(apiBase + "/accounts/{id}", UUID.randomUUID()).header("Authorization", token))
                .andExpect(status().isNotFound());
    }

    private KeyPair keyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private String sign(KeyPair keyPair, Instant issuedAt, Instant expiresAt, UUID userId, String role,
            UUID associateId, boolean withIssuer) {
        RSAKey jwk = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate()).build();
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .subject(userId.toString()).issuedAt(issuedAt).expiresAt(expiresAt).claim("role", role);
        if (withIssuer) {
            claims.issuer("cooppay");
        }
        if (associateId != null) {
            claims.claim("associateId", associateId.toString());
        }
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build())).getTokenValue();
    }
}

package com.ismael.CoopPay.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.ismael.CoopPay.user.domain.User;
import com.ismael.CoopPay.user.domain.UserRepository;
import com.ismael.CoopPay.user.domain.UserRole;

@ExtendWith(MockitoExtension.class)
class AdminSeederTest {

    @Mock
    private UserRepository repository;

    private final PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    private AdminSeeder seeder(String email, String password) {
        AdminSeeder seeder = new AdminSeeder(repository, encoder);
        ReflectionTestUtils.setField(seeder, "email", email);
        ReflectionTestUtils.setField(seeder, "password", password);
        return seeder;
    }

    @Test
    void createsAdminWithArgon2HashedPassword() {
        when(repository.existsByEmail("admin@coop.com")).thenReturn(false);

        seeder("admin@coop.com", "s3nha").run(null);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(captor.getValue().getPasswordHash()).startsWith("$argon2id$");
        assertThat(encoder.matches("s3nha", captor.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void skipsWhenAdminAlreadyExists() {
        when(repository.existsByEmail("admin@coop.com")).thenReturn(true);

        seeder("admin@coop.com", "s3nha").run(null);

        verify(repository, never()).save(any());
    }

    @Test
    void skipsWhenCredentialsNotConfigured() {
        seeder("", "").run(null);

        verify(repository, never()).save(any());
    }
}

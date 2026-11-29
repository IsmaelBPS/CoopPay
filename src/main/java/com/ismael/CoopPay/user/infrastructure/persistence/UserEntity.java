package com.ismael.CoopPay.user.infrastructure.persistence;

import java.util.UUID;

import com.ismael.CoopPay.user.domain.User;
import com.ismael.CoopPay.user.domain.UserRole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    public static UserEntity fromDomain(User user) {
        return new UserEntity(user.getId(), user.getEmail(), user.getPasswordHash(), user.getRole());
    }

    public User toDomain() {
        return new User(id, email, passwordHash, role);
    }
}

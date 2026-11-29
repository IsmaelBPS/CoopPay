package com.ismael.CoopPay.user.domain;

import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class User {
    private UUID id;
    private String email;
    private String passwordHash;
    private UserRole role;
}

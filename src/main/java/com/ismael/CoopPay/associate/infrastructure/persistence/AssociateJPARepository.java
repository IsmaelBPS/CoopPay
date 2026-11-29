package com.ismael.CoopPay.associate.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AssociateJPARepository extends JpaRepository<AssociateEntity, UUID> {
}

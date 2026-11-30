package com.ismael.CoopPay.associate.domain;

import java.util.Optional;
import java.util.UUID;

public interface AssociateRepository {

    Associate save(Associate associate);

    boolean delete(Associate associate);

    Associate update(Associate associate);

    Optional<Associate> findById(UUID id);

    Optional<Associate> findByUserId(UUID userId);
}

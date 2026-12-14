package com.armazemautonomo.player;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PlayerRepository extends JpaRepository<Player, UUID> {

    Optional<Player> findByGoogleSub(String googleSub);

    /** Convidado existente (sem conta Google)? Consulta leve, roda a cada requisição. */
    boolean existsByIdAndGoogleSubIsNull(UUID id);
}

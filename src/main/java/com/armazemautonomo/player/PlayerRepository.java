package com.armazemautonomo.player;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PlayerRepository extends JpaRepository<Player, UUID> {

    Optional<Player> findByGoogleSub(String googleSub);

    /**
     * Apaga convidados antigos (sem conta Google) parados desde {@code cutoff}. As tabelas filhas caem junto
     * pelo {@code on delete cascade}. Devolve quantos.
     */
    @Modifying
    @Query("delete from Player p where p.googleSub is null and coalesce(p.lastSeen, p.createdAt) < :cutoff")
    int deleteGuestsIdleSince(Instant cutoff);
}

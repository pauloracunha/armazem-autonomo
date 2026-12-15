package com.armazemautonomo.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

public interface PlayerSessionRepository extends JpaRepository<PlayerSession, String> {

    /** Apaga as sessões sem uso desde {@code cutoff}; devolve quantas. */
    @Modifying
    @Query("delete from PlayerSession s where s.lastUsedAt < :cutoff")
    int deleteUnusedSince(Instant cutoff);
}

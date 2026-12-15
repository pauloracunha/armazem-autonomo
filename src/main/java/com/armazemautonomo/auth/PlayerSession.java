package com.armazemautonomo.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Sessão de quem entrou com Google. O token só existe no navegador; aqui fica o hash dele. */
@Entity
@Table(name = "player_sessions")
public class PlayerSession {

    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Último uso (com folga de uma hora, para não gravar a cada requisição). */
    @Column(name = "last_used_at", nullable = false)
    private Instant lastUsedAt;

    protected PlayerSession() {
    }

    public PlayerSession(String tokenHash, UUID playerId, Instant createdAt) {
        this.tokenHash = tokenHash;
        this.playerId = playerId;
        this.createdAt = createdAt;
        this.lastUsedAt = createdAt;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public void touch(Instant at) {
        lastUsedAt = at;
    }
}

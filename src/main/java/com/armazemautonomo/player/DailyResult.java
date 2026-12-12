package com.armazemautonomo.player;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Melhor resultado de um jogador no desafio de um dia. */
@Entity
@Table(name = "daily_results")
public class DailyResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "play_day", nullable = false)
    private LocalDate day;

    @Column(nullable = false)
    private long earnings;

    @Column(nullable = false)
    private int ticks;

    @Column(name = "code_size", nullable = false)
    private int codeSize;

    @Column(nullable = false)
    private int delivered;

    @Column(name = "total_orders", nullable = false)
    private int totalOrders;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DailyResult() {
    }

    public DailyResult(UUID playerId, LocalDate day) {
        this.playerId = playerId;
        this.day = day;
    }

    /**
     * Melhor que o guardado: fatura mais; empatado, termina em menos ticks; empatado de novo, com menos código.
     */
    public boolean beatenBy(long earnings, int ticks, int codeSize) {
        if (updatedAt == null) {
            return true;
        }
        if (earnings != this.earnings) {
            return earnings > this.earnings;
        }
        if (ticks != this.ticks) {
            return ticks < this.ticks;
        }
        return codeSize < this.codeSize;
    }

    public void record(long earnings, int ticks, int codeSize, int delivered, int totalOrders, Instant at) {
        this.earnings = earnings;
        this.ticks = ticks;
        this.codeSize = codeSize;
        this.delivered = delivered;
        this.totalOrders = totalOrders;
        this.updatedAt = at;
    }

    public boolean isNew() {
        return updatedAt == null;
    }

    public UUID getPlayerId() { return playerId; }
    public LocalDate getDay() { return day; }
    public long getEarnings() { return earnings; }
    public int getTicks() { return ticks; }
    public int getCodeSize() { return codeSize; }
    public int getDelivered() { return delivered; }
    public int getTotalOrders() { return totalOrders; }
}

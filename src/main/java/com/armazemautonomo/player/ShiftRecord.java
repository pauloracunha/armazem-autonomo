package com.armazemautonomo.player;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/** Histórico: um registro por turno jogado. */
@Entity
@Table(name = "shift_records")
public class ShiftRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id")
    private Player player;

    @Column(nullable = false)
    private int number;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(nullable = false)
    private long earnings;

    @Column(nullable = false)
    private int delivered;

    @Column(name = "on_time", nullable = false)
    private int onTime;

    @Column(name = "total_orders", nullable = false)
    private int totalOrders;

    @Column(nullable = false)
    private int ticks;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "goal_achieved", nullable = false)
    private boolean goalAchieved;

    protected ShiftRecord() {
    }

    public ShiftRecord(Player player, int number, String status, long earnings, int delivered, int onTime,
                       int totalOrders, int ticks, boolean goalAchieved, Instant createdAt) {
        this.goalAchieved = goalAchieved;
        this.player = player;
        this.number = number;
        this.status = status;
        this.earnings = earnings;
        this.delivered = delivered;
        this.onTime = onTime;
        this.totalOrders = totalOrders;
        this.ticks = ticks;
        this.createdAt = createdAt;
    }

    public int getNumber() { return number; }
    public String getStatus() { return status; }
    public long getEarnings() { return earnings; }
    public int getDelivered() { return delivered; }
    public int getOnTime() { return onTime; }
    public int getTotalOrders() { return totalOrders; }
    public int getTicks() { return ticks; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isGoalAchieved() { return goalAchieved; }
}

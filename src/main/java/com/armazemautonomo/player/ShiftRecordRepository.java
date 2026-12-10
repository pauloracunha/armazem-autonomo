package com.armazemautonomo.player;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ShiftRecordRepository extends JpaRepository<ShiftRecord, Long> {

    List<ShiftRecord> findTop10ByPlayerIdOrderByNumberDesc(UUID playerId);

    @org.springframework.data.jpa.repository.Query("select max(s.earnings) from ShiftRecord s where s.player.id = :playerId")
    Long bestEarnings(UUID playerId);

    /** Turno completo (tudo entregue) mais rápido. */
    @org.springframework.data.jpa.repository.Query("select min(s.ticks) from ShiftRecord s where s.player.id = :playerId "
            + "and s.delivered = s.totalOrders and s.status = 'FINISHED'")
    Integer bestTicks(UUID playerId);
}

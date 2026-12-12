package com.armazemautonomo.player;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DailyResultRepository extends JpaRepository<DailyResult, Long> {

    Optional<DailyResult> findByPlayerIdAndDay(UUID playerId, LocalDate day);

    /** Ranking do dia: mais faturamento, depois menos ticks, depois menos código, depois quem chegou antes. */
    List<DailyResult> findTop10ByDayOrderByEarningsDescTicksAscCodeSizeAscUpdatedAtAsc(LocalDate day);

    long countByDay(LocalDate day);

    /** Quantos resultados do dia estão à frente deste (mesmo critério do ranking, sem o desempate por hora). */
    @Query("select count(r) from DailyResult r where r.day = :day and (r.earnings > :earnings "
            + "or (r.earnings = :earnings and r.ticks < :ticks) "
            + "or (r.earnings = :earnings and r.ticks = :ticks and r.codeSize < :codeSize))")
    long countAhead(LocalDate day, long earnings, int ticks, int codeSize);
}

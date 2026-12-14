package com.armazemautonomo.economy;

import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.sim.Scenario;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DailyChallengeTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 11);

    @Test
    void mesmoDiaMesmoDesafio() {
        Scenario a = DailyChallenge.of(DAY).scenario();
        Scenario b = DailyChallenge.of(DAY).scenario();
        assertThat(a.orders()).isEqualTo(b.orders());
        assertThat(a.floor().rows()).isEqualTo(b.floor().rows());
        assertThat(DailyChallenge.of(DAY.plusDays(1)).scenario().orders()).isNotEqualTo(a.orders());
    }

    @Test
    void galpaoIgualParaTodosComQuatroRobosETodosOsModulos() {
        DailyChallenge daily = DailyChallenge.of(DAY);
        WarehouseBuilder.Stats stats = daily.stats();
        assertThat(stats.robots()).isEqualTo(4);
        assertThat(stats.modules()).contains("scanner", "gps", "radar", "inventario", "despacho", "garra-2");
        // as funções dos mutadores compilam todo dia, com ou sem o mutador
        assertThat(stats.modules()).contains("manutencao", "composto");
        assertThat(stats.prestige()).isEqualTo(1.0);
        assertThat(daily.scenario().floor().robotStarts()).hasSize(4);
    }

    @Test
    void osDiasAlternamMutadoresEDiasSemMutador() {
        Set<Optional<Mutator>> seen = new HashSet<>();
        for (int d = 0; d < 120; d++) {
            DailyChallenge daily = DailyChallenge.of(DAY.plusDays(d));
            seen.add(daily.mutator());
            daily.mutator().ifPresent(m -> assertThat(daily.stats().mutators()).containsExactly(m.id()));
        }
        assertThat(seen).hasSize(Mutator.values().length + 1);
    }
}

package com.armazemautonomo.economy;

import com.armazemautonomo.sim.RunResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ProgressionTest {

    private static final Set<String> OWNED = Set.of("galpao-2", "estoque-2", "turno-longo", "cliente-fiel",
            "robo-2", "demanda-alta");

    private static WarehouseBuilder.Holdings holdings(Map<String, Integer> levels, int reputation) {
        return new WarehouseBuilder.Holdings(OWNED, levels, reputation);
    }

    @Test
    void custoDasContinuasCresce15PorCentoPorNivel() {
        Upgrade stock = UpgradeCatalog.find(UpgradeCatalog.STOCK_PLUS).orElseThrow();
        assertThat(stock.repeatable()).isTrue();
        assertThat(stock.costAt(0)).isEqualTo(200);
        assertThat(stock.costAt(1)).isEqualTo(230);
        assertThat(stock.costAt(10)).isEqualTo(Math.round(200 * Math.pow(1.15, 10)));
        assertThat(stock.costAt(100)).isGreaterThan(200_000_000L);
        Upgrade single = UpgradeCatalog.find("galpao-2").orElseThrow();
        assertThat(single.repeatable()).isFalse();
        assertThat(single.costAt(5)).isEqualTo(single.cost());
    }

    @Test
    void niveisMudamOArmazem() {
        WarehouseBuilder.Stats base = WarehouseBuilder.stats(holdings(Map.of(), 1));
        WarehouseBuilder.Stats up = WarehouseBuilder.stats(holdings(Map.of(
                UpgradeCatalog.STOCK_PLUS, 3,
                UpgradeCatalog.DEADLINE_PLUS, 10,
                UpgradeCatalog.DEMAND_PLUS, 25,
                UpgradeCatalog.VALUE_PLUS, 10), 1));
        assertThat(up.stockCapacity()).isEqualTo(base.stockCapacity() + 3);
        assertThat(up.deadlineWindow()).isEqualTo(Math.round(base.deadlineWindow() * 1.2));
        assertThat(up.orders()).isGreaterThan(base.orders());
        assertThat(base.payoutBonusPercent()).isZero();
        assertThat(up.payoutBonusPercent()).isEqualTo(30);
        assertThat(WarehouseBuilder.scenario(holdings(Map.of(UpgradeCatalog.STOCK_PLUS, 3), 1), 1, 1)
                .rules().stockCapacity()).isEqualTo(base.stockCapacity() + 3);
    }

    @Test
    void nivelDoArmazemDaBonus() {
        WarehouseBuilder.Stats level1 = WarehouseBuilder.stats(holdings(Map.of(), 1));
        WarehouseBuilder.Stats level11 = WarehouseBuilder.stats(holdings(Map.of(UpgradeCatalog.VALUE_PLUS, 10), 11));
        assertThat(level11.reputation()).isEqualTo(11);
        assertThat(level11.orders()).isGreaterThan(level1.orders());
        // (1 + 0,3) × (1 + 0,2): os bônus se multiplicam
        assertThat(level11.payoutBonusPercent()).isEqualTo(56);
    }

    @Test
    void reputacaoNaoTemTeto() {
        assertThat(Reputation.level(0)).isEqualTo(1);
        assertThat(Reputation.level(99)).isEqualTo(1);
        assertThat(Reputation.level(100)).isEqualTo(2);
        assertThat(Reputation.toNext(4)).isEqualTo(800);
        assertThat(Reputation.threshold(1)).isZero();
        assertThat(Reputation.threshold(3)).isEqualTo(100 + Reputation.toNext(2));
        for (int level = 1; level < 60; level++) {
            assertThat(Reputation.level(Reputation.threshold(level))).isEqualTo(level);
            assertThat(Reputation.level(Reputation.threshold(level + 1) - 1)).isEqualTo(level);
        }
        assertThat(Reputation.level(Long.MAX_VALUE / 4)).isGreaterThan(1000);
    }

    @Test
    void xpPorEntregaPrazoEExpressa() {
        var express = new RunResult.Event(0, RunResult.EventType.EXPRESS, "caixa", 5);
        var deliver = new RunResult.Event(0, RunResult.EventType.DELIVER, "caixa", 10);
        var frame = new RunResult.Frame(3, List.of(), List.of(), List.of(deliver, express), null);
        var result = new RunResult(RunResult.Status.FINISHED, "", null, 10, 0, 0, 4, 3, 5, 40,
                List.of(frame), List.of());
        // 4 entregas + 3 no prazo + 1 expressa
        assertThat(Reputation.xpOf(result)).isEqualTo(8);
    }
}

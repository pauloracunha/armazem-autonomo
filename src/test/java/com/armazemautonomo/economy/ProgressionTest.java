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
    void prestigioCresceDevagarESemTeto() {
        assertThat(Branch.multiplier(0)).isEqualTo(1.0);
        assertThat(Branch.multiplier(50_000)).isCloseTo(1.2236, org.assertj.core.data.Offset.offset(0.001));
        assertThat(Branch.multiplier(1_000_000)).isCloseTo(2.0, org.assertj.core.data.Offset.offset(0.001));
        // 100 filiais, cada uma faturando o mínimo multiplicado pelo prestígio que já tem
        long banked = 0;
        double previous = 1;
        for (int branch = 1; branch <= 100; branch++) {
            banked += Math.round(Branch.REQUIRED_EARNINGS * Branch.multiplier(banked));
            double now = Branch.multiplier(banked);
            assertThat(now).isGreaterThan(previous);
            previous = now;
        }
        // cresce, mas não explode: raiz do acumulado
        assertThat(previous).isBetween(5.0, 40.0);
        assertThat(Branch.multiplier(Long.MAX_VALUE)).isFinite();
    }

    @Test
    void mutadoresEPrestigioEntramNoPagamento() {
        var plain = WarehouseBuilder.stats(holdings(Map.of(), 1));
        var branch = WarehouseBuilder.stats(new WarehouseBuilder.Holdings(OWNED, Map.of(), 1,
                Set.of(com.armazemautonomo.sim.Mutator.BREAKDOWN, com.armazemautonomo.sim.Mutator.COMPOSITE), 1.5));
        assertThat(branch.mutatorBonusPercent()).isEqualTo(45);
        assertThat(branch.payoutMultiplier()).isCloseTo(plain.payoutMultiplier() * 1.5 * 1.45,
                org.assertj.core.data.Offset.offset(1e-9));
        assertThat(branch.modules()).contains(com.armazemautonomo.sim.Simulation.MAINTENANCE,
                com.armazemautonomo.sim.Simulation.COMPOSITE_ORDERS);
        assertThat(branch.mutators()).containsExactly("quebra", "composto");
        var scenario = WarehouseBuilder.scenario(new WarehouseBuilder.Holdings(OWNED, Map.of(), 1,
                Set.of(com.armazemautonomo.sim.Mutator.COMPOSITE), 1), 7, 3);
        assertThat(scenario.orders()).anyMatch(o -> o.quantity() > 1);
        assertThat(scenario.rules().has(com.armazemautonomo.sim.Mutator.COMPOSITE)).isTrue();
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
    void pedidosDouradosSaoRarosEValemDezVezes() {
        int golden = 0;
        int total = 0;
        for (int shift = 1; shift <= 400; shift++) {
            var scenario = WarehouseBuilder.scenario(OWNED, 7, shift);
            assertThat(scenario.rules().combo()).isTrue();
            for (var order : scenario.orders()) {
                total++;
                if (order.golden()) {
                    golden++;
                    assertThat(order.value() % WarehouseBuilder.GOLDEN_MULTIPLIER).isZero();
                }
            }
        }
        assertThat((double) golden / total).isBetween(0.01, 0.03);
        assertThat(WarehouseBuilder.scenario(OWNED, 7, 9).orders())
                .isEqualTo(WarehouseBuilder.scenario(OWNED, 7, 9).orders());
    }

    private static RunResult result(int delivered, int onTime, int total, int express) {
        var events = java.util.stream.IntStream.range(0, express)
                .mapToObj(i -> new RunResult.Event(0, RunResult.EventType.EXPRESS, "caixa", 5)).toList();
        var frame = new RunResult.Frame(3, List.of(), List.of(), events, null);
        return new RunResult(RunResult.Status.FINISHED, "", null, 10, 0, 0, delivered, onTime, total, 0,
                List.of(frame), List.of());
    }

    @Test
    void notaDoTurno() {
        assertThat(ShiftGrade.of(result(10, 10, 10, 10))).isEqualTo(ShiftGrade.S);
        assertThat(ShiftGrade.of(result(10, 10, 10, 7))).isEqualTo(ShiftGrade.S);
        // quase perfeito, mas faltou um pedido: S exige todos
        assertThat(ShiftGrade.of(result(9, 9, 10, 9))).isEqualTo(ShiftGrade.A);
        assertThat(ShiftGrade.of(result(10, 10, 10, 2))).isEqualTo(ShiftGrade.A);
        assertThat(ShiftGrade.of(result(8, 6, 10, 0))).isEqualTo(ShiftGrade.B);
        assertThat(ShiftGrade.of(result(3, 3, 10, 0))).isEqualTo(ShiftGrade.C);
        assertThat(ShiftGrade.of(result(0, 0, 0, 0))).isEqualTo(ShiftGrade.C);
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

    @Test
    void filialNovaGuardaAsFuncoesJaAprendidas() {
        var player = new com.armazemautonomo.player.Player(java.util.UUID.randomUUID(), "", List.of(),
                java.time.Instant.EPOCH);
        player.buy("garra-2", 0);
        player.buy("gps", 0);
        player.openBranch(Set.of("gps"), Set.of(com.armazemautonomo.sim.Mutator.BREAKDOWN));
        assertThat(player.getUpgrades()).doesNotContain("garra-2");
        player.openBranch(Set.of("gps"), Set.of());

        var stats = WarehouseBuilder.stats(player.holdings());
        assertThat(player.getLearnedModules()).contains("garra-2", "gps", "manutencao");
        // a melhoria some (caçamba de 1), as funções ficam
        assertThat(stats.carry()).isEqualTo(1);
        assertThat(stats.modules()).contains("garra-2", "gps", "manutencao");
        assertThat(stats.mutators()).isEmpty();
    }
}

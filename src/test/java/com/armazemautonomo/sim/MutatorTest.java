package com.armazemautonomo.sim;

import com.armazemautonomo.sim.RunResult.EventType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MutatorTest {

    static Scenario.Rules rules(int stock, int carry, Mutator... mutators) {
        return new Scenario.Rules(null, false, false, stock, stock > 0 ? 3 : 0, carry, 50, 50, false,
                Set.of(mutators), 42);
    }

    static RunResult run(Floor floor, List<Scenario.Order> orders, int ticks, Scenario.Rules rules, String code,
                         String... modules) {
        Set<String> owned = Set.of(modules);
        return SimulationTest.run(new Scenario(floor, orders, ticks, rules), code, owned);
    }

    static final List<Scenario.Order> ONE = List.of(new Scenario.Order("caixa", 0, 400, 10));

    @Test
    void maoUnicaRecusaContramao() {
        // linha 1 é ímpar: só anda para oeste
        RunResult result = run(SimulationTest.corridor(), ONE, 5, rules(0, 1, Mutator.ONE_WAY),
                "print(can_move(east)) print(path_dir(4, 1)) move(east)", "gps");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("false", "south");
        assertThat(result.frames().get(1).events()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(EventType.BUMP);
            assertThat(e.detail()).isEqualTo("contramão");
        });
    }

    @Test
    void maoUnicaAindaChegaPelaLinhaPar() {
        String code = """
                while not (x() == 4 and y() == 1) do move(path_dir(4, 1)) end
                pick()
                while not (x() == 6 and y() == 1) do move(path_dir(6, 1)) end
                drop()
                """;
        RunResult result = run(SimulationTest.corridor(), ONE, 40, rules(0, 1, Mutator.ONE_WAY), code, "gps");
        assertThat(result.delivered()).isEqualTo(1);
        assertThat(result.count(EventType.BUMP)).isZero();
    }

    @Test
    void quebraExigeRepair() {
        String code = """
                while true do
                  if broken() then repair() else
                    move(east)
                    move(west)
                  end
                end
                """;
        RunResult result = run(SimulationTest.corridor(), ONE, 600, rules(0, 1, Mutator.BREAKDOWN), code,
                Simulation.MAINTENANCE);
        long breakdowns = result.count(EventType.BREAKDOWN);
        assertThat(breakdowns).isPositive();
        assertThat(result.count(EventType.REPAIR)).isBetween(3 * breakdowns - 3, 3 * breakdowns);
        // sem repair, o robô fica parado: toda ação depois da pane é recusada
        RunResult stuck = run(SimulationTest.corridor(), ONE, 600, rules(0, 1, Mutator.BREAKDOWN),
                "while true do move(east) move(west) end");
        int firstBreak = stuck.frames().stream().filter(f -> f.events().stream()
                .anyMatch(e -> e.type() == EventType.BREAKDOWN)).findFirst().orElseThrow().tick();
        assertThat(stuck.frames().stream().filter(f -> f.tick() > firstBreak)
                .flatMap(f -> f.events().stream()).map(RunResult.Event::type)).containsOnly(EventType.BROKEN);
    }

    @Test
    void pedidoCompostoPagaNaUltimaUnidade() {
        var orders = List.of(new Scenario.Order("caixa", 0, 400, 20, false, 2));
        String trip = "move(east) move(east) move(east) pick() move(east) move(east) print(order_qty(0)) drop() ";
        String back = "move(west) move(west) ";
        RunResult result = run(SimulationTest.corridor(), orders, 60, rules(0, 1, Mutator.COMPOSITE),
                trip + back + "pick() move(east) move(east) print(order_qty(0)) drop()", Simulation.COMPOSITE_ORDERS);
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("2", "1");
        assertThat(result.count(EventType.PARTIAL)).isEqualTo(1);
        assertThat(result.delivered()).isEqualTo(1);
        assertThat(result.frames().stream().flatMap(f -> f.events().stream())
                .filter(e -> e.type() == EventType.DELIVER)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(20));
    }

    @Test
    void estoqueCompartilhadoEntreEstantesDoMesmoProduto() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "#########",
                "#Ra.a..D#",
                "#.......#",
                "#########"), Map.of('a', "caixa"));
        // 2 estantes de 4: um estoque só, de 4 (metade da soma)
        RunResult result = run(floor, ONE, 10, rules(4, 1, Mutator.SHARED_STOCK),
                "move(east) pick() print(stock(2, 1)) print(stock(4, 1))", "inventario");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("3", "3");
        RunResult separate = run(floor, ONE, 10, rules(4, 1),
                "move(east) pick() print(stock(2, 1)) print(stock(4, 1))", "inventario");
        assertThat(separate.logs()).extracting(RunResult.LogLine::text).containsExactly("3", "4");
    }

    @Test
    void ruidoFazEscorregarSemBater() {
        RunResult result = run(SimulationTest.corridor(), ONE, 400, rules(0, 1, Mutator.NOISE),
                "while true do if y() == 1 then move(south) else move(north) end end");
        long slips = result.count(EventType.SLIP);
        assertThat(slips).isBetween(15L, 70L);
        assertThat(result.count(EventType.BUMP)).isZero();
    }

    @Test
    void bonusDosMutadoresSomam() {
        assertThat(Mutator.bonusOf(Set.of(Mutator.values()))).isEqualTo(95);
        assertThat(Mutator.find("quebra")).contains(Mutator.BREAKDOWN);
    }
}

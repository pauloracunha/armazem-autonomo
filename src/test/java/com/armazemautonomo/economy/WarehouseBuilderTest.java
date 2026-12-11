package com.armazemautonomo.economy;

import com.armazemautonomo.lang.Compiler;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;
import com.armazemautonomo.sim.SimulationLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

public class WarehouseBuilderTest {

    /**
     * Solução de referência para um robô: sobe pela coluna da doca até a linha das estantes, anda pela
     * linha de cima e volta pelo mesmo caminho. Essa rota não tem obstáculos em nenhum galpão.
     */
    public static final String REFERENCE = """
            fn go_up(tx)
              while y() > 1 do move(north) end
              while x() < tx do move(east) end
              while x() > tx do move(west) end
            end
            fn go_dock()
              while x() > dock_x() do move(west) end
              while x() < dock_x() do move(east) end
              while y() < dock_y() do move(south) end
            end
            while true do
              if order_count() == 0 then
                wait()
              else
                let item = order(0)
                go_up(shelf_x(item))
                pick()
                go_dock()
                drop()
              end
            end
            """;

    static Set<String> owned(String csv) {
        return csv.isBlank() ? Set.of() : new HashSet<>(Arrays.asList(csv.split(",")));
    }

    @Test
    void armazemInicial() {
        WarehouseBuilder.Stats stats = WarehouseBuilder.stats(Set.of());
        assertThat(stats.robots()).isEqualTo(1);
        assertThat(stats.items()).containsExactly("caixa");
        assertThat(stats.maxTicks()).isEqualTo(120);
        assertThat(stats.modules()).isEmpty();
        assertThat(WarehouseBuilder.floor(Set.of()).width()).isEqualTo(8);
    }

    @Test
    void melhoriasMudamOArmazem() {
        Set<String> owned = owned("robo-2,robo-3,galpao-2,doca-2,linha-chip,linha-tela,turno-longo,demanda-alta,gps");
        WarehouseBuilder.Stats stats = WarehouseBuilder.stats(owned);
        assertThat(stats.robots()).isEqualTo(3);
        assertThat(stats.docks()).isEqualTo(2);
        assertThat(stats.items()).containsExactly("caixa", "chip", "tela");
        assertThat(stats.maxTicks()).isEqualTo(200);
        // 8 × 1,3 (demanda) × 1,85 (3 robôs, 2 docas, galpão 2) × 200/120 ticks
        assertThat(stats.orders()).isEqualTo(32);
        assertThat(stats.modules()).containsExactly("gps");
        var floor = WarehouseBuilder.floor(owned);
        assertThat(floor.robotStarts()).hasSize(3);
        assertThat(floor.docks()).hasSize(2);
        // 3 vagas principais + 2 estantes extras da ala leste
        assertThat(floor.shelves()).hasSize(5);
        assertThat(stats.shelves()).isEqualTo(5);
    }

    @Test
    void pavilhaoCompletoTemCorredoresDeEstantes() {
        Set<String> owned = owned("galpao-2,galpao-3,estantes-1,estantes-2,linha-chip,linha-tela,linha-bateria,"
                + "doca-2,doca-3");
        var floor = WarehouseBuilder.floor(owned);
        assertThat(floor.shelves()).hasSize(22);
        assertThat(WarehouseBuilder.stats(owned).shelves()).isEqualTo(22);
        assertThat(floor.docks()).hasSize(3);
        // as extras repetem os produtos em rodízio: cada um aparece em vários pontos
        for (String item : List.of("caixa", "chip", "tela", "bateria")) {
            assertThat(floor.shelves().values().stream().filter(item::equals).count()).as(item).isGreaterThanOrEqualTo(5);
        }
        // a vaga principal continua sendo a primeira estante do item (shelf_x não muda)
        assertThat(floor.findShelf("caixa")).contains(new com.armazemautonomo.sim.Position(2, 1));
        assertThat(WarehouseBuilder.floor(owned("galpao-2,galpao-3")).shelves()).hasSize(7);
    }

    @Test
    void melhoriasDeEstoqueCacambaEOperacao() {
        WarehouseBuilder.Stats base = WarehouseBuilder.stats(Set.of());
        assertThat(base.stockCapacity()).isEqualTo(4);
        assertThat(base.restockTicks()).isEqualTo(6);
        assertThat(base.carry()).isEqualTo(1);
        assertThat(base.latePercent()).isEqualTo(50);
        assertThat(base.expressPercent()).isEqualTo(50);
        WarehouseBuilder.Stats full = WarehouseBuilder.stats(
                owned("estoque-2,reposicao,garra-2,garra-3,cliente-fiel,frete-expresso"));
        assertThat(full.stockCapacity()).isEqualTo(8);
        assertThat(full.restockTicks()).isEqualTo(3);
        assertThat(full.carry()).isEqualTo(3);
        assertThat(full.latePercent()).isEqualTo(75);
        assertThat(full.expressPercent()).isEqualTo(100);
        assertThat(full.modules()).containsExactly("garra-2");
        var rules = WarehouseBuilder.scenario(owned("estoque-2,garra-2"), 1, 1).rules();
        assertThat(rules.stockCapacity()).isEqualTo(8);
        assertThat(rules.carryCapacity()).isEqualTo(2);
    }

    @Test
    void todaMelhoriaTemRequisitosValidos() {
        for (Upgrade u : UpgradeCatalog.all()) {
            for (String r : u.requires()) {
                assertThat(UpgradeCatalog.find(r).isPresent() || Curriculum.find(r).isPresent())
                        .as("%s requer %s", u.id(), r).isTrue();
            }
        }
        assertThat(UpgradeCatalog.all()).hasSizeGreaterThanOrEqualTo(26);
    }

    @Test
    void pedidosSaoDeterministicosPorTurno() {
        Scenario a = WarehouseBuilder.scenario(owned("linha-chip"), 42, 3);
        Scenario b = WarehouseBuilder.scenario(owned("linha-chip"), 42, 3);
        Scenario c = WarehouseBuilder.scenario(owned("linha-chip"), 42, 4);
        assertThat(a.orders()).isEqualTo(b.orders()).isNotEqualTo(c.orders());
    }

    @Test
    void contratoPremiumPagaMaisComPrazoMenor() {
        WarehouseBuilder.Stats normal = WarehouseBuilder.stats(owned("scanner"));
        WarehouseBuilder.Stats premium = WarehouseBuilder.stats(owned("scanner,contrato-premium"));
        assertThat(premium.valueMultiplier()).isGreaterThan(normal.valueMultiplier());
        assertThat(premium.deadlineWindow()).isLessThan(normal.deadlineWindow());
        assertThat(WarehouseBuilder.scenario(owned("scanner,contrato-premium"), 1, 1).orders().getFirst().value())
                .isEqualTo(15);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "linha-chip",
            "galpao-2,linha-chip,linha-tela",
            "galpao-2,galpao-3,linha-chip,linha-tela,linha-bateria,turno-longo"})
    void solucaoDeReferenciaLucraEmTodoGalpao(String csv) {
        Set<String> owned = owned(csv);
        for (int shift = 1; shift <= 5; shift++) {
            Scenario scenario = WarehouseBuilder.scenario(owned, 7, shift);
            RunResult result = Simulation.run(scenario, Compiler.compile(REFERENCE, Simulation.natives(Set.of())),
                    SimulationLimits.DEFAULT, Set.of());
            assertThat(result.status()).isEqualTo(RunResult.Status.FINISHED);
            // galpão maior atrai mais pedidos do que um robô só dá conta: a referência precisa ao menos lucrar
            assertThat(result.delivered()).as("turno %d de [%s]", shift, csv).isGreaterThan(result.totalOrders() / 3);
            assertThat(result.earnings()).isPositive();
        }
    }

    /** Casas andáveis com parede dos dois lados (leste e oeste, ou norte e sul): passagem de largura 1. */
    public static List<com.armazemautonomo.sim.Position> narrowPassages(com.armazemautonomo.sim.Floor floor) {
        List<com.armazemautonomo.sim.Position> narrow = new java.util.ArrayList<>();
        for (int y = 0; y < floor.height(); y++) {
            for (int x = 0; x < floor.width(); x++) {
                var p = new com.armazemautonomo.sim.Position(x, y);
                if (!floor.tileAt(p).walkable()) {
                    continue;
                }
                boolean eastWest = wall(floor, x - 1, y) && wall(floor, x + 1, y);
                boolean northSouth = wall(floor, x, y - 1) && wall(floor, x, y + 1);
                if (eastWest || northSouth) {
                    narrow.add(p);
                }
            }
        }
        return narrow;
    }

    private static boolean wall(com.armazemautonomo.sim.Floor floor, int x, int y) {
        return !floor.tileAt(new com.armazemautonomo.sim.Position(x, y)).walkable();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "galpao-2,doca-2,estantes-1", "galpao-2,galpao-3,estantes-1,estantes-2,doca-2,doca-3"})
    void corredoresTemPeloMenosDuasCasasDeLargura(String csv) {
        assertThat(narrowPassages(WarehouseBuilder.floor(owned(csv)))).as("[%s]", csv).isEmpty();
    }
}

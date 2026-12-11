package com.armazemautonomo.economy;

import com.armazemautonomo.lang.Compiler;
import com.armazemautonomo.sim.Direction;
import com.armazemautonomo.sim.Floor;
import com.armazemautonomo.sim.Position;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Simulation;
import com.armazemautonomo.sim.SimulationLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GeneratedWarehouseTest {

    private static final Set<String> PAVILION = Set.of("galpao-2", "galpao-3", "estantes-1", "estantes-2",
            "linha-chip", "linha-tela", "linha-bateria", "robo-2", "robo-3", "robo-4", "doca-2", "doca-3");

    static WarehouseBuilder.Holdings expanded(int expansions, int extraRobots) {
        return new WarehouseBuilder.Holdings(PAVILION,
                Map.of(UpgradeCatalog.WAREHOUSE_PLUS, expansions, UpgradeCatalog.ROBOT_PLUS, extraRobots), 1);
    }

    /** Casas andáveis que não se alcançam a partir do primeiro robô. */
    static Set<Position> unreachable(Floor floor) {
        Set<Position> seen = new HashSet<>();
        ArrayDeque<Position> queue = new ArrayDeque<>();
        Position start = floor.robotStarts().getFirst();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            Position p = queue.poll();
            for (Direction d : Direction.values()) {
                Position next = p.step(d);
                if (floor.tileAt(next).walkable() && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        Set<Position> missing = new HashSet<>();
        for (int y = 0; y < floor.height(); y++) {
            for (int x = 0; x < floor.width(); x++) {
                Position p = new Position(x, y);
                if (floor.tileAt(p).walkable() && !seen.contains(p)) {
                    missing.add(p);
                }
            }
        }
        return missing;
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20})
    void galpaoGeradoEJogavel(int k) {
        var holdings = expanded(k, 2 * k);
        var stats = WarehouseBuilder.stats(holdings);
        Floor floor = WarehouseBuilder.floor(holdings);
        assertThat(stats.sizeLevel()).isEqualTo(3 + k);
        assertThat(floor.width()).isEqualTo(16 + 4 * k);
        assertThat(floor.height()).isEqualTo(10 + 2 * k);
        assertThat(stats.robotSlots()).isEqualTo(4 + 2 * k);
        assertThat(floor.robotStarts()).hasSize(4 + 2 * k);
        assertThat(floor.docks()).hasSize(3 + k);
        assertThat(WarehouseBuilderTest.narrowPassages(floor)).as("nível %d", 3 + k).isEmpty();
        assertThat(unreachable(floor)).as("nível %d", 3 + k).isEmpty();
        // todos os produtos à venda têm estante
        assertThat(Set.copyOf(floor.shelves().values())).containsExactlyInAnyOrder("caixa", "chip", "tela", "bateria");
        assertThat(WarehouseBuilder.scenario(holdings, 7, 1).orders()).isNotEmpty();
    }

    /** Casas alcançáveis a partir de {@code start} respeitando a mão única (ida ou, com reverse, volta). */
    static Set<Position> reach(Floor floor, Position start, boolean reverse) {
        Set<Position> seen = new HashSet<>(Set.of(start));
        ArrayDeque<Position> queue = new ArrayDeque<>(Set.of(start));
        while (!queue.isEmpty()) {
            Position p = queue.poll();
            for (Direction d : Direction.values()) {
                Position next = p.step(d);
                // na volta, o passo next→p precisa ser permitido
                Position from = reverse ? next : p;
                Direction step = reverse ? opposite(d) : d;
                boolean allowed = switch (step) {
                    case EAST -> from.y() % 2 == 0;
                    case WEST -> from.y() % 2 == 1;
                    default -> true;
                };
                if (allowed && floor.tileAt(next).walkable() && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return seen;
    }

    static Direction opposite(Direction d) {
        return switch (d) {
            case NORTH -> Direction.SOUTH;
            case SOUTH -> Direction.NORTH;
            case EAST -> Direction.WEST;
            case WEST -> Direction.EAST;
        };
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 8, 12, 23})
    void maoUnicaNaoIsolaNenhumaCasa(int sizeLevel) {
        Set<String> owned = new HashSet<>(PAVILION);
        if (sizeLevel < 3) {
            owned.remove("galpao-3");
        }
        if (sizeLevel < 2) {
            owned.remove("galpao-2");
        }
        var holdings = new WarehouseBuilder.Holdings(owned,
                Map.of(UpgradeCatalog.WAREHOUSE_PLUS, Math.max(0, sizeLevel - 3)), 1);
        Floor floor = WarehouseBuilder.floor(holdings);
        assertThat(WarehouseBuilder.stats(holdings).sizeLevel()).isEqualTo(sizeLevel);
        Position start = floor.robotStarts().getFirst();
        Set<Position> walkable = new HashSet<>();
        for (int y = 0; y < floor.height(); y++) {
            for (int x = 0; x < floor.width(); x++) {
                if (floor.tileAt(new Position(x, y)).walkable()) {
                    walkable.add(new Position(x, y));
                }
            }
        }
        // ida e volta de/para toda casa: o grafo com mão única continua fortemente conexo
        assertThat(reach(floor, start, false)).as("ida, nível %d", sizeLevel).containsAll(walkable);
        assertThat(reach(floor, start, true)).as("volta, nível %d", sizeLevel).containsAll(walkable);
    }

    @Test
    void cadaExpansaoTemMaisEstantes() {
        int previous = WarehouseBuilder.stats(expanded(0, 0)).shelves();
        for (int k = 1; k <= 10; k++) {
            int shelves = WarehouseBuilder.stats(expanded(k, 0)).shelves();
            assertThat(shelves).isGreaterThan(previous);
            previous = shelves;
        }
    }

    @Test
    void robosExtrasPrecisamDeVaga() {
        assertThat(WarehouseBuilder.stats(expanded(0, 3)).robots()).isEqualTo(4);
        assertThat(WarehouseBuilder.stats(expanded(1, 1)).robots()).isEqualTo(5);
        assertThat(WarehouseBuilder.stats(expanded(1, 9)).robots()).isEqualTo(6);
        // expansão só vale com o pavilhão
        var small = new WarehouseBuilder.Holdings(Set.of("galpao-2"), Map.of(UpgradeCatalog.WAREHOUSE_PLUS, 3), 1);
        assertThat(WarehouseBuilder.stats(small).sizeLevel()).isEqualTo(2);
    }

    @Test
    void precoDaExpansaoCrescePorNivel() {
        Upgrade expansion = UpgradeCatalog.find(UpgradeCatalog.WAREHOUSE_PLUS).orElseThrow();
        assertThat(expansion.costAt(0)).isEqualTo(6000);
        assertThat(expansion.costAt(1)).isEqualTo(10800);
        assertThat(UpgradeCatalog.find(UpgradeCatalog.ROBOT_PLUS).orElseThrow().costAt(2)).isEqualTo(7840);
    }

    @Test
    void frotaGrandeNumGalpaoGrandeRodaRapido() {
        var holdings = expanded(10, 20);
        var stats = WarehouseBuilder.stats(holdings);
        var modules = Set.of("gps", "inventario");
        String code = """
                while true do
                  if order_count() == 0 then wait() else
                    let item = order(robot_id() % order_count())
                    while not (x() == nearest_x(item) and y() == nearest_y(item)) do
                      let d = path_dir(nearest_x(item), nearest_y(item))
                      if can_move(d) then move(d) else wait() end
                    end
                    pick()
                    while not (x() == dock_x() and y() == dock_y()) do
                      let d = path_dir(dock_x(), dock_y())
                      if can_move(d) then move(d) else wait() end
                    end
                    drop()
                  end
                end
                """;
        long start = System.nanoTime();
        RunResult result = Simulation.run(WarehouseBuilder.scenario(holdings, 3, 1),
                com.armazemautonomo.sim.FleetProgram.single(Compiler.compile(code, Simulation.natives(modules)),
                        stats.robots()), SimulationLimits.DEFAULT, modules);
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertThat(stats.robots()).isEqualTo(24);
        assertThat(result.status()).isEqualTo(RunResult.Status.FINISHED);
        assertThat(result.delivered()).isPositive();
        assertThat(millis).as("ms").isLessThan(5000);
    }
}

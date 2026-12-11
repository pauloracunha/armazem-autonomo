package com.armazemautonomo.economy;

import com.armazemautonomo.lang.CompileException;
import com.armazemautonomo.sim.FleetProgram;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;
import com.armazemautonomo.sim.SimulationLimits;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class CurriculumTest {

    static String rep(String line, int n) {
        return (line + "\n").repeat(n);
    }

    static final String C07_BODY = """
            if order(0) == "caixa" then
              %s pick() %s drop() move(east)
            else
              %s pick() %s drop() move(east)
            end
            """.formatted(rep("move(east)", 2), rep("move(west)", 3), rep("move(east)", 4), rep("move(west)", 5));

    static final String IR_C11 = """
            fn ir(tx, ty)
              while y() > ty do move(north) end
              while x() < tx do move(east) end
              while x() > tx do move(west) end
              while y() < ty do move(south) end
            end
            """;

    static final String LOOP_C10 = """
            while true do
              if order_count() == 0 then
                wait()
              else
                let item = order(0)
                %s
              end
            end
            """;

    static final String MEU_PEDIDO = """
            fn meu_pedido(a, b)
              let i = 0
              while i < order_count() do
                if order(i) == a or order(i) == b then return order(i) end
                i = i + 1
              end
              return nil
            end
            """;

    static String atender(String a, String b) {
        return """
                while true do
                  let item = meu_pedido("%s", "%s")
                  if item == nil then
                    wait()
                  else
                    ir(shelf_x(item), shelf_y(item))
                    pick()
                    ir(dock_x(), dock_y())
                    drop()
                  end
                end
                """.formatted(a, b);
    }

    /** Solução de referência de cada contrato: comum + scripts por robô. */
    static Stream<Arguments> solucoes() {
        return Stream.of(
                Arguments.of("c01", "", List.of(rep("move(east)", 4))),
                Arguments.of("c02", "", List.of(rep("move(east)", 2) + "pick()\n" + rep("move(east)", 4))),
                Arguments.of("c03", "", List.of(rep("move(east)", 3) + "pick()\n" + rep("move(east)", 4) + "drop()")),
                Arguments.of("c04", "", List.of(rep("move(east)", 3) + "pick()\n" + rep("move(west)", 6) + "drop()")),
                Arguments.of("c05", "", List.of(rep("move(north)", 2) + rep("move(east)", 2) + "pick()\n"
                        + rep("move(west)", 2) + rep("move(south)", 4) + "drop()")),
                Arguments.of("c06", "", List.of("while true do\n" + rep("move(east)", 3) + "pick()\n"
                        + rep("move(west)", 4) + "drop()\nmove(east)\nend")),
                Arguments.of("c07", "", List.of("while true do\n" + C07_BODY + "end")),
                Arguments.of("c08", "", List.of("while true do\nif order_count() == 0 then\nwait()\nelse\n" + C07_BODY + "end\nend")),
                Arguments.of("c09", "", List.of("""
                        while true do
                          if order_count() == 0 then
                            wait()
                          else
                            let item = order(0)
                            let ida = 6
                            if item == "caixa" then
                              ida = 2
                            elif item == "chip" then
                              ida = 4
                            end
                            let passos = ida
                            while passos > 0 do
                              move(east)
                              passos = passos - 1
                            end
                            pick()
                            passos = ida + 1
                            while passos > 0 do
                              move(west)
                              passos = passos - 1
                            end
                            drop()
                            move(east)
                          end
                        end
                        """)),
                Arguments.of("c10", "", List.of(LOOP_C10.formatted("""
                        while y() > shelf_y(item) do move(north) end
                        while x() < shelf_x(item) do move(east) end
                        pick()
                        while x() > dock_x() do move(west) end
                        while y() < dock_y() do move(south) end
                        drop()"""))),
                Arguments.of("c11", "", List.of(IR_C11 + LOOP_C10.formatted("""
                        ir(shelf_x(item), shelf_y(item))
                        pick()
                        ir(dock_x(), dock_y())
                        drop()"""))),
                Arguments.of("c12", "", List.of("""
                        fn ir(tx, ty)
                          while y() > ty do
                            if can_move(north) then move(north) else move(east) end
                          end
                          while y() < ty do
                            if can_move(south) then move(south) else move(east) end
                          end
                          while x() < tx do move(east) end
                          while x() > tx do move(west) end
                        end
                        """ + LOOP_C10.formatted("""
                        ir(shelf_x(item), shelf_y(item))
                        pick()
                        ir(dock_x(), dock_y())
                        drop()"""))),
                Arguments.of("c13", IR_C11 + MEU_PEDIDO, List.of(atender("caixa", "chip"), atender("tela", "bateria"))),
                Arguments.of("c14", TRANSITO.formatted("""
                        if robot_id() == 0 then
                            wait()
                          elif not move(north) then
                            move(south)
                          end"""), List.of("", "")));
    }

    /** c14: anda na horizontal primeiro; %s decide o que fazer quando move() é bloqueado. */
    static final String TRANSITO = """
            fn passo(d)
              if move(d) then return true end
              %s
              return false
            end
            fn ir(tx, ty)
              while x() != tx or y() != ty do
                if x() < tx then passo(east)
                elif x() > tx then passo(west)
                elif y() < ty then passo(south)
                else passo(north) end
              end
            end
            while true do
              if order_count() == 0 then
                wait()
              else
                ir(shelf_x("caixa"), shelf_y("caixa"))
                pick()
                ir(dock_x(), dock_y())
                drop()
              end
            end
            """;

    @Test
    void semPrioridadeOsRobosTravam() {
        RunResult result = play("c14", TRANSITO.formatted("wait()"), List.of("", ""));
        assertThat(result.delivered()).isLessThan(result.totalOrders());
    }

    /** Solução de referência de um contrato: [comum, robô 0, robô 1...]. */
    public static List<String> solution(String id) {
        Arguments args = solucoes().filter(a -> a.get()[0].equals(id)).findFirst().orElseThrow();
        List<String> all = new java.util.ArrayList<>();
        all.add((String) args.get()[1]);
        @SuppressWarnings("unchecked") List<String> robots = (List<String>) args.get()[2];
        all.addAll(robots);
        return all;
    }

    /** Contratos concluídos antes deste: o jogador sabe exatamente o que foi ensinado até aqui. */
    static Set<String> before(String id) {
        Set<String> done = new HashSet<>();
        for (Contract c : Curriculum.all()) {
            if (c.id().equals(id)) {
                break;
            }
            done.add(c.id());
        }
        return done;
    }

    static RunResult play(String id, String common, List<String> robots) {
        Contract contract = Curriculum.find(id).orElseThrow();
        Set<String> done = before(id);
        Scenario scenario = contract.scenario();
        FleetProgram fleet = FleetProgram.compile(common, robots, scenario.floor().robotStarts().size(),
                Simulation.natives(Set.of(), Curriculum.refusal(done)), Curriculum.vocabulary(done));
        return Simulation.run(scenario, fleet, SimulationLimits.DEFAULT, Set.of());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("solucoes")
    void todoContratoTemSolucaoSoComOQueFoiEnsinado(String id, String common, List<String> robots) {
        RunResult result = play(id, common, robots);
        assertThat(result.status()).as(result.message()).isEqualTo(RunResult.Status.FINISHED);
        assertThat(result.delivered()).as("%s: %s", id, result.message()).isEqualTo(result.totalOrders());
    }

    @Test
    void primeiroContratoSoConheceMoveEEast() {
        assertThatThrownBy(() -> play("c01", "", List.of("move(north)")))
                .isInstanceOf(CompileException.class)
                .hasMessageContaining("'north' ainda não foi ensinado")
                .hasMessageContaining("contrato 5");
        assertThatThrownBy(() -> play("c01", "", List.of("pick()")))
                .hasMessageContaining("'pick' ainda não foi ensinado");
        assertThatThrownBy(() -> play("c01", "", List.of("while true do move(east) end")))
                .hasMessageContaining("'while' ainda não foi ensinado")
                .hasMessageContaining("Repetição");
    }

    @Test
    void codigoDoContratoAnteriorNaoBastaParaEsperarPedidos() {
        RunResult result = play("c08", "", List.of("while true do\n" + C07_BODY + "end"));
        assertThat(result.delivered()).isLessThan(result.totalOrders());
    }

    @Test
    void umRoboSoNaoDaContaDoContratoDeDupla() {
        RunResult result = play("c13", IR_C11 + MEU_PEDIDO, List.of(atender("caixa", "chip").replace("meu_pedido(\"caixa\", \"chip\")", "order(0)")));
        assertThat(result.delivered()).isLessThan(result.totalOrders());
    }

    @Test
    void cadaPalavraEhEnsinadaUmaVez() {
        assertThat(Curriculum.syllabus()).doesNotHaveDuplicates()
                .contains("move", "while", "if", "let", "fn", "robot_id");
        assertThat(Curriculum.learned(Set.of())).containsExactlyInAnyOrder("move", "east");
    }

    @Test
    void arvoreSoExigeContratosQueExistem() {
        for (Upgrade u : UpgradeCatalog.all()) {
            for (String r : u.requires()) {
                assertThat(UpgradeCatalog.find(r).isPresent() || Curriculum.find(r).isPresent()).as(r).isTrue();
            }
        }
    }

    @Test
    void contratoSoComPlantaValida() {
        for (Contract c : Curriculum.all()) {
            Scenario s = c.scenario();
            assertThat(s.orders()).isNotEmpty();
            assertThat(s.floor().robotStarts()).hasSize(c.number() >= 13 ? 2 : 1);
        }
    }

    @Test
    void contratosComVariosRobosTemCorredoresLargos() {
        for (Contract c : Curriculum.all()) {
            var floor = c.scenario().floor();
            if (floor.robotStarts().size() > 1) {
                assertThat(WarehouseBuilderTest.narrowPassages(floor)).as("contrato %d", c.number()).isEmpty();
            }
        }
    }
}

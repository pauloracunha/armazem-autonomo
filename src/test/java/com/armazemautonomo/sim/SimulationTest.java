package com.armazemautonomo.sim;

import com.armazemautonomo.lang.CompileException;
import com.armazemautonomo.lang.Compiler;
import com.armazemautonomo.sim.RunResult.EventType;
import com.armazemautonomo.sim.RunResult.Status;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SimulationTest {

    /** Corredor simples: robô em (1,1), estante de caixa em (4,1), doca em (6,1). */
    static Floor corridor() {
        return FloorPlanParser.parse("t", List.of(
                "########",
                "#R..a.D#",
                "#......#",
                "########"), Map.of('a', "caixa"));
    }

    static Scenario scenario(Floor floor, int maxTicks, Scenario.Order... orders) {
        return new Scenario(floor, List.of(orders), maxTicks);
    }

    static RunResult run(Scenario scenario, String code, Set<String> modules) {
        return Simulation.run(scenario, Compiler.compile(code, Simulation.natives(modules)),
                SimulationLimits.DEFAULT, modules);
    }

    static RunResult run(Scenario scenario, String code) {
        return run(scenario, code, Set.of());
    }

    static final String FETCH_ONE = "move(east) move(east) move(east) pick() move(east) move(east) drop()";

    @Test
    void entregaNoPrazoPagaValorCheio() {
        RunResult result = run(scenario(corridor(), 50, new Scenario.Order("caixa", 0, 12, 10)), FETCH_ONE);
        assertThat(result.earnings()).isEqualTo(10);
        assertThat(result.onTime()).isEqualTo(1);
        assertThat(result.ticks()).isEqualTo(7);
        assertThat(result.message()).contains("Todos os pedidos");
        assertThat(result.frames().getLast().events())
                .singleElement().satisfies(e -> {
                    assertThat(e.type()).isEqualTo(EventType.DELIVER);
                    assertThat(e.amount()).isEqualTo(10);
                });
    }

    @Test
    void entregaExpressaPagaMaisCinquentaPorCento() {
        RunResult result = run(scenario(corridor(), 50, new Scenario.Order("caixa", 0, 20, 10)), FETCH_ONE);
        assertThat(result.earnings()).isEqualTo(15);
        assertThat(result.frames().getLast().events()).extracting(RunResult.Event::type)
                .containsExactly(EventType.DELIVER, EventType.EXPRESS);
    }

    @Test
    void turnoLivreCompletoAntesDoFimGanhaBonus() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 12, 10)), 50, Scenario.Rules.SHIFT);
        RunResult result = run(s, FETCH_ONE);
        // entregue no tick 7 de 50: 43 ticks de sobra, $1 a cada 2
        assertThat(result.earnings()).isEqualTo(10 + 21);
        assertThat(result.frames().getLast().events()).extracting(RunResult.Event::type)
                .containsExactly(EventType.DELIVER, EventType.BONUS);
    }

    @Test
    void entregaAtrasadaPagaMetade() {
        RunResult result = run(scenario(corridor(), 50, new Scenario.Order("caixa", 0, 3, 10)), FETCH_ONE);
        assertThat(result.earnings()).isEqualTo(5);
        assertThat(result.delivered()).isEqualTo(1);
        assertThat(result.onTime()).isZero();
    }

    @Test
    void pedidoSoApareceNaChegada() {
        Scenario s = scenario(corridor(), 50, new Scenario.Order("caixa", 5, 30, 10));
        RunResult result = run(s, "print(order_count()) wait() wait() wait() wait() wait() print(order_count())");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("0", "1");
    }

    @Test
    void naoEntregaSemPedidoDoItem() {
        Scenario s = scenario(corridor(), 50, new Scenario.Order("caixa", 40, 49, 10));
        RunResult result = run(s, "move(east) move(east) move(east) pick() move(east) move(east) print(drop())");
        assertThat(result.logs()).singleElement().satisfies(l -> assertThat(l.text()).isEqualTo("false"));
        assertThat(result.earnings()).isZero();
    }

    @Test
    void programaQueTerminaCedoEncerraOTurno() {
        RunResult result = run(scenario(corridor(), 50, new Scenario.Order("caixa", 0, 20, 10)), "move(east)");
        assertThat(result.status()).isEqualTo(Status.FINISHED);
        assertThat(result.message()).contains("encerraram o programa");
        assertThat(result.ticks()).isEqualTo(1);
    }

    @Test
    void turnoAcabaNoTempoLimite() {
        RunResult result = run(scenario(corridor(), 30, new Scenario.Order("caixa", 0, 20, 10)), "while true do wait() end");
        assertThat(result.status()).isEqualTo(Status.FINISHED);
        assertThat(result.ticks()).isEqualTo(30);
        assertThat(result.earnings()).isZero();
    }

    @Test
    void funcaoDeModuloBloqueadaNaoCompila() {
        Scenario s = scenario(corridor(), 30, new Scenario.Order("caixa", 0, 20, 10));
        assertThatThrownBy(() -> run(s, "print(path_dir(1, 1))"))
                .isInstanceOf(CompileException.class)
                .hasMessageContaining("Navegação GPS");
    }

    @Test
    void gpsApontaOMenorCaminhoContornandoParedes() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "#######",
                "#R#..D#",
                "#.#a..#",
                "#.....#",
                "#######"), Map.of('a', "caixa"));
        Scenario s = scenario(floor, 30, new Scenario.Order("caixa", 0, 20, 10));
        RunResult result = run(s, "print(path_dir(3, 2)) print(path_dir(1, 1)) print(path_dir(2, 1))", Set.of("gps"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("south", "nil", "nil");
    }

    @Test
    void scannerMostraPrazoEValor() {
        Scenario s = scenario(corridor(), 30, new Scenario.Order("caixa", 0, 25, 14));
        RunResult result = run(s, "print(order_deadline(0)) print(order_value(0))", Set.of("scanner"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("25", "14");
    }

    @Test
    void robosNaoAtravessamUmAoOutro() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "######",
                "#RRaD#",
                "######"), Map.of('a', "caixa"));
        RunResult result = run(scenario(floor, 10, new Scenario.Order("caixa", 0, 9, 1)),
                "if robot_id() == 0 then print(move(east)) end");
        assertThat(result.logs()).singleElement().satisfies(l -> assertThat(l.text()).isEqualTo("false"));
        assertThat(result.frames().get(1).events())
                .anySatisfy(e -> assertThat(e.type()).isEqualTo(EventType.BLOCKED));
    }

    @Test
    void radarMostraOutrosRobos() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "######",
                "#RRaD#",
                "######"), Map.of('a', "caixa"));
        RunResult result = run(scenario(floor, 10, new Scenario.Order("caixa", 0, 9, 1)),
                "if robot_id() == 0 then print(robot_x(1)) print(robot_y(1)) print(robot_x(5)) end", Set.of("radar"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("2", "1", "nil");
    }

    @Test
    void paredeBloqueiaMovimento() {
        RunResult result = run(scenario(corridor(), 10, new Scenario.Order("caixa", 0, 9, 1)),
                "print(can_move(north)) print(move(north))");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("false", "false");
        assertThat(result.frames().get(1).events())
                .singleElement().satisfies(e -> assertThat(e.type()).isEqualTo(EventType.BUMP));
    }

    @Test
    void erroDeExecucaoInformaRoboELinha() {
        RunResult result = run(scenario(corridor(), 10, new Scenario.Order("caixa", 0, 9, 1)), "move(east)\nmove(\"up\")");
        assertThat(result.status()).isEqualTo(Status.RUNTIME_ERROR);
        assertThat(result.error()).isEqualTo(new RunResult.ScriptError(0, FleetProgram.Scope.COMMON, 2,
                "Direção inválida: up. Use north, south, east ou west."));
    }

    @Test
    void loopSemAcaoViraErro() {
        RunResult result = run(scenario(corridor(), 10, new Scenario.Order("caixa", 0, 9, 1)), "while true do let a = 1 end");
        assertThat(result.status()).isEqualTo(Status.RUNTIME_ERROR);
        assertThat(result.message()).contains("Loop infinito");
    }

    @Test
    void operacoesNaoUsadasAcumulamParaUmCalculoGrande() {
        // cerca de 72 mil operações de uma vez: acima das 10 mil por tick, abaixo do acúmulo de 100 mil
        String calculo = "let i = 0 while i < 8000 do i = i + 1 end ";
        RunResult result = run(scenario(corridor(), 30, new Scenario.Order("caixa", 0, 29, 1)),
                calculo + "while true do wait() end");
        assertThat(result.status()).as(result.message()).isEqualTo(Status.FINISHED);
        assertThat(result.ticks()).isEqualTo(30);
        // dois cálculos seguidos sem agir passam do acúmulo
        RunResult semFolga = run(scenario(corridor(), 30, new Scenario.Order("caixa", 0, 29, 1)),
                calculo + calculo + "move(east)");
        assertThat(semFolga.status()).isEqualTo(Status.RUNTIME_ERROR);
        assertThat(semFolga.message()).contains("Loop infinito");
    }

    @Test
    void erroMantemODinheiroJaGanho() {
        RunResult result = run(scenario(corridor(), 50, new Scenario.Order("caixa", 0, 12, 10),
                new Scenario.Order("caixa", 0, 40, 10)), FETCH_ONE + " move(\"x\")");
        assertThat(result.status()).isEqualTo(Status.RUNTIME_ERROR);
        assertThat(result.earnings()).isEqualTo(10);
    }

    @Test
    void pedidoDeItemSemEstanteEInvalido() {
        assertThatThrownBy(() -> scenario(corridor(), 10, new Scenario.Order("tela", 0, 9, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- scripts por robô ----

    static Floor twoRobots() {
        return FloorPlanParser.parse("t", List.of(
                "#######",
                "#R...D#",
                "#R.a..#",
                "#######"), Map.of('a', "caixa"));
    }

    static RunResult runFleet(Scenario s, String common, List<String> robots) {
        FleetProgram fleet = FleetProgram.compile(common, robots, s.floor().robotStarts().size(), Simulation.natives(Set.of()));
        return Simulation.run(s, fleet, SimulationLimits.DEFAULT, Set.of());
    }

    @Test
    void cadaRoboRodaOSeuScript() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        RunResult result = runFleet(s, "fn diga(t) print(t + robot_id()) end",
                List.of("diga(\"sou o zero \")", "move(east) diga(\"sou o um \")"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("sou o zero 0", "sou o um 1");
        assertThat(result.frames().get(1).robots().get(1).x()).isEqualTo(2);
        assertThat(result.frames().get(1).robots().get(0).x()).isEqualTo(1);
    }

    @Test
    void comumPodeChamarFuncaoDefinidaEmCadaRobo() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        RunResult result = runFleet(s, "tarefa()", List.of("fn tarefa() print(\"a\") end", "fn tarefa() print(\"b\") end"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("a", "b");
    }

    @Test
    void roboSemScriptRodaSoOComum() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        RunResult result = runFleet(s, "print(robot_id())", List.of());
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("0", "1");
    }

    @Test
    void erroDeCompilacaoApontaAAbaEALinha() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        assertThatThrownBy(() -> runFleet(s, "// comum\nlet a = 1", List.of("wait()", "wait()\nmove(")))
                .isInstanceOfSatisfying(FleetProgram.ScriptCompileException.class, e -> {
                    assertThat(e.scope()).isEqualTo(FleetProgram.Scope.ROBOT);
                    assertThat(e.robot()).isEqualTo(1);
                    assertThat(e.line()).isEqualTo(2);
                });
        assertThatThrownBy(() -> runFleet(s, "wait()\nwhile true\n", List.of("wait()")))
                .isInstanceOfSatisfying(FleetProgram.ScriptCompileException.class, e -> {
                    assertThat(e.scope()).isEqualTo(FleetProgram.Scope.COMMON);
                    assertThat(e.robot()).isNull();
                    assertThat(e.line()).isEqualTo(2);
                });
    }

    @Test
    void panePontaAAbaDoRobo() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        RunResult result = runFleet(s, "fn a() end\n// x", List.of("wait()", "wait()\nmove(\"cima\")"));
        assertThat(result.error()).isEqualTo(new RunResult.ScriptError(1, FleetProgram.Scope.ROBOT, 2,
                "Direção inválida: cima. Use north, south, east ou west."));
        assertThat(result.message()).contains("linha 2 do script do robô");
    }

    @Test
    void tamanhoContaComumUmaVezMaisCadaRobo() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        RunResult result = runFleet(s, "wait()", List.of("wait()", "move(east)"));
        assertThat(result.codeSize()).isEqualTo(3 + 3 + 4);
    }

    // ---- estoque, caçamba, despacho e inventário (turno livre) ----

    static Scenario.Rules rules(int stock, int restock, int carry) {
        return new Scenario.Rules(null, false, false, stock, restock, carry, 50, 50);
    }

    @Test
    void estanteVaziaRecusaPickAteSerReposta() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 40, 10),
                new Scenario.Order("caixa", 0, 40, 10)), 40, rules(1, 3, 1));
        RunResult result = run(s, FETCH_ONE + " move(west) move(west) print(pick()) print(pick())");
        // pegou no tick 4 (estoque 1 → 0); reposto no tick 6; o 1º pick da volta (tick 10) já acha estoque
        assertThat(result.frames().get(4).stock()).containsExactly(0);
        assertThat(result.frames().get(5).stock()).containsExactly(0);
        assertThat(result.frames().get(6).stock()).containsExactly(1);
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("true", "false");
        assertThat(result.frames().get(11).events()).singleElement()
                .satisfies(e -> assertThat(e.detail()).isEqualTo("mãos ocupadas"));
    }

    @Test
    void estanteVaziaFalhaComMotivo() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 40, 10)), 40, rules(1, 100, 2));
        RunResult result = run(s, "move(east) move(east) move(east) pick() print(pick())");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("false");
        assertThat(result.frames().get(5).events()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(EventType.PICK_FAILED);
            assertThat(e.detail()).isEqualTo("estante vazia");
        });
    }

    @Test
    void estoqueInfinitoNaoApareceNoReplay() {
        RunResult result = run(scenario(corridor(), 50, new Scenario.Order("caixa", 0, 12, 10)), FETCH_ONE);
        assertThat(result.frames()).allSatisfy(f -> assertThat(f.stock()).isNull());
    }

    @Test
    void cacambaDuplaEntregaDoisPedidosNumaViagem() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 40, 10),
                new Scenario.Order("caixa", 0, 40, 10)), 40, rules(0, 0, 2));
        RunResult result = run(s, """
                move(east) move(east) move(east) pick() pick()
                print(cargo_count()) print(cargo(1)) print(holding())
                move(east) move(east) drop()
                """, Set.of("garra-2"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("2", "caixa", "caixa");
        assertThat(result.delivered()).isEqualTo(2);
        assertThat(result.frames().get(5).robots().getFirst().cargo()).containsExactly("caixa", "caixa");
        assertThat(result.frames().getLast().events()).extracting(RunResult.Event::type)
                .containsExactly(EventType.DELIVER, EventType.EXPRESS, EventType.DELIVER, EventType.EXPRESS);
    }

    @Test
    void cacambaCheiaRecusaPick() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 40, 10)), 40, rules(0, 0, 2));
        RunResult result = run(s, "move(east) move(east) move(east) pick() pick() print(pick())");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("false");
        assertThat(result.frames().get(6).events()).singleElement()
                .satisfies(e -> assertThat(e.detail()).isEqualTo("caçamba cheia"));
    }

    @Test
    void cargoCapDizQuantosItensCabemNaCacamba() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 40, 10)), 40, rules(0, 0, 3));
        assertThat(run(s, "print(cargo_cap())", Set.of("garra-2")).logs())
                .extracting(RunResult.LogLine::text).containsExactly("3");
        Scenario hands = scenario(corridor(), 10, new Scenario.Order("caixa", 0, 9, 1));
        assertThat(run(hands, "print(cargo_cap()) print(cargo_count())", Set.of("garra-2")).logs())
                .extracting(RunResult.LogLine::text).containsExactly("1", "0");
    }

    @Test
    void funcoesDosMutadoresRespondemONeutroSemOMutador() {
        // repair() gasta o tick como wait()
        RunResult result = run(scenario(corridor(), 10, new Scenario.Order("caixa", 0, 9, 1)),
                "print(broken()) print(order_qty(0)) print(repair()) print(tick())", Simulation.MUTATOR_MODULES);
        assertThat(result.status()).isEqualTo(RunResult.Status.FINISHED);
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("false", "1", "true", "2");
    }

    @Test
    void funcoesDeModulosNovosExigemOModulo() {
        assertThatThrownBy(() -> Compiler.compile("print(cargo_count())", Simulation.natives(Set.of())))
                .isInstanceOf(CompileException.class).hasMessageContaining("Caçamba dupla");
        assertThatThrownBy(() -> Compiler.compile("print(claim(0))", Simulation.natives(Set.of())))
                .isInstanceOf(CompileException.class).hasMessageContaining("Central de despacho");
        assertThatThrownBy(() -> Compiler.compile("print(nearest_x(\"caixa\"))", Simulation.natives(Set.of())))
                .isInstanceOf(CompileException.class).hasMessageContaining("Mapa de estoque");
    }

    @Test
    void claimReservaPedidoParaUmRobo() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "########",
                "#RR.a.D#",
                "#......#",
                "########"), Map.of('a', "caixa"));
        Scenario s = new Scenario(floor, List.of(new Scenario.Order("caixa", 0, 40, 10),
                new Scenario.Order("caixa", 0, 40, 10)), 20);
        RunResult result = run(s, """
                if robot_id() == 0 then
                  print(claim(0))
                  print(claimed(0))
                  while true do wait() end
                else
                  print(claim(0))
                  print(claimed(0))
                  move(east) move(east) pick() move(east) move(east) drop()
                end
                """, Set.of("despacho"));
        assertThat(result.logs()).extracting(LogLine -> LogLine.robot() + ":" + LogLine.text())
                .containsExactly("0:true", "0:true", "1:false", "1:true");
        // o robô 1 entrega, mas o pedido 0 está reservado pelo robô 0: a entrega vai para o pedido 1
        assertThat(result.frames().getLast().deliveredOrders()).containsExactly(1);
    }

    @Test
    void nearestApontaEstanteMaisPertoComEstoque() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "#########",
                "#a..R.aD#",
                "#.......#",
                "#########"), Map.of('a', "caixa"));
        Scenario s = new Scenario(floor, List.of(new Scenario.Order("caixa", 0, 40, 10)), 40, rules(1, 100, 1));
        RunResult result = run(s, """
                print(shelf_x("caixa")) print(nearest_x("caixa")) print(nearest_y("caixa")) print(stock(6, 1))
                move(east) move(east) pick()
                print(nearest_x("caixa")) print(stock(6, 1)) print(stock(2, 1))
                """, Set.of("inventario"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text)
                .containsExactly("1", "6", "1", "1", "1", "0", "nil");
    }

    // ---- combo e pedido dourado ----

    static final Scenario.Rules COMBO = new Scenario.Rules(null, false, false, 0, 0, 1, 50, 50, true);
    static final String AGAIN = " move(west) move(west) pick() move(east) move(east) drop()";

    static Scenario threeOrders() {
        return new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 1000, 10),
                new Scenario.Order("caixa", 0, 1000, 10), new Scenario.Order("caixa", 0, 1000, 10)), 100, COMBO);
    }

    @Test
    void comboPagaMaisACadaEntregaSeguida() {
        RunResult result = run(threeOrders(), FETCH_ONE + AGAIN + AGAIN);
        // 3 × ($10 + $5 de expressa) + combo 1,1× (+$1) + combo 1,2× (+$2)
        assertThat(result.earnings()).isEqualTo(48);
        assertThat(result.frames().stream().flatMap(f -> f.events().stream())
                .filter(e -> e.type() == EventType.COMBO))
                .extracting(RunResult.Event::detail, RunResult.Event::amount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("1.1", 1),
                        org.assertj.core.groups.Tuple.tuple("1.2", 2));
    }

    @Test
    void batidaZeraOCombo() {
        RunResult result = run(threeOrders(), FETCH_ONE + " move(east)" + AGAIN + AGAIN);
        assertThat(result.count(EventType.BUMP)).isEqualTo(1);
        // depois da batida a 2ª entrega volta a 1,0× e só a 3ª ganha combo (1,1×)
        assertThat(result.earnings()).isEqualTo(46);
    }

    @Test
    void comboSoComARegraLigada() {
        Scenario plain = new Scenario(corridor(), threeOrders().orders(), 100);
        assertThat(run(plain, FETCH_ONE + AGAIN + AGAIN).count(EventType.COMBO)).isZero();
        assertThat(Scenario.comboMultiplier(1)).isEqualTo(1.0);
        assertThat(Scenario.comboMultiplier(50)).isEqualTo(Scenario.COMBO_MAX);
    }

    @Test
    void pedidoDouradoAvisaNaEntrega() {
        RunResult result = run(new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 3, 100, true)), 50),
                FETCH_ONE);
        assertThat(result.frames().getLast().events()).extracting(RunResult.Event::type)
                .containsExactly(EventType.DELIVER, EventType.GOLDEN);
    }

    @Test
    void regrasMudamAtrasoEExpressa() {
        var generous = new Scenario.Rules(null, false, false, 0, 0, 1, 75, 100);
        RunResult late = run(new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 3, 10)), 50, generous),
                FETCH_ONE);
        assertThat(late.earnings()).isEqualTo(7);
        RunResult express = run(new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 20, 10)), 50, generous),
                FETCH_ONE);
        assertThat(express.earnings()).isEqualTo(20);
    }

    @Test
    void pedidoReservadoSoSaiComQuemReservou() {
        Floor floor = FloorPlanParser.parse("t", List.of(
                "########",
                "#RR.a.D#",
                "#......#",
                "########"), Map.of('a', "caixa"));
        Scenario s = new Scenario(floor, List.of(new Scenario.Order("caixa", 0, 40, 10)), 20);
        RunResult result = run(s, """
                if robot_id() == 0 then
                  claim(0)
                  while true do wait() end
                else
                  move(east) move(east) pick() move(east) move(east) print(drop())
                end
                """, Set.of("despacho"));
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("false");
        assertThat(result.delivered()).isZero();
    }

    @Test
    void dropNaEstanteDevolveOItem() {
        Scenario s = new Scenario(corridor(), List.of(new Scenario.Order("caixa", 0, 40, 10)), 40, rules(2, 100, 1));
        RunResult result = run(s, "move(east) move(east) move(east) pick() print(drop()) print(holding()) move(west) print(drop())");
        assertThat(result.logs()).extracting(RunResult.LogLine::text).containsExactly("true", "nil", "false");
        assertThat(result.frames().get(5).events()).singleElement()
                .satisfies(e -> assertThat(e.type()).isEqualTo(EventType.RETURN));
        assertThat(result.frames().get(5).stock()).containsExactly(2);
    }

    @Test
    void depuradorGravaLinhaFuncaoEVariaveisDeCadaTick() {
        Scenario s = scenario(twoRobots(), 10, new Scenario.Order("caixa", 0, 9, 1));
        String common = """
                let passos = 0
                fn anda(dir, n)
                  let i = 0
                  while i < n do
                    move(dir)
                    i = i + 1
                    passos = passos + 1
                  end
                end
                """;
        FleetProgram fleet = FleetProgram.compile(common, List.of("anda(east, 2)\nlet fim = \"ok\"\nwait()", ""),
                2, Simulation.natives(Set.of()));
        RunResult result = Simulation.run(s, fleet, SimulationLimits.DEFAULT, Set.of(), true);

        // quadro 0 é o estado inicial: sem rastro
        assertThat(result.frames().getFirst().robots().getFirst().trace()).isNull();
        RunResult.Trace t1 = result.frames().get(1).robots().getFirst().trace();
        assertThat(t1.scope()).isEqualTo(FleetProgram.Scope.COMMON);
        assertThat(t1.line()).isEqualTo(5);
        assertThat(t1.fn()).isEqualTo("anda");
        assertThat(t1.globals()).containsExactly(Map.entry("passos", "0"));
        assertThat(t1.locals()).containsExactly(Map.entry("dir", "\"east\""), Map.entry("n", "2"), Map.entry("i", "0"));

        RunResult.Trace t2 = result.frames().get(2).robots().getFirst().trace();
        assertThat(t2.globals()).containsExactly(Map.entry("passos", "1"));
        assertThat(t2.locals()).containsEntry("i", "1");

        // de volta ao script do robô, fora de função
        RunResult.Trace t3 = result.frames().get(3).robots().getFirst().trace();
        assertThat(t3.scope()).isEqualTo(FleetProgram.Scope.ROBOT);
        assertThat(t3.line()).isEqualTo(3);
        assertThat(t3.fn()).isNull();
        assertThat(t3.locals()).isNull();
        assertThat(t3.globals()).containsExactly(Map.entry("fim", "\"ok\""), Map.entry("passos", "2"));

        // o robô 1 não tem script próprio: termina no primeiro tick (linha 0)
        assertThat(result.frames().get(1).robots().get(1).trace().line()).isZero();
        assertThat(result.frames().get(2).robots().get(1).trace()).isNull();

        // sem pedir o rastro, os quadros não o carregam
        RunResult plain = Simulation.run(s, fleet, SimulationLimits.DEFAULT, Set.of());
        assertThat(plain.frames()).allSatisfy(f -> assertThat(f.robots()).allSatisfy(r -> assertThat(r.trace()).isNull()));
    }
}

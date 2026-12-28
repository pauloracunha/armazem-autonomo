package com.armazemautonomo.economy;

import com.armazemautonomo.sim.Direction;
import com.armazemautonomo.sim.Floor;
import com.armazemautonomo.sim.FloorPlanParser;
import com.armazemautonomo.sim.Position;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.RunResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Contrato guiado: um desafio pequeno que ensina um conceito novo da linguagem.
 *
 * @param unlocks  funções e palavras que este contrato ensina (ficam liberadas a partir dele)
 * @param lesson   parágrafos da explicação mostrada no briefing
 * @param example  trecho de código ilustrando o conceito
 * @param plan     planta em texto (legenda de {@link FloorPlanParser}; a-d = caixa, chip, tela, bateria)
 * @param orders   itens pedidos, com o tick de chegada de cada um
 * @param extraCases outros mapas em que o mesmo código precisa funcionar (o primeiro caso é o do próprio contrato)
 * @param checks   o que conferir além das entregas: console, regras e módulos emprestados
 */
public record Contract(
        String id,
        int number,
        String title,
        String goal,
        List<String> lesson,
        String example,
        List<String> unlocks,
        String hint,
        String starter,
        long reward,
        List<String> plan,
        List<Arrival> orders,
        int maxTicks,
        Scenario.Rules rules,
        List<Case> extraCases,
        Checks checks) {

    public record Arrival(String item, int tick) { }

    /** Mais um mapa do contrato: planta, pedidos, o que o robô já carrega e a saída esperada no console. */
    public record Case(List<String> plan, List<Arrival> orders, String startHolding, List<String> expectedOutput) {
        public Case {
            expectedOutput = expectedOutput == null ? List.of() : List.copyOf(expectedOutput);
        }
    }

    /** O que um contrato pode exigir além de entregar todos os pedidos. */
    public enum Rule {
        /** Os pedidos só alimentam orders(): vale a saída do console, sem entregas. */
        CONSOLE_ONLY,
        /** O programa continua depois da última entrega (contratos com saída esperada já fazem isso). */
        RUN_TO_END,
        /** Três prints em volta de uma entrega: antes de pegar, com a carga e depois de entregar. */
        PRINTS_FOLLOW_CARGO,
        /** O i-ésimo print vem logo depois da i-ésima entrega. */
        PRINTS_FOLLOW_DELIVERIES,
        /** Com caçamba, o robô precisa terminar sem carga sobrando. */
        NO_LEFTOVER,
        /** Todo robô da frota precisa entregar pelo menos um pedido. */
        EVERY_ROBOT_DELIVERS,
        /** O mesmo, só nos mapas com pedidos para todos: com um pedido só, ele é de quem reservar. */
        EVERY_ROBOT_DELIVERS_IF_ENOUGH,
        /** Dois robôs não entregam o mesmo produto. */
        ONE_PRODUCT_EACH,
        /** Cada robô imprime só o seu número, uma vez. */
        PRINTS_OWN_ID,
        /** As coletas nunca passam dos pedidos que já chegaram. */
        NO_EXTRA_PICKS,
        /** Todas as docas recebem carga. */
        EVERY_DOCK_USED,
        /** Depois de pegar, o robô volta à partida pelas mesmas casas da ida, na ordem inversa. */
        RETRACES_STEPS,
        /** Os pedidos são entregues na ordem em que chegaram. */
        ARRIVAL_ORDER,
        /** Nos mapas com um pedido só, o robô dá o menor número de passos: da partida à estante e dela à doca. */
        SHORTEST_ROUTE_IF_SINGLE_ORDER
    }

    /**
     * @param output  saída esperada no console no primeiro mapa (vazia: não confere)
     * @param modules módulos emprestados: valem só dentro do contrato, sem compra na árvore
     */
    public record Checks(List<String> output, Set<Rule> rules, Set<String> modules) {
        public static final Checks NONE = new Checks(List.of(), Set.of(), Set.of());

        public static Checks console(String... lines) {
            return new Checks(List.of(lines), Set.of(), Set.of());
        }

        public static Checks rules(Rule... rules) {
            return NONE.with(rules);
        }

        public Checks with(Rule... rules) {
            return new Checks(output, Set.of(rules), modules);
        }

        public Checks lending(String... modules) {
            return new Checks(output, rules, Set.of(modules));
        }
    }

    private static final Map<Character, String> LEGEND = Map.of('a', "caixa", 'b', "chip", 'c', "tela", 'd', "bateria");

    public Scenario scenario() {
        return scenario(0);
    }

    /** Módulos que o contrato empresta, além dos que o jogador já tem. */
    public Set<String> modules() {
        return checks.modules();
    }

    /** Quantos mapas o mesmo código precisa resolver. */
    public int caseCount() {
        return 1 + extraCases.size();
    }

    public Scenario scenario(int caseIndex) {
        List<String> casePlan = caseIndex == 0 ? plan : extraCases.get(caseIndex - 1).plan();
        List<Arrival> caseOrders = caseIndex == 0 ? orders : extraCases.get(caseIndex - 1).orders();
        Scenario.Rules caseRules = caseIndex == 0 ? rules : withHolding(extraCases.get(caseIndex - 1).startHolding());
        var floor = FloorPlanParser.parse("contrato-" + number, casePlan, LEGEND);
        // nos contratos o que vale é concluir: os pedidos não têm valor nem prazo apertado
        var list = caseOrders.stream().map(a -> new Scenario.Order(a.item(), a.tick(), maxTicks, 0)).toList();
        // sem pedidos, o caso termina quando o programa acaba
        boolean runToEnd = !expectedOutput(caseIndex).isEmpty() || caseOrders.isEmpty() || has(Rule.RUN_TO_END);
        return new Scenario(floor, list, maxTicks, caseRules, runToEnd);
    }

    private Scenario.Rules withHolding(String item) {
        return new Scenario.Rules(item, rules.autoDeliver(), rules.earlyBonus(), rules.stockCapacity(),
                rules.restockTicks(), rules.carryCapacity(), rules.latePercent(), rules.expressPercent(),
                rules.combo(), rules.mutators(), rules.seed());
    }

    public List<String> expectedOutput(int caseIndex) {
        return caseIndex == 0 ? expectedOutput() : extraCases.get(caseIndex - 1).expectedOutput();
    }

    public List<String> expectedOutput() {
        return checks.output();
    }

    private boolean has(Rule rule) {
        return checks.rules().contains(rule);
    }

    public boolean completed(RunResult result) {
        return failure(result, 0) == null;
    }

    /**
     * Por que o caso não foi resolvido, ou nulo se foi. Nos contratos com vários mapas, bater ou tentar pegar
     * sem poder (ou entregar o que ninguém pediu) também reprova: a ideia é decidir antes de agir. Num mapa sem
     * pedidos, o programa precisa terminar antes do fim do turno.
     */
    public String failure(RunResult result, int caseIndex) {
        if (result.status() != RunResult.Status.FINISHED) return result.message();
        if (caseCount() > 1 && result.count(RunResult.EventType.BUMP) > 0) {
            return "O robô bateu. Pergunte com can_move antes de andar.";
        }
        if (caseCount() > 1 && result.count(RunResult.EventType.PICK_FAILED) > 0) {
            return "Um pick() falhou. Confira o que o robô já carrega e onde ele está antes de pegar.";
        }
        if (caseCount() > 1 && result.count(RunResult.EventType.DROP_FAILED) > 0) {
            return "Um drop() falhou. Só entregue quando houver pedido daquilo que o robô carrega.";
        }
        if (caseCount() > 1 && result.totalOrders() == 0 && result.ticks() >= maxTicks) {
            return "Neste mapa o programa precisa terminar antes do fim do turno. Limite a repetição.";
        }
        if (!has(Rule.CONSOLE_ONLY) && result.delivered() != result.totalOrders()) return result.message();
        if (has(Rule.NO_LEFTOVER) && !result.frames().getLast().robots().getFirst().cargo().isEmpty()) {
            return "Sobrou carga no robô. Pegue só o que a fila pede.";
        }
        if (has(Rule.RETRACES_STEPS) && !retracesSteps(result)) {
            return "A volta não desfez a ida. Depois de pegar, repita as casas na ordem inversa até a partida.";
        }
        if (has(Rule.ARRIVAL_ORDER) && !deliversInArrivalOrder(result, scenario(caseIndex))) {
            return "Um pedido passou na frente de outro. Atenda na ordem de chegada: o primeiro que entra é o primeiro que sai.";
        }
        if (has(Rule.SHORTEST_ROUTE_IF_SINGLE_ORDER) && result.totalOrders() == 1) {
            int walked = stepsWalked(result);
            int shortest = shortestDelivery(scenario(caseIndex));
            if (walked > shortest) {
                return "Entregou em %d passos, mas dá para fazer em %d. Confira se cada casa recebe a distância da primeira onda que chega nela."
                        .formatted(walked, shortest);
            }
        }
        String teamFailure = teamFailure(result, caseIndex);
        if (teamFailure != null) return teamFailure;
        var expected = expectedOutput(caseIndex);
        if (expected.isEmpty()) return null;
        if (!expected.equals(result.logs().stream().map(RunResult.LogLine::text).toList())) {
            return "A saída do console não confere.";
        }
        // Os sensores e prints veem o quadro anterior à ação do tick.
        for (int i = 0; i < expected.size(); i++) {
            var frame = result.frames().get(result.logs().get(i).tick() - 1);
            if (has(Rule.PRINTS_FOLLOW_CARGO) && (frame.robots().getFirst().cargo().size() != (i == 1 ? 1 : 0)
                    || frame.deliveredOrders().size() != (i == 2 ? 1 : 0))) {
                return "Os valores estão certos. Confira se cada print() vem no momento indicado, depois da ação correspondente.";
            }
            if (has(Rule.PRINTS_FOLLOW_DELIVERIES) && frame.deliveredOrders().size() != i + 1) {
                return "Os valores estão certos. Confira se cada print() vem no momento indicado, depois da ação correspondente.";
            }
        }
        return null;
    }

    /** Regras da equipe: quem entregou, o quê e em qual doca. Nulo se a equipe cumpriu todas. */
    private String teamFailure(RunResult result, int caseIndex) {
        Map<Integer, Set<String>> itemsByRobot = new HashMap<>();
        Set<Position> docksUsed = new HashSet<>();
        for (var frame : result.frames()) {
            for (var event : frame.events()) {
                if (event.type() != RunResult.EventType.DELIVER) continue;
                itemsByRobot.computeIfAbsent(event.robot(), r -> new HashSet<>()).add(event.detail());
                var robot = frame.robots().get(event.robot());
                docksUsed.add(new Position(robot.x(), robot.y()));
            }
        }
        int robots = result.frames().getFirst().robots().size();
        if (has(Rule.EVERY_ROBOT_DELIVERS)
                || has(Rule.EVERY_ROBOT_DELIVERS_IF_ENOUGH) && result.totalOrders() >= robots) {
            for (int r = 0; r < robots; r++) {
                if (!itemsByRobot.containsKey(r)) {
                    return "O robô %d não entregou nada. Todos precisam participar.".formatted(r);
                }
            }
        }
        if (has(Rule.ONE_PRODUCT_EACH) && !Collections.disjoint(itemsByRobot.get(0), itemsByRobot.get(1))) {
            return "Os dois robôs entregaram o mesmo produto. Cada um deve atender só o seu.";
        }
        if (has(Rule.PRINTS_OWN_ID)) {
            for (int r = 0; r < robots; r++) {
                int robot = r;
                var lines = result.logs().stream().filter(l -> l.robot() == robot).map(RunResult.LogLine::text).toList();
                if (!lines.equals(List.of(String.valueOf(robot)))) {
                    return "O robô %d deve imprimir só o número dele, uma vez.".formatted(robot);
                }
            }
        }
        if (has(Rule.NO_EXTRA_PICKS) && pickedMoreThanAsked(result, scenario(caseIndex))) {
            return "Saíram mais caixas da estante do que pedidos. Só busque quando claim(i) responder true.";
        }
        if (has(Rule.EVERY_DOCK_USED) && docksUsed.size() < scenario(caseIndex).floor().docks().size()) {
            return "Uma das docas não recebeu nada. Entregue na doca mais próxima da estante.";
        }
        return null;
    }

    /** Se em algum momento as coletas passaram dos pedidos que já tinham chegado. */
    private static boolean pickedMoreThanAsked(RunResult result, Scenario scenario) {
        long picked = 0;
        for (var frame : result.frames()) {
            picked += frame.events().stream().filter(e -> e.type() == RunResult.EventType.PICK).count();
            if (picked > scenario.orders().stream().filter(o -> o.arrival() <= frame.tick()).count()) {
                return true;
            }
        }
        return false;
    }

    /** Se o caminho depois da primeira coleta começa pelas casas da ida, ao contrário, até a partida. */
    private static boolean retracesSteps(RunResult result) {
        List<Position> out = new ArrayList<>();
        List<Position> back = new ArrayList<>();
        boolean picked = false;
        for (var frame : result.frames()) {
            var robot = frame.robots().getFirst();
            var here = new Position(robot.x(), robot.y());
            List<Position> path = picked ? back : out;
            if (path.isEmpty() || !path.getLast().equals(here)) path.add(here);
            if (!picked && frame.events().stream().anyMatch(e -> e.type() == RunResult.EventType.PICK)) {
                picked = true;
                back.add(here);
            }
        }
        return picked && back.size() >= out.size() && back.subList(0, out.size()).equals(out.reversed());
    }

    private static boolean deliversInArrivalOrder(RunResult result, Scenario scenario) {
        var delivered = result.frames().stream().flatMap(f -> f.events().stream())
                .filter(e -> e.type() == RunResult.EventType.DELIVER).map(RunResult.Event::detail).toList();
        return delivered.equals(scenario.orders().stream().map(Scenario.Order::item).toList());
    }

    /** Quantas casas o robô 0 andou no turno. */
    private static int stepsWalked(RunResult result) {
        int steps = 0;
        Position last = null;
        for (var frame : result.frames()) {
            var robot = frame.robots().getFirst();
            var here = new Position(robot.x(), robot.y());
            if (last != null && !last.equals(here)) steps++;
            last = here;
        }
        return steps;
    }

    /** O menor número de passos para atender o primeiro pedido, por qualquer estante do item e qualquer doca. */
    static int shortestDelivery(Scenario scenario) {
        var floor = scenario.floor();
        String item = scenario.orders().getFirst().item();
        var fromStart = distancesFrom(floor, floor.robotStarts().getFirst());
        int best = Integer.MAX_VALUE;
        for (var shelf : floor.shelves().entrySet()) {
            Integer going = fromStart.get(shelf.getKey());
            if (going == null || !shelf.getValue().equals(item)) continue;
            var fromShelf = distancesFrom(floor, shelf.getKey());
            for (Position dock : floor.docks()) {
                if (fromShelf.containsKey(dock)) best = Math.min(best, going + fromShelf.get(dock));
            }
        }
        return best;
    }

    /** Distância a pé de uma casa até cada casa alcançável. */
    private static Map<Position, Integer> distancesFrom(Floor floor, Position from) {
        Map<Position, Integer> distance = new HashMap<>(Map.of(from, 0));
        var queue = new ArrayDeque<>(List.of(from));
        while (!queue.isEmpty()) {
            Position current = queue.poll();
            for (Direction d : Direction.values()) {
                Position next = current.step(d);
                if (floor.tileAt(next).walkable() && !distance.containsKey(next)) {
                    distance.put(next, distance.get(current) + 1);
                    queue.add(next);
                }
            }
        }
        return distance;
    }
}

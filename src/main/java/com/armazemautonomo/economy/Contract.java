package com.armazemautonomo.economy;

import com.armazemautonomo.sim.FloorPlanParser;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.RunResult;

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
        List<Case> extraCases) {

    public record Arrival(String item, int tick) { }

    /** Mais um mapa do contrato: planta, pedidos, o que o robô já carrega e a saída esperada no console. */
    public record Case(List<String> plan, List<Arrival> orders, String startHolding, List<String> expectedOutput) {
        public Case {
            expectedOutput = expectedOutput == null ? List.of() : List.copyOf(expectedOutput);
        }
    }

    /** Contratos em que os pedidos só alimentam orders(): vale a saída do console, sem entregas. */
    private static final Set<String> CONSOLE_ONLY = Set.of("c42");
    /** Contratos com caçamba em que o robô precisa terminar sem carga sobrando. */
    private static final Set<String> NO_LEFTOVER = Set.of("c41", "c43");

    private static final Map<Character, String> LEGEND = Map.of('a', "caixa", 'b', "chip", 'c', "tela", 'd', "bateria");

    public Scenario scenario() {
        return scenario(0);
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
        boolean runToEnd = !expectedOutput(caseIndex).isEmpty() || caseOrders.isEmpty();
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
        return switch (id) {
            case "c08" -> List.of("caixa", "2", "3", "21");
            case "c09" -> List.of("0", "1", "0");
            case "c10" -> List.of("12", "6");
            case "c11" -> List.of("3", "6");
            case "c12" -> List.of("true");
            case "c19" -> List.of("4");
            case "c23" -> List.of("8");
            case "c29" -> List.of("3", "2");
            case "c30" -> List.of("5", "10", "14", "3");
            case "c38" -> List.of("2", "5", "6");
            case "c40" -> List.of("caixa", "chip", "caixa");
            case "c42" -> List.of("[\"chip\", \"chip\"]");
            default -> List.of();
        };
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
        if (!CONSOLE_ONLY.contains(id) && result.delivered() != result.totalOrders()) return result.message();
        if (NO_LEFTOVER.contains(id) && !result.frames().getLast().robots().getFirst().cargo().isEmpty()) {
            return "Sobrou carga no robô. Pegue só o que a fila pede.";
        }
        var expected = expectedOutput(caseIndex);
        if (expected.isEmpty()) return null;
        if (!expected.equals(result.logs().stream().map(RunResult.LogLine::text).toList())) {
            return "A saída do console não confere.";
        }
        // Os sensores e prints veem o quadro anterior à ação do tick.
        for (int i = 0; i < expected.size(); i++) {
            var frame = result.frames().get(result.logs().get(i).tick() - 1);
            if (id.equals("c09") && (frame.robots().getFirst().cargo().size() != (i == 1 ? 1 : 0)
                    || frame.deliveredOrders().size() != (i == 2 ? 1 : 0))) {
                return "Os valores estão certos. Confira se cada print() vem no momento indicado, depois da ação correspondente.";
            }
            if (id.equals("c11") && frame.deliveredOrders().size() != i + 1) {
                return "Os valores estão certos. Confira se cada print() vem no momento indicado, depois da ação correspondente.";
            }
        }
        return null;
    }
}

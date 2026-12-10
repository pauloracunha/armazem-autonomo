package com.armazemautonomo.economy;

import com.armazemautonomo.sim.FloorPlanParser;
import com.armazemautonomo.sim.Scenario;

import java.util.List;
import java.util.Map;

/**
 * Contrato guiado: um desafio pequeno que ensina um conceito novo da linguagem.
 *
 * @param unlocks  funções e palavras que este contrato ensina (ficam liberadas a partir dele)
 * @param lesson   parágrafos da explicação mostrada no briefing
 * @param example  trecho de código ilustrando o conceito
 * @param plan     planta em texto (legenda de {@link FloorPlanParser}; a-d = caixa, chip, tela, bateria)
 * @param orders   itens pedidos, com o tick de chegada de cada um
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
        Scenario.Rules rules) {

    public record Arrival(String item, int tick) { }

    private static final Map<Character, String> LEGEND = Map.of('a', "caixa", 'b', "chip", 'c', "tela", 'd', "bateria");

    public Scenario scenario() {
        var floor = FloorPlanParser.parse("contrato-" + number, plan, LEGEND);
        // nos contratos o que vale é concluir: os pedidos não têm valor nem prazo apertado
        var list = orders.stream().map(a -> new Scenario.Order(a.item(), a.tick(), maxTicks, 0)).toList();
        return new Scenario(floor, list, maxTicks, rules);
    }
}

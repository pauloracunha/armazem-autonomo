package com.armazemautonomo.economy;

import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Desafio do dia: o mesmo galpão e os mesmos pedidos para todos os jogadores, sorteados pela data (UTC).
 * Ninguém leva vantagem pelas melhorias compradas: o galpão é um pavilhão com 4 robôs e todos os módulos,
 * e o nível do armazém e o prestígio não contam. Alguns dias trazem um mutador.
 *
 * @param seed    semente do dia (pedidos e mutador)
 * @param mutator mutador do dia, se houver
 */
public record DailyChallenge(LocalDate day, long seed, Optional<Mutator> mutator) {

    /** O galpão do desafio: pavilhão completo, 4 robôs, caçamba dupla e todos os módulos. */
    public static final Set<String> OWNED = Set.of(
            "robo-2", "robo-3", "robo-4", "garra-2",
            "galpao-2", "galpao-3", "estoque-2", "reposicao", "estantes-1", "estantes-2", "doca-2", "doca-3",
            "linha-chip", "linha-tela", "linha-bateria",
            "turno-longo", "cliente-fiel", "demanda-alta",
            "scanner", "inventario", "gps", "despacho", "radar");

    /** O desafio só tem um "turno" por dia. */
    private static final int SHIFT = 1;

    public static DailyChallenge of(LocalDate day) {
        long seed = day.toEpochDay() * 0x9E3779B97F4A7C15L + 0x5DEECE66DL;
        // um dia em cada (mutadores + 1) não tem mutador
        int pick = Math.floorMod(Long.hashCode(seed ^ (seed >>> 29)), Mutator.values().length + 1);
        Optional<Mutator> mutator = pick == 0 ? Optional.empty() : Optional.of(Mutator.values()[pick - 1]);
        return new DailyChallenge(day, seed, mutator);
    }

    public WarehouseBuilder.Holdings holdings() {
        // as funções dos mutadores compilam todo dia: o mesmo código roda com ou sem o mutador do dia
        return new WarehouseBuilder.Holdings(OWNED, Map.of(), 1, mutator.map(Set::of).orElse(Set.of()), 1.0,
                Simulation.MUTATOR_MODULES);
    }

    public WarehouseBuilder.Stats stats() {
        return WarehouseBuilder.stats(holdings());
    }

    public Scenario scenario() {
        return WarehouseBuilder.scenario(holdings(), seed, SHIFT);
    }
}

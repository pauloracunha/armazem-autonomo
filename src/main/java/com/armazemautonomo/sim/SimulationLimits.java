package com.armazemautonomo.sim;

/**
 * Limites de segurança de cada execução.
 *
 * @param maxOpsPerTick instruções que um robô pode rodar sem agir antes de considerarmos loop infinito
 * @param maxCallDepth  profundidade máxima de chamadas de função
 * @param maxLogLines   linhas de {@code print} guardadas por execução
 */
public record SimulationLimits(int maxOpsPerTick, int maxCallDepth, int maxLogLines) {

    public static final SimulationLimits DEFAULT = new SimulationLimits(10_000, 128, 500);
}

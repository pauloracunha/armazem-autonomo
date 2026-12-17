package com.armazemautonomo.sim;

/**
 * Limites de segurança de cada execução.
 *
 * @param maxOpsPerTick instruções que um robô ganha a cada tick para rodar entre uma ação e outra
 * @param maxOpsBurst   até quanto as instruções não usadas acumulam: dá folga para um cálculo grande de vez em
 *                      quando (uma busca em largura), mas a média continua {@code maxOpsPerTick}. Quem passa disso
 *                      sem agir está em loop infinito
 * @param maxCallDepth  profundidade máxima de chamadas de função
 * @param maxLogLines   linhas de {@code print} guardadas por execução
 */
public record SimulationLimits(int maxOpsPerTick, int maxOpsBurst, int maxCallDepth, int maxLogLines) {

    public static final SimulationLimits DEFAULT = new SimulationLimits(10_000, 128, 500);

    /** Acumula até 10 ticks de instruções. */
    public SimulationLimits(int maxOpsPerTick, int maxCallDepth, int maxLogLines) {
        this(maxOpsPerTick, maxOpsPerTick * 10, maxCallDepth, maxLogLines);
    }

    public SimulationLimits {
        if (maxOpsPerTick <= 0 || maxOpsBurst < maxOpsPerTick) {
            throw new IllegalArgumentException("Limites de operações inválidos");
        }
    }
}

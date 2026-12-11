package com.armazemautonomo.economy;

import com.armazemautonomo.sim.RunResult;

/**
 * Nível do armazém: cresce com a experiência (XP) das entregas e não tem teto.
 *
 * <p>Entrega atrasada vale 1 XP, no prazo 2 e expressa 3. Passar do nível L para o L+1 custa
 * 100 × L^1,5 XP. Cada nível acima do primeiro dá +2% de pedidos e +2% no faturamento.
 */
public final class Reputation {

    /** Bônus de pedidos e de faturamento por nível acima do primeiro. */
    public static final double BONUS_PER_LEVEL = 0.02;

    private Reputation() {
    }

    /** XP para ir do nível {@code level} ao seguinte. */
    public static long toNext(int level) {
        return Math.round(100 * Math.pow(level, 1.5));
    }

    /** XP total acumulado ao chegar no nível {@code level} (nível 1 = 0). */
    public static long threshold(int level) {
        long total = 0;
        for (int l = 1; l < level; l++) {
            total += toNext(l);
        }
        return total;
    }

    public static int level(long xp) {
        int level = 1;
        long needed = toNext(level);
        while (xp >= needed) {
            xp -= needed;
            needed = toNext(++level);
        }
        return level;
    }

    /** XP ganho num turno: 1 por entrega, +1 se no prazo, +1 se expressa. */
    public static long xpOf(RunResult result) {
        long express = result.frames().stream()
                .flatMap(f -> f.events().stream())
                .filter(e -> e.type() == RunResult.EventType.EXPRESS)
                .count();
        return result.delivered() + result.onTime() + express;
    }

    /** Multiplicador do nível sobre pedidos e faturamento. */
    public static double multiplier(int level) {
        return 1 + BONUS_PER_LEVEL * (level - 1);
    }
}

package com.armazemautonomo.economy;

/**
 * Filiais (prestígio): depois do pavilhão e de {@value #REQUIRED_EARNINGS} faturados, o jogador pode abrir uma
 * filial nova. Ela começa do zero (dinheiro, melhorias e níveis), mas o código, os contratos, os módulos e o
 * nível do armazém continuam, e todo o faturamento das filiais fechadas vira um multiplicador permanente.
 */
public final class Branch {

    /** Faturamento mínimo da filial atual para abrir a próxima. */
    public static final long REQUIRED_EARNINGS = 50_000;
    /** Melhoria que a filial atual precisa ter. */
    public static final String REQUIRED_UPGRADE = "galpao-3";

    private Branch() {
    }

    /** Multiplicador de prestígio: 1 + 0,1 × √(faturamento acumulado das filiais fechadas ÷ 10.000). */
    public static double multiplier(long banked) {
        return 1 + 0.1 * Math.sqrt(Math.max(0, banked) / 10_000.0);
    }
}

package com.armazemautonomo.economy;

import com.armazemautonomo.sim.RunResult;

/**
 * Nota do turno livre, de C a S.
 *
 * <p>Cada pedido vale até 1,25 ponto: 1 se entregue no prazo (0,5 se atrasado) e +0,25 se expresso.
 * A nota é a fração dos pontos possíveis; S exige ainda todos os pedidos entregues.
 */
public enum ShiftGrade {
    S, A, B, C;

    public static ShiftGrade of(RunResult result) {
        double score = score(result);
        if (score >= 0.9 && result.delivered() == result.totalOrders()) {
            return S;
        }
        if (score >= 0.75) {
            return A;
        }
        return score >= 0.5 ? B : C;
    }

    /** Fração dos pontos possíveis (0 a 1). */
    public static double score(RunResult result) {
        if (result.totalOrders() == 0) {
            return 0;
        }
        int late = result.delivered() - result.onTime();
        double points = result.onTime() + 0.5 * late + 0.25 * result.count(RunResult.EventType.EXPRESS);
        return points / (1.25 * result.totalOrders());
    }
}

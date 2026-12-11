package com.armazemautonomo.economy;

import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;

import java.util.Random;

/**
 * Meta opcional de um turno livre: um desafio extra, sorteado com o turno, que paga um bônus.
 * Dá motivo para melhorar um código que já funciona.
 *
 * @param target tick limite (ALL_BY_TICK) ou quantidade mínima (NO_COLLISIONS, EXPRESS)
 */
public record ShiftGoal(Kind kind, String text, long reward, int target) {

    public enum Kind { ALL_BY_TICK, ALL_ON_TIME, NO_COLLISIONS, EXPRESS }

    /** A meta do turno {@code shift}: a mesma na prévia e na hora de pagar. */
    public static ShiftGoal forShift(Scenario scenario, long playerSeed, int shift) {
        Random random = new Random(playerSeed * 977 + shift * 13L + 5);
        int total = scenario.orders().size();
        long reward = Math.max(10, Math.round(scenario.orders().stream()
                .mapToInt(o -> (o.golden() ? o.value() / WarehouseBuilder.GOLDEN_MULTIPLIER : o.value()) / o.quantity())
                .sum() * 0.25));
        Kind kind = Kind.values()[random.nextInt(Kind.values().length)];
        return switch (kind) {
            case ALL_BY_TICK -> {
                int lastArrival = scenario.orders().getLast().arrival();
                int trip = scenario.floor().width() + scenario.floor().height();
                int target = Math.min(scenario.maxTicks() - 1, lastArrival + 2 * trip);
                yield new ShiftGoal(kind, "Entregar todos os pedidos até o tick " + target, reward, target);
            }
            case ALL_ON_TIME -> new ShiftGoal(kind, "Entregar todos os pedidos dentro do prazo", reward, total);
            case NO_COLLISIONS -> {
                int target = (total + 1) / 2;
                yield new ShiftGoal(kind, "Nenhuma batida (em parede ou robô) e pelo menos %d entregas".formatted(target),
                        reward, target);
            }
            case EXPRESS -> {
                int target = Math.max(1, (int) Math.ceil(total * 0.6));
                yield new ShiftGoal(kind, "Fazer %d entregas expressas (até a metade do prazo)".formatted(target),
                        reward, target);
            }
        };
    }

    public boolean achieved(RunResult result) {
        if (result.status() != RunResult.Status.FINISHED) {
            return false;
        }
        return switch (kind) {
            case ALL_BY_TICK -> result.delivered() == result.totalOrders() && result.ticks() <= target;
            case ALL_ON_TIME -> result.onTime() == result.totalOrders();
            case NO_COLLISIONS -> result.delivered() >= target && count(result, RunResult.EventType.BUMP,
                    RunResult.EventType.BLOCKED) == 0;
            case EXPRESS -> count(result, RunResult.EventType.EXPRESS) >= target;
        };
    }

    private static long count(RunResult result, RunResult.EventType... types) {
        var set = java.util.EnumSet.noneOf(RunResult.EventType.class);
        set.addAll(java.util.List.of(types));
        return result.frames().stream().flatMap(f -> f.events().stream()).filter(e -> set.contains(e.type())).count();
    }
}

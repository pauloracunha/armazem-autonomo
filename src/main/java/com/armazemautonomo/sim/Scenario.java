package com.armazemautonomo.sim;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Um turno a simular: planta, pedidos (com chegada, prazo e valor) e duração.
 */
public record Scenario(Floor floor, List<Order> orders, int maxTicks, Rules rules, boolean runToEnd) {

    public Scenario(Floor floor, List<Order> orders, int maxTicks, Rules rules) {
        this(floor, orders, maxTicks, rules, false);
    }

    /**
     * Regras do cenário: facilidades dos primeiros contratos e mecânicas do turno livre.
     *
     * @param startHolding   item que os robôs já carregam no início (ou nulo)
     * @param autoDeliver    entrega sozinho ao pisar na doca carregando um item pedido
     * @param earlyBonus     paga {@link #EARLY_BONUS_TICKS} por tick que sobrar quando tudo for entregue (turno livre)
     * @param stockCapacity  unidades em cada estante no início (0 = estoque infinito)
     * @param restockTicks   a cada tantos ticks, cada estante abaixo da capacidade recebe 1 unidade
     * @param carryCapacity  quantos itens um robô carrega ao mesmo tempo
     * @param latePercent    quanto do valor uma entrega atrasada paga
     * @param expressPercent bônus de entrega expressa, em % do valor
     * @param combo          entregas seguidas sem batida pagam um bônus crescente (turno livre)
     * @param mutators       regras extras da filial (mão única, quebra, …)
     * @param seed           semente dos sorteios da simulação (quebras e escorregões)
     */
    public record Rules(String startHolding, boolean autoDeliver, boolean earlyBonus, int stockCapacity,
                        int restockTicks, int carryCapacity, int latePercent, int expressPercent, boolean combo,
                        Set<Mutator> mutators, long seed) {
        public static final Rules NORMAL = new Rules(null, false, false);
        public static final Rules SHIFT = new Rules(null, false, true);

        public Rules(String startHolding, boolean autoDeliver) {
            this(startHolding, autoDeliver, false);
        }

        public Rules(String startHolding, boolean autoDeliver, boolean earlyBonus) {
            this(startHolding, autoDeliver, earlyBonus, 0, 0, 1, 50, 50);
        }

        public Rules(String startHolding, boolean autoDeliver, boolean earlyBonus, int stockCapacity,
                     int restockTicks, int carryCapacity, int latePercent, int expressPercent) {
            this(startHolding, autoDeliver, earlyBonus, stockCapacity, restockTicks, carryCapacity, latePercent,
                    expressPercent, false);
        }

        public Rules(String startHolding, boolean autoDeliver, boolean earlyBonus, int stockCapacity,
                     int restockTicks, int carryCapacity, int latePercent, int expressPercent, boolean combo) {
            this(startHolding, autoDeliver, earlyBonus, stockCapacity, restockTicks, carryCapacity, latePercent,
                    expressPercent, combo, Set.of(), 0);
        }

        public boolean has(Mutator mutator) {
            return mutators.contains(mutator);
        }

        public Rules {
            if (stockCapacity < 0 || carryCapacity < 1 || (stockCapacity > 0 && restockTicks <= 0)) {
                throw new IllegalArgumentException("Regras inválidas");
            }
            mutators = mutators == null || mutators.isEmpty() ? Set.of() : Set.copyOf(java.util.EnumSet.copyOf(mutators));
        }

        public boolean limitedStock() {
            return stockCapacity > 0;
        }
    }

    /** Combo: cada entrega seguida sem batida soma este tanto ao multiplicador, até {@link #COMBO_MAX}. */
    public static final double COMBO_STEP = 0.1;
    public static final double COMBO_MAX = 2.0;

    /** Multiplicador da {@code streak}-ésima entrega seguida (a primeira é 1,0×). */
    public static double comboMultiplier(int streak) {
        return Math.min(COMBO_MAX, 1 + COMBO_STEP * (streak - 1));
    }

    /** Bônus de turno completo: $1 a cada tantos ticks que sobraram. */
    public static final int EARLY_BONUS_TICKS = 2;

    public Scenario(Floor floor, List<Order> orders, int maxTicks) {
        this(floor, orders, maxTicks, Rules.NORMAL);
    }

    /**
     * @param arrival  tick em que o pedido aparece para os robôs
     * @param deadline último tick para entregar com valor cheio; depois disso paga uma parte (regras)
     * @param value    valor pago pela entrega no prazo
     * @param golden   pedido dourado: raro, já vem com o valor multiplicado
     * @param quantity unidades do item (pedido composto); só paga quando a última chega
     */
    public record Order(String item, int arrival, int deadline, int value, boolean golden, int quantity) {

        public Order(String item, int arrival, int deadline, int value) {
            this(item, arrival, deadline, value, false);
        }

        public Order(String item, int arrival, int deadline, int value, boolean golden) {
            this(item, arrival, deadline, value, golden, 1);
        }

        /** No prazo paga o valor cheio; atrasado, {@code latePercent}% dele. */
        public int payment(int deliveredAt, int latePercent) {
            return deliveredAt <= deadline ? value : value * latePercent / 100;
        }

        /** Entrega expressa: até a metade do prazo paga {@code expressPercent}% a mais. */
        public int expressBonus(int deliveredAt, int expressPercent) {
            return deliveredAt <= arrival + (deadline - arrival) / 2 ? value * expressPercent / 100 : 0;
        }
    }

    public Scenario {
        if (maxTicks <= 0) {
            throw new IllegalArgumentException("maxTicks deve ser positivo");
        }
        for (Order o : orders) {
            if (o.arrival() < 0 || o.deadline() < o.arrival() || o.value() < 0 || o.quantity() < 1) {
                throw new IllegalArgumentException("Pedido inválido: " + o);
            }
            if (!floor.shelves().containsValue(o.item())) {
                throw new IllegalArgumentException("Pedido de '" + o.item() + "' sem estante na planta");
            }
        }
        orders = orders.stream().sorted(Comparator.comparingInt(Order::arrival)).toList();
        rules = rules == null ? Rules.NORMAL : rules;
    }
}

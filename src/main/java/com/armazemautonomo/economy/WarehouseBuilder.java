package com.armazemautonomo.economy;

import com.armazemautonomo.sim.Floor;
import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.sim.FloorPlanParser;
import com.armazemautonomo.sim.Scenario;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Monta o armazém e o turno a partir das melhorias compradas.
 *
 * <p>Os pedidos de cada turno vêm de um {@link Random} com semente fixa (jogador + número do turno):
 * o cliente pode ver a planta antes de rodar, e o servidor recalcula tudo na hora de pagar.
 */
public final class WarehouseBuilder {

    /**
     * Plantas por nível de galpão. 1-4: vaga principal de cada produto; s: estante extra (sempre),
     * x: estante do corredor (estantes-1), y: porta-paletes (estantes-2). As extras repetem os produtos
     * à venda, em rodízio. D/E/F: docas 1, 2 e 3; R: vagas de robô.
     * Todo corredor tem pelo menos 2 casas de largura, para os robôs poderem se desviar.
     */
    private static final List<List<String>> PLANS = List.of(
            List.of(
                    "########",
                    "#.1.2..#",
                    "#......#",
                    "#......#",
                    "#DRRRRE#",
                    "########"),
            List.of(
                    "############",
                    "#.1..2..3..#",
                    "#..........#",
                    "#..s####x..#",
                    "#..........#",
                    "#..x....s..#",
                    "#DRRRR....E#",
                    "############"),
            List.of(
                    "################",
                    "#.1..2...3..4..#",
                    "#..ss..xx..ss.F#",
                    "#..##..##..##..#",
                    "#...yyy..yyy...#",
                    "#..xx..ss..xx..#",
                    "#..##..##..##..#",
                    "#..............#",
                    "#DRRRR........E#",
                    "################"));

    /**
     * Planta do nível {@code sizeLevel}: as três primeiras são desenhadas à mão; do 4 em diante são geradas,
     * cada uma 4 colunas e 2 linhas maior que a anterior (20×12, 24×14, …), sem teto.
     */
    static List<String> plan(int sizeLevel) {
        return sizeLevel <= PLANS.size() ? PLANS.get(sizeLevel - 1) : generated(sizeLevel - PLANS.size());
    }

    /**
     * Galpão gerado da expansão {@code k} (k ≥ 1). Blocos de 2 estantes com 2 paredes embaixo, separados por
     * corredores de 2 casas nas duas direções; a linha de cima guarda as vagas principais dos produtos e a de
     * baixo, as docas e as vagas de robô. G: doca que todo galpão gerado tem.
     */
    static List<String> generated(int k) {
        int width = 16 + 4 * k;
        int height = 10 + 2 * k;
        char[][] grid = new char[height][width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean border = x == 0 || y == 0 || x == width - 1 || y == height - 1;
                grid[y][x] = border ? '#' : '.';
            }
        }
        // estantes: colunas 3-4, 7-8, …; linhas em ciclos de 3 (estantes, paredes, corredor)
        for (int y = 2; y <= height - 4; y++) {
            for (int x = 1; x <= width - 2; x++) {
                boolean rack = (x - 1) % 4 >= 2;
                int phase = (y - 2) % 3;
                if (rack && phase == 0) {
                    grid[y][x] = 's';
                } else if (rack && phase == 1 && y < height - 4) {
                    grid[y][x] = '#';
                }
            }
        }
        // vagas principais dos produtos, como no pavilhão
        int[] slots = {2, 5, 9, 12};
        for (int i = 0; i < slots.length; i++) {
            grid[1][slots[i]] = (char) ('1' + i);
        }
        grid[2][width - 2] = 'F';
        int bottom = height - 2;
        grid[bottom][1] = 'D';
        grid[bottom][width - 2] = 'E';
        int robotSlots = 4 + 2 * k;
        for (int i = 0; i < robotSlots; i++) {
            grid[bottom][2 + i] = 'R';
        }
        // uma doca a mais por expansão, espalhadas pela parede de baixo depois das vagas de robô
        int start = 2 + robotSlots;
        int span = width - 2 - start;
        for (int j = 1; j <= k; j++) {
            grid[bottom][start + j * span / (k + 1)] = 'G';
        }
        List<String> rows = new ArrayList<>();
        for (char[] row : grid) {
            rows.add(new String(row));
        }
        return rows;
    }

    /** Itens na ordem das vagas de estante, com o valor base de cada entrega. */
    private static final List<Product> PRODUCTS = List.of(
            new Product("caixa", null, 10),
            new Product("chip", "linha-chip", 18),
            new Product("tela", "linha-tela", 30),
            new Product("bateria", "linha-bateria", 50));

    private static final int BASE_TICKS = 120;
    private static final int LONG_TICKS = 200;
    private static final int BASE_ORDERS = 8;
    /** Estoque de cada estante no turno livre e o ritmo de reposição (1 unidade a cada N ticks). */
    private static final int BASE_STOCK = 4;
    private static final int BIG_STOCK = 8;
    private static final int BASE_RESTOCK = 6;
    private static final int FAST_RESTOCK = 3;

    private record Product(String item, String upgrade, int value) { }

    /**
     * Números do armazém, exibidos no painel do jogador.
     *
     * @param shelves       estantes na planta
     * @param stockCapacity unidades por estante; {@code restockTicks}: 1 unidade a cada tantos ticks
     * @param carry         itens que cada robô carrega
     * @param latePercent   quanto paga uma entrega atrasada; {@code expressPercent}: bônus da expressa
     */
    public record Stats(int robots, int docks, int sizeLevel, int width, int height, List<String> items,
                        int maxTicks, int orders, int deadlineWindow, double valueMultiplier, Set<String> modules,
                        int shelves, int stockCapacity, int restockTicks, int carry, int latePercent,
                        int expressPercent, int reputation, double payoutMultiplier, int robotSlots,
                        List<String> mutators, int mutatorBonusPercent, double prestige) {

        /** Bônus sobre o faturamento do turno, em %, somando Marca forte e o nível do armazém. */
        public int payoutBonusPercent() {
            return (int) Math.round((payoutMultiplier - 1) * 100);
        }
    }

    /**
     * Tudo o que muda o armazém: melhorias únicas compradas, níveis das contínuas, nível do armazém e, da
     * filial, os mutadores ligados e o multiplicador de prestígio. {@code learned} são módulos cujas funções
     * ficam liberadas no código mesmo sem a melhoria (aprendidas numa filial anterior).
     */
    public record Holdings(Set<String> owned, Map<String, Integer> levels, int reputation, Set<Mutator> mutators,
                           double prestige, Set<String> learned) {

        public Holdings {
            owned = Set.copyOf(owned);
            levels = Map.copyOf(levels);
            mutators = Set.copyOf(mutators);
            learned = Set.copyOf(learned);
        }

        public Holdings(Set<String> owned, Map<String, Integer> levels, int reputation, Set<Mutator> mutators,
                        double prestige) {
            this(owned, levels, reputation, mutators, prestige, Set.of());
        }

        public Holdings(Set<String> owned, Map<String, Integer> levels, int reputation) {
            this(owned, levels, reputation, Set.of(), 1.0);
        }

        public static Holdings of(Set<String> owned) {
            return new Holdings(owned, Map.of(), 1);
        }

        public int level(String upgradeId) {
            return levels.getOrDefault(upgradeId, 0);
        }
    }

    private WarehouseBuilder() {
    }

    public static Stats stats(Set<String> owned) {
        return stats(Holdings.of(owned));
    }

    public static Stats stats(Holdings holdings) {
        Set<String> owned = holdings.owned();
        double reputation = Reputation.multiplier(holdings.reputation());
        int sizeLevel = 1 + count(owned, "galpao-2", "galpao-3");
        if (owned.contains("galpao-3")) {
            sizeLevel += holdings.level(UpgradeCatalog.WAREHOUSE_PLUS);
        }
        List<String> plan = plan(sizeLevel);
        int robotSlots = countChars(plan, 'R');
        int robots = Math.min(robotSlots,
                1 + count(owned, "robo-2", "robo-3", "robo-4") + holdings.level(UpgradeCatalog.ROBOT_PLUS));
        int docks = 1 + count(owned, "doca-2", "doca-3") + countChars(plan, 'G');
        int carry = 1 + count(owned, "garra-2", "garra-3");
        int racks = count(owned, "estantes-1", "estantes-2");
        List<String> items = PRODUCTS.stream()
                .filter(p -> p.upgrade() == null || owned.contains(p.upgrade()))
                .map(Product::item)
                .limit(slots(plan))
                .toList();
        int maxTicks = owned.contains("turno-longo") ? LONG_TICKS : BASE_TICKS;
        double demand = (owned.contains("demanda-alta") ? 1.3 : 1.0)
                * (1 + 0.02 * holdings.level(UpgradeCatalog.DEMAND_PLUS)) * reputation;
        // a demanda acompanha a capacidade: mais robôs, docas e galpão maior atraem mais clientes
        double capacity = 1 + 0.3 * (robots - 1) + 0.15 * (docks - 1) + 0.1 * (sizeLevel - 1)
                + 0.15 * (carry - 1) + 0.05 * racks;
        int orders = (int) Math.round(BASE_ORDERS * demand * capacity * maxTicks / BASE_TICKS);
        int width = plan.getFirst().length();
        int height = plan.size();
        // galpão maior, caminhos mais longos: o prazo cresce junto
        int window = (int) Math.round((20 + 3 * (width + height))
                * (1 + 0.02 * holdings.level(UpgradeCatalog.DEADLINE_PLUS)));
        boolean premium = owned.contains("contrato-premium");
        if (premium) {
            window = (int) Math.round(window * 0.7);
        }
        Set<String> modules = new java.util.HashSet<>(owned.stream()
                .filter(com.armazemautonomo.sim.Simulation.MODULES::containsKey).toList());
        if (holdings.mutators().contains(Mutator.BREAKDOWN)) {
            modules.add(com.armazemautonomo.sim.Simulation.MAINTENANCE);
        }
        if (holdings.mutators().contains(Mutator.COMPOSITE)) {
            modules.add(com.armazemautonomo.sim.Simulation.COMPOSITE_ORDERS);
        }
        // funções já aprendidas em outra filial: compilam, e sem a melhoria respondem o neutro
        modules.addAll(holdings.learned());
        int mutatorBonus = Mutator.bonusOf(holdings.mutators());
        List<String> mutatorIds = java.util.Arrays.stream(Mutator.values())
                .filter(holdings.mutators()::contains).map(Mutator::id).toList();
        int shelves = (int) String.join("", plan).chars().filter(c -> isShelf((char) c, owned, items.size())).count();
        return new Stats(robots, docks, sizeLevel, width, height, items, maxTicks, orders, window,
                premium ? 1.5 : 1.0, Set.copyOf(modules), shelves,
                (owned.contains("estoque-2") ? BIG_STOCK : BASE_STOCK) + holdings.level(UpgradeCatalog.STOCK_PLUS),
                owned.contains("reposicao") ? FAST_RESTOCK : BASE_RESTOCK,
                carry, owned.contains("cliente-fiel") ? 75 : 50, owned.contains("frete-expresso") ? 100 : 50,
                holdings.reputation(), (1 + 0.03 * holdings.level(UpgradeCatalog.VALUE_PLUS)) * reputation
                        * holdings.prestige() * (1 + mutatorBonus / 100.0),
                robotSlots, mutatorIds, mutatorBonus, holdings.prestige());
    }

    /** A vaga {@code c} da planta vira estante com estas melhorias? */
    private static boolean isShelf(char c, Set<String> owned, int items) {
        return switch (c) {
            case '1', '2', '3', '4' -> c - '1' < items;
            case 's' -> true;
            case 'x' -> owned.contains("estantes-1");
            case 'y' -> owned.contains("estantes-2");
            default -> false;
        };
    }

    public static Floor floor(Set<String> owned) {
        return floor(Holdings.of(owned));
    }

    public static Floor floor(Holdings holdings) {
        Set<String> owned = holdings.owned();
        Stats stats = stats(holdings);
        List<String> plan = plan(stats.sizeLevel());
        Map<Character, String> legend = new HashMap<>();
        List<String> rows = new ArrayList<>();
        List<String> items = stats.items();
        for (int i = 0; i < items.size(); i++) {
            legend.put((char) ('a' + i), items.get(i));
        }
        int robotsPlaced = 0;
        int extraShelves = 0;
        for (String row : plan) {
            StringBuilder sb = new StringBuilder();
            for (char c : row.toCharArray()) {
                if (c >= '1' && c <= '4' || c == 's' || c == 'x' || c == 'y') {
                    if (!isShelf(c, owned, items.size())) {
                        sb.append('.');
                    } else if (c >= '1' && c <= '4') {
                        sb.append((char) ('a' + c - '1'));
                    } else {
                        // estantes extras repetem os produtos à venda, em rodízio
                        sb.append((char) ('a' + extraShelves++ % items.size()));
                    }
                } else if (c == 'G') {
                    sb.append('D');
                } else if (c == 'E') {
                    sb.append(owned.contains("doca-2") ? 'D' : '.');
                } else if (c == 'F') {
                    sb.append(owned.contains("doca-3") ? 'D' : '.');
                } else if (c == 'R') {
                    sb.append(robotsPlaced++ < stats.robots() ? 'R' : '.');
                } else {
                    sb.append(c);
                }
            }
            rows.add(sb.toString());
        }
        return FloorPlanParser.parse("galpao-" + stats.sizeLevel(), rows, legend);
    }

    /** Chance de um pedido ser urgente: metade do prazo, o dobro do valor. */
    static final double URGENT_CHANCE = 0.15;
    /** Chance de um pedido ser dourado, e quanto ele vale a mais. */
    static final double GOLDEN_CHANCE = 0.02;
    static final int GOLDEN_MULTIPLIER = 10;
    /** Com o mutador Pedido composto, chance de um pedido pedir 2 ou 3 unidades. */
    static final double COMPOSITE_CHANCE = 0.35;

    /**
     * O turno de número {@code shift} para este jogador. Cada turno é diferente: quantidade de pedidos
     * (±1), chegadas em rajadas aleatórias e pedidos urgentes.
     */
    public static Scenario scenario(Set<String> owned, long playerSeed, int shift) {
        return scenario(Holdings.of(owned), playerSeed, shift);
    }

    public static Scenario scenario(Holdings holdings, long playerSeed, int shift) {
        Set<String> owned = holdings.owned();
        Stats stats = stats(holdings);
        Random random = new Random(playerSeed * 31 + shift);
        int spread = (int) (stats.maxTicks() * 0.65);
        int count = Math.max(1, stats.orders() + random.nextInt(3) - 1);
        List<Integer> arrivals = new ArrayList<>();
        arrivals.add(0);
        for (int i = 1; i < count; i++) {
            arrivals.add(random.nextInt(spread + 1));
        }
        arrivals.sort(null);
        List<Scenario.Order> orders = new ArrayList<>();
        // sorteios próprios: dourados e compostos não mudam a sequência dos demais pedidos
        Random gold = new Random(playerSeed * 131 + shift * 7L + 3);
        Random composite = new Random(playerSeed * 173 + shift * 11L + 5);
        boolean composites = holdings.mutators().contains(Mutator.COMPOSITE);
        for (int arrival : arrivals) {
            Product product = pick(random, stats.items());
            int value = (int) Math.round(product.value() * stats.valueMultiplier());
            int window = stats.deadlineWindow();
            if (arrival > 0 && random.nextDouble() < URGENT_CHANCE) {
                value *= 2;
                window /= 2;
            }
            boolean golden = gold.nextDouble() < GOLDEN_CHANCE;
            if (golden) {
                value *= GOLDEN_MULTIPLIER;
            }
            int quantity = composites && composite.nextDouble() < COMPOSITE_CHANCE ? 2 + composite.nextInt(2) : 1;
            orders.add(new Scenario.Order(product.item(), arrival, arrival + window, value * quantity, golden,
                    quantity));
        }
        var rules = new Scenario.Rules(null, false, true, stats.stockCapacity(), stats.restockTicks(), stats.carry(),
                stats.latePercent(), stats.expressPercent(), true, holdings.mutators(), playerSeed * 31 + shift);
        return new Scenario(floor(holdings), orders, stats.maxTicks(), rules);
    }

    /** Produtos mais novos (mais caros) aparecem com menos frequência. */
    private static Product pick(Random random, List<String> items) {
        int total = 0;
        for (int i = 0; i < items.size(); i++) {
            total += items.size() - i + 1;
        }
        int roll = random.nextInt(total);
        for (int i = 0; i < items.size(); i++) {
            roll -= items.size() - i + 1;
            if (roll < 0) {
                return product(items.get(i));
            }
        }
        return product(items.getLast());
    }

    private static Product product(String item) {
        return PRODUCTS.stream().filter(p -> p.item().equals(item)).findFirst().orElseThrow();
    }

    private static int slots(List<String> plan) {
        return (int) String.join("", plan).chars().filter(c -> c >= '1' && c <= '4').count();
    }

    private static int countChars(List<String> plan, char c) {
        return (int) String.join("", plan).chars().filter(ch -> ch == c).count();
    }

    private static int count(Set<String> owned, String... ids) {
        int n = 0;
        for (String id : ids) {
            if (owned.contains(id)) {
                n++;
            }
        }
        return n;
    }
}

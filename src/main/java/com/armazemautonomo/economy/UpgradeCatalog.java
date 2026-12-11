package com.armazemautonomo.economy;

import com.armazemautonomo.economy.Upgrade.Category;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A árvore de melhorias inteira. Os efeitos de cada nó são aplicados por {@link WarehouseBuilder}. */
public final class UpgradeCatalog {

    /** Ids das melhorias contínuas, usados por {@link WarehouseBuilder}. */
    public static final String STOCK_PLUS = "estoque-plus";
    public static final String VALUE_PLUS = "valor-plus";
    public static final String DEADLINE_PLUS = "prazo-plus";
    public static final String DEMAND_PLUS = "demanda-plus";
    public static final String WAREHOUSE_PLUS = "galpao-plus";
    public static final String ROBOT_PLUS = "robo-plus";

    private static final Map<String, Upgrade> ALL = new LinkedHashMap<>();

    static {
        // frota
        add("robo-2", Category.FROTA, "Segundo robô", "Mais um robô nos turnos livres, com a sua própria aba de código.", 150, "c13");
        add("robo-3", Category.FROTA, "Terceiro robô", "Frota de três. Cuidado com engarrafamentos nos corredores.", 1000, "robo-2", "galpao-2", "c14");
        add("robo-4", Category.FROTA, "Quarto robô", "Frota de quatro.", 3200, "robo-3", "galpao-3");
        add("garra-2", Category.FROTA, "Caçamba dupla", "Cada robô carrega 2 itens: atenda dois pedidos numa viagem só. drop() entrega tudo que tiver pedido. Libera cargo_count() e cargo(i).", 900, "c11", "galpao-2");
        add("garra-3", Category.FROTA, "Caçamba tripla", "Três itens por viagem. Rende mais nos galpões grandes, onde a ida até a doca é longa.", 2600, "garra-2", "galpao-3");
        // galpão
        add("galpao-2", Category.GALPAO, "Ampliação: ala leste", "O galpão cresce para 12×8, com uma ilha de paredes no meio e estantes extras dos produtos que você já vende.", 350, "c10");
        add("galpao-3", Category.GALPAO, "Ampliação: pavilhão", "Galpão 16×10 com corredores de estantes. Os mesmos produtos ficam em vários pontos: escolher a estante certa encurta a viagem.", 2000, "galpao-2");
        add("estoque-2", Category.GALPAO, "Estoque reforçado", "Cada estante guarda 8 unidades em vez de 4. Menos pick() falhando em estante vazia quando a frota cresce.", 300, "galpao-2");
        add("reposicao", Category.GALPAO, "Reposição rápida", "As estantes recebem 1 unidade a cada 3 ticks em vez de 6.", 800, "estoque-2");
        add("estantes-1", Category.GALPAO, "Corredor de estantes", "Mais estantes no meio do galpão, repetindo os produtos. Mais estoque e caminhos mais curtos para quem procura a estante mais perto.", 400, "galpao-2");
        add("estantes-2", Category.GALPAO, "Porta-paletes", "Uma fileira inteira de estantes perto das docas no pavilhão.", 1500, "estantes-1", "galpao-3");
        add("doca-2", Category.GALPAO, "Segunda doca", "Doca extra no canto leste. dock_x()/dock_y() apontam para a mais próxima.", 450, "galpao-2");
        add("doca-3", Category.GALPAO, "Terceira doca", "Doca no alto da parede leste do pavilhão, perto das estantes do fundo.", 1800, "doca-2", "galpao-3");
        // produtos
        add("linha-chip", Category.PRODUTOS, "Linha de chips", "Novo produto: chip. Vale $18 por entrega (caixa vale $10).", 120, "c08");
        add("linha-tela", Category.PRODUTOS, "Linha de telas", "Novo produto: tela. Vale $30 por entrega.", 700, "linha-chip", "galpao-2");
        add("linha-bateria", Category.PRODUTOS, "Linha de baterias", "Novo produto: bateria. Vale $50 por entrega.", 2400, "linha-tela", "galpao-3");
        // operação
        add("turno-longo", Category.OPERACAO, "Turno estendido", "Turno de 200 ticks em vez de 120, com mais pedidos.", 250, "c06");
        add("cliente-fiel", Category.OPERACAO, "Clientes fiéis", "Entrega atrasada paga 75% do valor em vez de 50%.", 400, "turno-longo");
        add("demanda-alta", Category.OPERACAO, "Equipe comercial", "+30% de pedidos por turno.", 550, "robo-2");
        add("frete-expresso", Category.OPERACAO, "Frete expresso", "Entrega expressa (até a metade do prazo) paga +100% em vez de +50%.", 900, "scanner");
        add("contrato-premium", Category.OPERACAO, "Contratos premium", "Todo pedido paga 50% a mais, mas os prazos ficam 30% mais curtos.", 1200, "scanner");
        // módulos (liberam funções novas na linguagem)
        add("scanner", Category.MODULOS, "Scanner de pedidos", "Libera order_deadline(i) e order_value(i): priorize o que vence antes ou paga mais.", 180, "c09");
        add("inventario", Category.MODULOS, "Mapa de estoque", "Libera stock(x, y), nearest_x(item) e nearest_y(item): a estante do item mais perto que ainda tem estoque.", 500, "galpao-2");
        add("gps", Category.MODULOS, "Navegação GPS", "Libera path_dir(x, y): a direção do primeiro passo do menor caminho até (x, y).", 600, "c12");
        add("despacho", Category.MODULOS, "Central de despacho", "Libera claim(i) e claimed(i): um robô reserva o pedido i; pedido reservado só é entregue por quem reservou.", 700, "robo-2");
        add("radar", Category.MODULOS, "Radar de frota", "Libera robot_x(i) e robot_y(i): onde estão os outros robôs.", 800, "robo-2");
        // contínuas: compráveis para sempre, cada nível 15% mais caro que o anterior
        repeatable(STOCK_PLUS, "Prateleiras altas", "+1 unidade em cada estante, por nível.", 200, "estoque-2");
        repeatable(VALUE_PLUS, "Marca forte", "+3% no faturamento de cada turno, por nível.", 250, "cliente-fiel");
        repeatable(DEADLINE_PLUS, "Logística negociada", "+2% de prazo em todos os pedidos, por nível.", 200, "turno-longo");
        repeatable(DEMAND_PLUS, "Marketing", "+2% de pedidos por turno, por nível.", 350, "demanda-alta");
        repeatable(WAREHOUSE_PLUS, "Expansão do galpão", "O galpão cresce 4 colunas e 2 linhas, com mais estantes, "
                + "2 vagas de robô e uma doca a mais por nível. Caminhos mais longos: o prazo cresce junto.",
                6000, 1.8, "galpao-3", "estantes-2");
        repeatable(ROBOT_PLUS, "Robô extra", "Mais um robô na frota, por nível. Precisa de vaga: amplie o galpão "
                + "quando as vagas acabarem.", 4000, 1.4, "robo-4");
    }

    private static void repeatable(String id, String name, String description, long cost, String... requires) {
        repeatable(id, name, description, cost, Upgrade.GROWTH, requires);
    }

    private static void repeatable(String id, String name, String description, long cost, double growth,
                                   String... requires) {
        ALL.put(id, new Upgrade(id, Category.CONTINUAS, name, description, cost, List.of(requires), true, growth));
    }

    private UpgradeCatalog() {
    }

    private static void add(String id, Category category, String name, String description, long cost, String... requires) {
        ALL.put(id, new Upgrade(id, category, name, description, cost, List.of(requires)));
    }

    public static Collection<Upgrade> all() {
        return ALL.values();
    }

    public static Optional<Upgrade> find(String id) {
        return Optional.ofNullable(ALL.get(id));
    }

    /** {@code done}: melhorias compradas e contratos concluídos (os requisitos podem ser de ambos). */
    public static boolean requirementsMet(Upgrade upgrade, Set<String> done) {
        return done.containsAll(upgrade.requires());
    }

    /** Nome legível de um requisito: melhoria ou contrato. */
    public static String requirementName(String id) {
        return find(id).map(Upgrade::name)
                .or(() -> Curriculum.find(id).map(c -> "Contrato %d: %s".formatted(c.number(), c.title())))
                .orElse(id);
    }
}

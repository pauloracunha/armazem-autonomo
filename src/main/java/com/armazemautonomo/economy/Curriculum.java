package com.armazemautonomo.economy;

import com.armazemautonomo.economy.Contract.Arrival;
import com.armazemautonomo.lang.Vocabulary;
import com.armazemautonomo.sim.Scenario;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * A trilha de contratos guiados. Cada contrato ensina um conceito; funções e palavras da linguagem só
 * ficam disponíveis a partir do contrato que as ensina.
 */
public final class Curriculum {

    /** Contrato a partir do qual os turnos livres (economia) ficam disponíveis. */
    public static final String FREE_SHIFTS = "c06";
    /** Contrato que apresenta a aba Comum (código compartilhado entre robôs). */
    public static final String COMMON_TAB = "c13";

    private static final Map<String, Contract> CONTRACTS = new LinkedHashMap<>();
    /** Palavra ou função → contrato que a ensina. */
    private static final Map<String, Contract> TAUGHT_BY = new LinkedHashMap<>();

    static {
        add("c01", "Primeiro passo",
                "Leve a caixa até a doca listrada.",
                List.of("O robô obedece a comandos, um por linha, de cima para baixo. Cada move anda uma casa e gasta um tick.",
                        "Hoje ele já está segurando a caixa e entrega sozinho quando pisa na doca. Só falta andar até lá: ela fica 4 casas a leste."),
                """
                        move(east)
                        move(east)""",
                List.of("move", "east"),
                "Conte as casas entre o robô e a doca usando a régua azul (x).",
                """
                        // Anda uma casa para leste:
                        move(east)
                        """,
                5,
                List.of("########",
                        "#a.....#",
                        "#R...D.#",
                        "########"),
                List.of(new Arrival("caixa", 0)), 30, new Scenario.Rules("caixa", true));

        add("c02", "Pegar na estante",
                "Pegue a caixa na estante e leve até a doca.",
                List.of("Agora o robô começa de mãos vazias. Para pegar um item, pare em cima da estante e chame pick().",
                        "A entrega ainda é automática ao chegar na doca."),
                """
                        move(east)
                        pick()""",
                List.of("pick"),
                "A estante está no caminho até a doca: pare nela, pegue, e continue.",
                """
                        move(east)
                        move(east)
                        // pegue a caixa aqui
                        """,
                5,
                List.of("#########",
                        "#R.a...D#",
                        "#########"),
                List.of(new Arrival("caixa", 0)), 30, new Scenario.Rules(null, true));

        add("c03", "Entregar",
                "Busque a caixa e entregue com drop().",
                List.of("Acabou a entrega automática: na doca, chame drop() para entregar o item ao cliente.",
                        "drop() só funciona em cima da doca e com um item na mão."),
                """
                        pick()
                        move(east)
                        drop()""",
                List.of("drop"),
                "A sequência é sempre: andar até a estante, pick(), andar até a doca, drop().",
                """
                        // Ande até a estante, pegue, ande até a doca e entregue.
                        """,
                5,
                List.of("##########",
                        "#R..a...D#",
                        "##########"),
                List.of(new Arrival("caixa", 0)), 40, Scenario.Rules.NORMAL);

        add("c04", "Ida e volta",
                "A doca fica atrás do robô. Busque a caixa e volte.",
                List.of("Nova direção: west anda para oeste (para a esquerda na régua x).",
                        "Agora o robô precisa ir num sentido para pegar e voltar no outro para entregar."),
                """
                        move(east)
                        pick()
                        move(west)""",
                List.of("west"),
                "Conte as casas de volta: da estante até a doca são mais casas do que na ida.",
                "",
                5,
                List.of("#########",
                        "#D..R..a#",
                        "#########"),
                List.of(new Arrival("caixa", 0)), 40, Scenario.Rules.NORMAL);

        add("c05", "Norte e sul",
                "A estante fica acima e a doca abaixo. Use as quatro direções.",
                List.of("north sobe e south desce no mapa (régua rosa, y). O y cresce para o sul.",
                        "Combine as direções: primeiro suba até a linha da estante, depois ande para o lado."),
                """
                        move(north)
                        move(east)
                        pick()
                        move(south)""",
                List.of("north", "south"),
                "Passe o mouse no mapa para ver as coordenadas de cada casa.",
                "",
                10,
                List.of("#######",
                        "#..a..#",
                        "#.....#",
                        "#R....#",
                        "#.....#",
                        "#D....#",
                        "#######"),
                List.of(new Arrival("caixa", 0)), 50, Scenario.Rules.NORMAL);

        add("c06", "Repetição",
                "Entregue 8 caixas. Copiar e colar 8 vezes não é o caminho!",
                List.of("while repete um bloco enquanto a condição for verdadeira. Com while true do ... end o bloco repete para sempre.",
                        "Escreva o trajeto de UMA entrega e coloque dentro do while. Termine cada volta no mesmo lugar onde começou, para a próxima volta funcionar.",
                        "O turno acaba sozinho quando todos os pedidos forem entregues. Depois deste contrato você libera os turnos livres, que dão dinheiro."),
                """
                        while true do
                          move(east)
                          pick()
                          move(west)
                          drop()
                        end""",
                List.of("while", "do", "end", "true"),
                "O robô começa ao lado da doca. Depois do drop(), dê um passo de volta para o lugar de partida.",
                """
                        while true do
                          // uma entrega completa aqui
                        end
                        """,
                20,
                List.of("########",
                        "#DR..a.#",
                        "########"),
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0),
                        new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0)),
                120, Scenario.Rules.NORMAL);

        add("c07", "Dois produtos",
                "Os pedidos misturam caixa e chip. Busque o item certo de cada pedido.",
                List.of("order(0) diz qual item o pedido mais antigo quer, por exemplo \"chip\".",
                        "if ... then ... else ... end escolhe um caminho: se a condição for verdadeira roda o primeiro bloco, senão o do else. Compare com ==."),
                """
                        if order(0) == "chip" then
                          // caminho até o chip
                        else
                          // caminho até a caixa
                        end""",
                List.of("if", "then", "else", "order"),
                "Os textos vão entre aspas: \"caixa\" e \"chip\".",
                """
                        while true do
                          if order(0) == "caixa" then
                            // buscar caixa e entregar
                          else
                            // buscar chip e entregar
                          end
                        end
                        """,
                20,
                List.of("#########",
                        "#DR.a.b.#",
                        "#########"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("chip", 0),
                        new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0)),
                120, Scenario.Rules.NORMAL);

        add("c08", "Esperar pedidos",
                "Agora os pedidos chegam aos poucos. Não busque nada antes de o cliente pedir.",
                List.of("order_count() diz quantos pedidos estão esperando agora. wait() fica parado um tick.",
                        "Sem pedido, order(0) não tem item. Se o robô sair buscando algo mesmo assim, pode ficar preso segurando o item errado."),
                """
                        if order_count() == 0 then
                          wait()
                        else
                          // atender order(0)
                        end""",
                List.of("order_count", "wait"),
                "Coloque o if do contrato anterior dentro do else do novo if.",
                "",
                25,
                List.of("#########",
                        "#DR.a.b.#",
                        "#########"),
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 20), new Arrival("caixa", 35),
                        new Arrival("caixa", 50), new Arrival("chip", 65)),
                85, Scenario.Rules.NORMAL);

        add("c09", "Três produtos",
                "Chegou a tela. Guarde o pedido numa variável e escolha entre três caminhos.",
                List.of("let cria uma variável: let item = order(0) guarda o pedido para usar várias vezes.",
                        "elif adiciona mais uma condição ao if. print(valor) escreve no console, ótimo para descobrir o que o robô está pensando."),
                """
                        let item = order(0)
                        print(item)
                        if item == "caixa" then
                          // ...
                        elif item == "chip" then
                          // ...
                        else
                          // tela
                        end""",
                List.of("let", "elif", "print"),
                "Teste por partes: use print para ver qual item chegou em cada tick.",
                "",
                30,
                List.of("###########",
                        "#DR.a.b.c.#",
                        "###########"),
                List.of(new Arrival("tela", 0), new Arrival("caixa", 10), new Arrival("chip", 25),
                        new Arrival("tela", 40), new Arrival("chip", 55), new Arrival("caixa", 70)),
                140, Scenario.Rules.NORMAL);

        add("c10", "Onde estou?",
                "Quatro produtos num galpão de verdade. Pare de contar casas: pergunte ao robô.",
                List.of("x() e y() dizem onde o robô está. shelf_x(item) e shelf_y(item) dizem onde fica a estante do item; dock_x() e dock_y(), a doca.",
                        "Com while e uma comparação (<, >, !=) o robô anda até chegar, seja qual for a distância."),
                """
                        while x() < shelf_x(item) do
                          move(east)
                        end
                        while y() > shelf_y(item) do
                          move(north)
                        end""",
                List.of("x", "y", "shelf_x", "shelf_y", "dock_x", "dock_y"),
                "Para ir até a estante: suba primeiro (y) e depois ande para o lado (x). Para voltar, o contrário.",
                "",
                40,
                List.of("##########",
                        "#.a.b.c.d#",
                        "#........#",
                        "#........#",
                        "#R.......#",
                        "#D.......#",
                        "##########"),
                List.of(new Arrival("bateria", 0), new Arrival("caixa", 10), new Arrival("tela", 25),
                        new Arrival("chip", 40), new Arrival("bateria", 55), new Arrival("caixa", 70)),
                200, Scenario.Rules.NORMAL);

        add("c11", "Funções",
                "Seu código anda até a estante e depois até a doca com loops quase iguais. Escreva uma vez só.",
                List.of("fn cria uma função: um bloco com nome e parâmetros que você chama quantas vezes quiser.",
                        "return devolve um valor e sai da função. Uma função ir(tx, ty) que anda até qualquer ponto serve para a estante e para a doca."),
                """
                        fn ir(tx, ty)
                          while y() > ty do move(north) end
                          while x() < tx do move(east) end
                          // ...
                        end
                        ir(shelf_x(item), shelf_y(item))""",
                List.of("fn", "return"),
                "Funções precisam ser declaradas fora do while, no começo do código.",
                "",
                40,
                List.of("##########",
                        "#.a.b.c.d#",
                        "#........#",
                        "#........#",
                        "#R.......#",
                        "#D.......#",
                        "##########"),
                List.of(new Arrival("chip", 0), new Arrival("tela", 10), new Arrival("bateria", 22),
                        new Arrival("caixa", 34), new Arrival("tela", 46), new Arrival("chip", 58), new Arrival("bateria", 70)),
                220, Scenario.Rules.NORMAL);

        add("c12", "Obstáculos",
                "Uma parede separa as estantes. Só há uma passagem: o robô precisa contornar.",
                List.of("can_move(dir) diz se a casa vizinha está livre. not inverte um valor (true vira false).",
                        "and e or juntam condições. holding() diz o que o robô segura (nil se nada). break sai do while na hora. tick() diz o tick atual."),
                """
                        while y() > ty do
                          if can_move(north) then
                            move(north)
                          else
                            move(east)   // desvia para achar a passagem
                          end
                        end""",
                List.of("can_move", "not", "and", "or", "holding", "break", "false", "nil", "tick"),
                "A passagem fica na ponta leste (x=8). Quem não consegue subir ou descer pode andar para leste até achar o buraco.",
                "",
                50,
                List.of("##########",
                        "#.a.b.c..#",
                        "########.#",
                        "#........#",
                        "#R.......#",
                        "#D.......#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("tela", 15), new Arrival("chip", 30),
                        new Arrival("caixa", 45), new Arrival("tela", 60)),
                240, Scenario.Rules.NORMAL);

        add("c13", "Dois robôs",
                "Um segundo robô entrou na equipe. Sozinho não dá tempo: dividam o trabalho.",
                List.of("Cada robô tem a sua aba (R0, R1) com o código só dele. A aba Comum roda primeiro em todos: coloque lá as funções que os dois usam, como ir().",
                        "robot_id() diz o número do robô e robot_count() quantos são, útil para código no Comum. Cuidado: um robô não atravessa o outro."),
                """
                        // Comum
                        fn ir(tx, ty) ... end
                        // R0: atende caixa e chip
                        // R1: atende tela e bateria""",
                List.of("robot_id", "robot_count"),
                "Divida por produto: cada robô só atende os pedidos dos seus itens. Cada um tem a sua doca.",
                "",
                60,
                List.of("##########",
                        "#.a.b.c.d#",
                        "#........#",
                        "#........#",
                        "#R.....R.#",
                        "#D......D#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("bateria", 0), new Arrival("chip", 10), new Arrival("tela", 10),
                        new Arrival("caixa", 25), new Arrival("bateria", 25), new Arrival("tela", 40), new Arrival("chip", 40),
                        new Arrival("caixa", 55), new Arrival("bateria", 55), new Arrival("chip", 70), new Arrival("tela", 70)),
                150, Scenario.Rules.NORMAL);

        add("c14", "Trânsito",
                "Os dois robôs buscam caixas na mesma estante e cruzam o mesmo corredor. Entreguem as 8 sem travar.",
                List.of("Quando outro robô está na casa da frente, move() não anda e devolve false. Se os dois insistirem, "
                                + "ficam frente a frente para sempre: é um deadlock (travamento).",
                        "A saída é combinar uma prioridade. O robô 0 tem a preferência e só espera com wait(); "
                                + "o robô 1 desvia para a linha vizinha e segue por ela, passando ao lado do outro.",
                        "Nenhum comando novo aqui: é uma técnica, usando o que você já sabe."),
                """
                        fn passo(d)
                          if move(d) then return true end
                          if robot_id() == 0 then
                            wait()
                          elif not move(north) then
                            move(south)
                          end
                          return false
                        end""",
                List.of(),
                "Ande primeiro na horizontal e só depois acerte a linha: assim, depois de desviar, o robô 1 "
                        + "continua pela linha de cima e só desce quando já passou do outro.",
                "",
                70,
                List.of("##########",
                        "#........#",
                        "#DR....Ra#",
                        "#........#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0),
                        new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0)),
                130, Scenario.Rules.NORMAL);

        add("c15", "Listas",
                "Cada estante tem uma caixa só. Guarde onde ficam as quatro e esvazie uma por uma.",
                List.of("Uma lista guarda vários valores em ordem: let estantes = [2, 4, 6, 8]. estantes[0] é o primeiro "
                                + "(2) e estantes[3] o último (8). Também dá para trocar um item: estantes[0] = 3.",
                        "len(lista) diz quantos itens ela tem. Com um contador i e while i < len(estantes), o robô passa "
                                + "por todos os itens, um de cada vez.",
                        "Aqui shelf_x(\"caixa\") aponta sempre a primeira estante, que esvazia logo na primeira entrega."),
                """
                        let estantes = [2, 4, 6, 8]
                        let i = 0
                        while i < len(estantes) do
                          print(estantes[i])
                          i = i + 1
                        end""",
                List.of(Vocabulary.LIST, "len"),
                "As estantes estão na linha y = 1. Depois de cada entrega, passe para a próxima: i = i + 1.",
                "",
                80,
                List.of("##########",
                        "#.a.a.a.a#",
                        "#........#",
                        "#R.......#",
                        "#D.......#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0)),
                100, new Scenario.Rules(null, false, false, 1, 1000, 1, 50, 50));

        add("c16", "Para cada",
                "O robô ganhou uma caçamba para 3 itens. Busque até 3 pedidos por viagem, ou não vai dar tempo.",
                List.of("for item in lista do ... end roda o bloco uma vez para cada item da lista, sem contador. "
                                + "for i in 0..n do ... end conta de 0 até n - 1.",
                        "orders() devolve a fila de pedidos como uma lista, do mais antigo para o mais novo.",
                        "Com a caçamba, pick() empilha até 3 itens e drop() na doca entrega todos os que têm pedido."),
                """
                        for item in orders() do
                          print(item)
                        end
                        for i in 0..3 do
                          print(i)   // 0, 1, 2
                        end""",
                List.of("for", "in", "orders"),
                "Conte quantos itens já pegou na viagem e use break quando chegar a 3.",
                "",
                90,
                List.of("##############",
                        "#DR..a..b..c.#",
                        "##############"),
                List.of(new Arrival("tela", 0), new Arrival("caixa", 0), new Arrival("chip", 0),
                        new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("caixa", 0),
                        new Arrival("caixa", 0), new Arrival("tela", 0), new Arrival("chip", 0)),
                110, new Scenario.Rules(null, false, false, 0, 0, 3, 50, 50));

        add("c17", "Dividir a frota",
                "Três robôs, quatro produtos e o mesmo código para todos. Cada um monta a sua lista de produtos.",
                List.of("push(lista, valor) põe um valor no fim da lista; pop(lista) tira o último e devolve. "
                                + "Comece com uma lista vazia, [], e encha com push.",
                        "Divida os produtos como quem distribui cartas: o 1º vai para o robô 0, o 2º para o 1, o 3º para o 2 "
                                + "e o 4º volta para o robô 0. A variável vez diz de quem é a vez; quando passa do último "
                                + "robô, volta a 0. Cada robô guarda só os produtos da sua vez.",
                        "Depois, cada robô só atende os pedidos de orders() que estão na lista dele."),
                """
                        let produtos = ["caixa", "chip", "tela", "bateria"]
                        let meus = []
                        let vez = 0
                        for p in produtos do
                          if vez == robot_id() then
                            push(meus, p)
                          end
                          vez = vez + 1
                          if vez == robot_count() then
                            vez = 0
                          end
                        end""",
                List.of("push", "pop"),
                "Escreva tudo na aba Comum. Uma função que procura o primeiro pedido da sua lista ajuda: um for dentro "
                        + "de outro for.",
                "",
                100,
                List.of("#############",
                        "#.a.d..b..c.#",
                        "#...........#",
                        "#...........#",
                        "#.R....R..R.#",
                        "#.D....D..D.#",
                        "#############"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 0),
                        new Arrival("bateria", 8), new Arrival("tela", 12), new Arrival("caixa", 16),
                        new Arrival("chip", 24), new Arrival("bateria", 30), new Arrival("tela", 36),
                        new Arrival("caixa", 44), new Arrival("chip", 50), new Arrival("bateria", 56)),
                110, Scenario.Rules.NORMAL);

        add("c18", "Caminho mais curto",
                "As estantes estão no meio de um labirinto. Andar na direção do alvo leva o robô a um beco.",
                List.of("A busca em largura acha o menor caminho: parte do alvo com distância 0, dá 1 aos vizinhos, 2 aos "
                                + "vizinhos deles, e assim por diante. Depois o robô anda sempre para o vizinho de distância menor.",
                        "wall(x, y) diz se a casa é parede; width() e height() dão o tamanho do galpão. Guarde uma distância "
                                + "por casa numa lista só: numere as casas linha por linha, e a casa (x, y) fica na posição "
                                + "y * width() + x.",
                        "remove(lista, i) tira o item i e devolve: remove(fila, 0) atende o primeiro da fila. Cálculos "
                                + "grandes cabem num tick: as operações que o robô não usa acumulam, até 100 mil."),
                """
                        let fila = [[tx, ty]]
                        while len(fila) > 0 do
                          let casa = remove(fila, 0)
                          for d in [[1, 0], [-1, 0], [0, 1], [0, -1]] do
                            let nx = casa[0] + d[0]
                            // ...
                          end
                        end""",
                List.of("remove", "wall", "width", "height"),
                "Faça uma função que devolve a lista de distâncias até (tx, ty) e use-a para escolher cada passo.",
                "",
                150,
                List.of("#############",
                        "#D....#....a#",
                        "####.##.###.#",
                        "#R.....#....#",
                        "#.###.##.##.#",
                        "#...#....#b.#",
                        "#############"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0), new Arrival("chip", 0)),
                220, Scenario.Rules.NORMAL);
    }

    private Curriculum() {
    }

    private static void add(String id, String title, String goal, List<String> lesson, String example, List<String> unlocks,
                            String hint, String starter, long reward, List<String> plan, List<Arrival> orders,
                            int maxTicks, Scenario.Rules rules) {
        Contract c = new Contract(id, CONTRACTS.size() + 1, title, goal, lesson, example.strip(), unlocks, hint,
                starter, reward, plan, orders, maxTicks, rules);
        CONTRACTS.put(id, c);
        for (String word : unlocks) {
            if (TAUGHT_BY.putIfAbsent(word, c) != null) {
                throw new IllegalStateException(word + " ensinado duas vezes");
            }
        }
    }

    public static Collection<Contract> all() {
        return CONTRACTS.values();
    }

    public static Optional<Contract> find(String id) {
        return Optional.ofNullable(CONTRACTS.get(id));
    }

    /** O primeiro contrato ainda não concluído (o atual), se houver. */
    public static Optional<Contract> current(Set<String> completed) {
        return CONTRACTS.values().stream().filter(c -> !completed.contains(c.id())).findFirst();
    }

    /** Palavras e funções liberadas: as dos contratos concluídos e as do contrato atual. */
    public static Set<String> learned(Set<String> completed) {
        Set<String> learned = new HashSet<>();
        for (Contract c : CONTRACTS.values()) {
            if (completed.contains(c.id())) {
                learned.addAll(c.unlocks());
            }
        }
        current(completed).ifPresent(c -> learned.addAll(c.unlocks()));
        return learned;
    }

    public static boolean finished(Set<String> completed) {
        return current(completed).isEmpty();
    }

    /** Mensagem para o que ainda não foi ensinado; nulo se já pode usar (ou se não é controlado aqui). */
    public static Function<String, String> refusal(Set<String> completed) {
        Set<String> learned = learned(completed);
        return word -> {
            Contract teacher = TAUGHT_BY.get(word);
            if (teacher == null || learned.contains(word)) {
                return null;
            }
            return "'%s' ainda não foi ensinado: ele aparece no contrato %d (%s)."
                    .formatted(word, teacher.number(), teacher.title());
        };
    }

    public static Vocabulary vocabulary(Set<String> completed) {
        Function<String, String> refusal = refusal(completed);
        return refusal::apply;
    }

    /** Tudo que a trilha ensina, na ordem (o cliente usa para montar o manual). */
    public static List<String> syllabus() {
        return new ArrayList<>(TAUGHT_BY.keySet());
    }

    public static Optional<Contract> teacherOf(String word) {
        return Optional.ofNullable(TAUGHT_BY.get(word));
    }
}

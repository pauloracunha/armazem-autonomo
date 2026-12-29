package com.armazemautonomo.economy;

import com.armazemautonomo.economy.Contract.Arrival;
import com.armazemautonomo.economy.Contract.Checks;
import com.armazemautonomo.economy.Contract.Rule;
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
    public static final String FREE_SHIFTS = "c20";
    /** Contrato que apresenta a aba Comum (código compartilhado entre robôs). */
    public static final String COMMON_TAB = "c45";

    /** Capítulos da trilha guiada: o último contrato de cada um é o chefão, que dá a medalha. */
    public record Chapter(int number, String title, String badge, String first, String last) { }

    /** Onde um contrato fica no capítulo: posição (1…size) e se é o chefão. */
    public record Place(Chapter chapter, int position, int size) {
        public boolean boss() {
            return position == size;
        }
    }

    private static final List<Chapter> CHAPTERS = List.of(
            new Chapter(1, "Pensar como programador", "Primeira rota", "c01", "c05"),
            new Chapter(2, "Guardar informações", "Conferente", "c06", "c11"),
            new Chapter(3, "Tomar decisões", "Despachante", "c12", "c18"),
            new Chapter(4, "Automatizar tarefas", "Automação", "c19", "c25"),
            new Chapter(5, "Organizar código", "Organizador", "c26", "c31"),
            new Chapter(6, "Encontrar erros", "Detetive", "c32", "c36"),
            new Chapter(7, "Trabalhar com dados", "Inventarista", "c37", "c43"),
            new Chapter(8, "Coordenar robôs", "Coordenador", "c44", "c49"),
            new Chapter(9, "Construir algoritmos", "Analista", "c50", "c55"),
            new Chapter(10, "Resolver problemas avançados", "Mestre de rotas", "c56", "c60"));

    /** Contratos que começam com um código com defeito: o código inicial é o que o jogador conserta. */
    private static final Set<String> BROKEN = Set.of("c32", "c33", "c34", "c35", "c36");

    private static final Map<String, Contract> CONTRACTS = new LinkedHashMap<>();
    /** Palavra ou função → contrato que a ensina. */
    private static final Map<String, Contract> TAUGHT_BY = new LinkedHashMap<>();

    static {
        add("c01", "Primeiro passo",
                "Leve a caixa até a doca listrada.",
                List.of("Depois dos dois passos do exemplo, quantas casas ainda faltam?",
                        "Antes de programar, descreva o caminho em voz alta. Essa sequência de passos é um algoritmo. O robô lê uma linha de cada vez, de cima para baixo.",
                        "Hoje ele já está segurando a caixa e entrega sozinho quando pisa na doca. A doca fica quatro casas à direita. Cada move(east) anda uma casa nessa direção e gasta uma unidade de tempo, chamada tick."),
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
                List.of("Divida o caminho em duas partes. Em qual casa o robô deve parar para pegar a caixa?",
                        "Agora o robô começa de mãos vazias. Para pegar um item, pare em cima da estante e chame pick().",
                        "A entrega ainda é automática ao chegar na doca."),
                """
                        move(east)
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
                List.of("Se o robô chegar à doca sem chamar drop(), o que ficará na mão dele?",
                        "Acabou a entrega automática: na doca, chame drop() para entregar o item ao cliente.",
                        "drop() só funciona em cima da doca e com um item na mão."),
                """
                        move(east)
                        move(east)
                        move(east)
                        pick()
                        // Complete o caminho até a doca antes de chamar drop().""",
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

        add("c04", "Caminho de volta",
                "Busque a caixa à direita e entregue na doca à esquerda.",
                List.of("Quantos passos separam a estante da doca?",
                        "east leva o robô para a direita. west faz o caminho contrário, uma casa para a esquerda.",
                        "A volta começa na estante. Passe pelo lugar onde o robô começou e continue até a doca."),
                "move(east)\nmove(west)", List.of("west"),
                "São três passos até a estante e mais seis na volta. Lembre de pegar e entregar.",
                "// Vá à direita, pegue a caixa e volte para a esquerda.\n", 5,
                List.of("#########", "#D..R..a#", "#########"),
                List.of(new Arrival("caixa", 0)), 40, Scenario.Rules.NORMAL);

        var dupla = List.of(new Arrival("caixa", 0), new Arrival("caixa", 0));
        add("c05", "Doca escondida",
                "Faça duas entregas. A estante fica à direita e a doca à esquerda.",
                List.of("De onde começa a segunda viagem?",
                        "Planeje no papel as duas idas. A primeira começa no meio do corredor. A segunda começa na doca.",
                        "Desafio extra: faça as duas entregas sem passos a mais."),
                "// Primeira viagem\n// Segunda viagem", List.of(),
                "Na primeira ida, conte duas casas. Depois de entregar, conte quatro até a estante.",
                "// Primeira viagem\n\n// Segunda viagem\n", 10,
                List.of("#######", "#D.R.a#", "#######"), dupla, 40, Scenario.Rules.NORMAL);

        add("c06", "Direção com nome",
                "Dê o nome ida à direção da estante e leve a caixa até a doca.",
                List.of("Se ida guardar west, para onde vai move(ida)?",
                        "Uma variável é um nome que guarda um valor. let cria a variável e o sinal = guarda o valor à direita.",
                        "Em let ida = east, ida guarda a direção leste. Cada move(ida) equivale a move(east)."),
                "let ida = east\nmove(ida)", List.of("let"),
                "Use ida duas vezes antes de pegar a caixa e mais duas até a doca.",
                "let ida = east\nmove(ida)\n", 5,
                List.of("#######", "#R.a.D#", "#######"), List.of(new Arrival("caixa", 0)), 24, Scenario.Rules.NORMAL);

        add("c07", "Mudança de rumo",
                "Busque a caixa acima da partida. Depois desça até a doca.",
                List.of("Qual valor rumo guarda antes de cada movimento do exemplo?",
                        "north sobe uma casa e south desce uma casa. A régua y cresce de cima para baixo.",
                        "Para trocar o valor guardado, escreva rumo = south. Use let só na criação da variável."),
                "let rumo = north\nmove(rumo)\nrumo = south\nmove(rumo)", List.of("north", "south"),
                "Suba duas casas e pegue. Troque a direção e desça quatro casas.",
                "let rumo = north\nmove(rumo)\n", 5,
                List.of("#####", "#.a.#", "#...#", "#.R.#", "#...#", "#.D.#", "#####"),
                List.of(new Arrival("caixa", 0)), 24, Scenario.Rules.NORMAL);

        var bancada = List.of("#####", "#RaD#", "#####");
        add("c08", "Etiquetas",
                "Imprima caixa, 2, 3 e 21 nessa ordem, um por linha. Não precisa mover o robô.",
                List.of("Qual é a diferença entre 2 + 1 e \"2\" + \"1\"?",
                        "print mostra um valor no console. Escreva o texto entre aspas retas. Um número usado em contas fica sem aspas.",
                        "Com números, + soma. Com dois textos, + junta as partes. Confira os dois resultados no console."),
                "print(\"caixa\")\nprint(2)\nprint(4 + 1)\nprint(\"4\" + \"1\")", List.of("print"),
                "Nas duas últimas linhas do exemplo, troque o 4 por 2.",
                "print(\"caixa\")\nprint(2)\n", 5, bancada, List.of(), 20, Scenario.Rules.NORMAL,
                Checks.console("caixa", "2", "3", "21"));

        add("c09", "Saldo da carga",
                "Mostre no console a carga inicial, a carga após pegar e a carga após entregar. Esperamos 0, 1 e 0.",
                List.of("Em que momento a carga volta a zero?",
                        "Em carga = carga + 1, o robô primeiro soma 1 ao valor antigo e depois guarda o resultado no mesmo nome.",
                        "A variável não muda sozinha. Some 1 após pick() e subtraia 1 após drop() com carga = carga - 1."),
                "let carga = 0\nprint(carga)\nmove(east)\npick()\ncarga = carga + 1\nprint(carga)", List.of(),
                "Depois da coleta, avance uma casa até a doca. Entregue antes de diminuir a carga e imprimir de novo.",
                "let carga = 0\nprint(carga)\n", 5, bancada, List.of(new Arrival("caixa", 0)), 24, Scenario.Rules.NORMAL,
                Checks.console("0", "1", "0").with(Rule.PRINTS_FOLLOW_CARGO));

        add("c10", "Caixas por lote",
                "Há 3 lotes de 4 caixas. Imprima o total de caixas e depois quantas viagens de 2 caixas seriam necessárias.",
                List.of("Se cada viagem levasse uma caixa, o número de viagens aumentaria ou diminuiria?",
                        "Um lote é um grupo. Use * para multiplicar a quantidade de grupos pelo tamanho de cada grupo.",
                        "Use / para dividir o total pela capacidade de uma viagem. Aqui a divisão é exata. Faça só as contas no console."),
                "let total = 2 * 4\nprint(total)\nprint(total / 2)", List.of(),
                "O exemplo usa dois lotes. Ajuste para três e confira se aparecem 12 e 6.",
                "let lotes = 3\nlet por_lote = 4\n", 5, bancada, List.of(), 20, Scenario.Rules.NORMAL,
                Checks.console("12", "6"));

        add("c11", "Fechamento",
                "Faça duas entregas. Cada uma rende 5 e custa 2. Imprima o saldo acumulado após cada entrega.",
                List.of("Quanto sobra depois da primeira viagem? E depois da segunda?",
                        "Comece com saldo zero. Depois de cada drop(), acrescente o ganho e desconte o custo. Guarde o novo saldo para a próxima viagem.",
                        "Desafio extra: guarde o custo em uma variável para poder mudá-lo em um só lugar."),
                "// Planeje a rota antes de escrever.\n// Confira o saldo depois de cada entrega.", List.of(),
                "Na primeira ida ande uma casa para a direita. Volte duas para a doca. Os saldos devem ser 3 e 6.",
                "let saldo = 0\nlet ganho = 5\nlet custo = 2\n", 10,
                List.of("#####", "#DRa#", "#####"), dupla, 36, Scenario.Rules.NORMAL,
                Checks.console("3", "6").with(Rule.PRINTS_FOLLOW_DELIVERIES));

        // Capítulo 3 · Tomar decisões. Cada contrato tem vários mapas: o mesmo código precisa resolver todos.
        add("c12", "Tem passagem?",
                "Imprima a resposta de can_move(east). O mesmo código roda em dois mapas: em um a passagem está livre, no outro há uma parede.",
                List.of("No segundo mapa, o que o robô vai responder?",
                        "Uma condição é uma pergunta de resposta sim ou não. O robô responde true (verdadeiro) ou false (falso). Esses dois valores se chamam booleanos.",
                        "can_move(east) pergunta se a casa à direita está livre, sem sair do lugar. Imprima a resposta ou guarde numa variável."),
                "let livre = can_move(north)\nprint(livre)", List.of("can_move", "true", "false"),
                "Uma linha resolve: imprima can_move(east).",
                "", 10,
                List.of("#####", "#R.D#", "#####"), List.of(), 20, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#####", "#R#D#", "#####"), List.of(), null, List.of("false"))),
                Checks.console("true"));

        var caixaNaMao = new Scenario.Rules("caixa", false);
        add("c13", "Posso avançar?",
                "Leve a caixa até a doca se o caminho estiver livre. Se houver parede, fique parado: batidas não valem.",
                List.of("Se o robô tentar andar contra a parede, o que acontece?",
                        "if faz uma pergunta. Se a resposta for true, o robô executa as linhas entre then e end. Se for false, pula essas linhas.",
                        "A pergunta pode ser qualquer valor true ou false, como a resposta de can_move(east)."),
                "if can_move(north) then\n  move(north)\nend", List.of("if", "then", "end"),
                "Coloque os dois passos e o drop() dentro do if.",
                "", 10,
                List.of("#####", "#a..#", "#R.D#", "#####"), List.of(new Arrival("caixa", 0)), 20, caixaNaMao,
                List.of(new Contract.Case(List.of("#####", "#a###", "#R#D#", "#####"), List.of(), "caixa", null)));

        var corredor2 = List.of("#########", "#DR.a.b.#", "#########");
        add("c14", "Caixa ou chip",
                "Entregue o pedido. Em um mapa o cliente pede caixa, no outro pede chip.",
                List.of("Se o pedido for chip, qual bloco o robô executa?",
                        "order(0) diz qual item o primeiro pedido quer, por exemplo \"chip\".",
                        "else quer dizer senão. if ... then ... else ... end escolhe um de dois caminhos. Use == para perguntar se dois valores são iguais. Um único = guarda um valor."),
                "let item = order(0)\nif item == \"chip\" then\n  print(\"buscar chip\")\nelse\n  print(\"buscar caixa\")\nend",
                List.of("else", "order"),
                "A caixa está duas casas à direita do robô e o chip, quatro. A doca fica uma casa à esquerda da partida.",
                "", 10,
                corredor2, List.of(new Arrival("caixa", 0)), 30, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(corredor2, List.of(new Arrival("chip", 0)), null, null)));

        var corredor3 = List.of("###########", "#DR.a.b.c.#", "###########");
        add("c15", "Terceira opção",
                "Agora também pode chegar um pedido de tela. Resolva os três mapas com o mesmo código.",
                List.of("Com três produtos possíveis, quantas perguntas o robô precisa fazer?",
                        "elif quer dizer senão, se: testa outra condição quando a anterior deu false.",
                        "O robô testa de cima para baixo e executa só o primeiro bloco que der true. O else fica com o que sobrou."),
                "let item = order(0)\nif item == \"caixa\" then\n  print(1)\nelif item == \"chip\" then\n  print(2)\nelse\n  print(3)\nend",
                List.of("elif"),
                "Cada produto fica duas casas depois do anterior: caixa a 2, chip a 4 e tela a 6 casas do robô.",
                "", 10,
                corredor3, List.of(new Arrival("caixa", 0)), 40, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(corredor3, List.of(new Arrival("chip", 0)), null, null),
                        new Contract.Case(corredor3, List.of(new Arrival("tela", 0)), null, null)));

        var curto = List.of("######", "#DR.a#", "######");
        add("c16", "Mãos vazias",
                "Entregue a caixa. Em um mapa o robô começa vazio, no outro já carrega a caixa. Não tente pegar duas.",
                List.of("No mapa em que o robô já tem a caixa, o que acontece se ele tentar pegar outra?",
                        "holding() diz o que o robô carrega. De mãos vazias, a resposta é nil, que quer dizer nada.",
                        "!= pergunta se dois valores são diferentes. holding() != nil é true quando o robô já carrega alguma coisa."),
                "print(holding())\nprint(holding() == nil)", List.of("holding", "nil"),
                "Só vá até a estante quando holding() for nil. A entrega é igual nos dois mapas.",
                "", 10,
                curto, List.of(new Arrival("caixa", 0)), 20, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(curto, List.of(new Arrival("caixa", 0)), "caixa", null)));

        var livre = List.of("#####", "#ab.#", "#R.D#", "#####");
        var fechado = List.of("#####", "#ab##", "#R#D#", "#####");
        add("c17", "Regras combinadas",
                "Leve a carga até a doca só se o caminho estiver livre e o robô carregar caixa ou chip. Senão, fique parado.",
                List.of("Com as mãos vazias, o robô deve avançar? E carregando uma tela?",
                        "and exige as duas condições: a and b só é true se as duas forem true. or aceita qualquer uma: a or b é true se pelo menos uma for true.",
                        "not inverte a resposta: not true é false. Use parênteses para agrupar, como em a and (b or c)."),
                "let vazio = holding() == nil\nprint(not vazio)\nprint(can_move(east) and not vazio)",
                List.of("and", "or", "not"),
                "Guarde holding() numa variável. A condição completa usa and, or e parênteses.",
                "", 15,
                livre, List.of(new Arrival("caixa", 0)), 20, caixaNaMao,
                List.of(new Contract.Case(livre, List.of(new Arrival("chip", 0)), "chip", null),
                        new Contract.Case(livre, List.of(), null, null),
                        new Contract.Case(livre, List.of(), "tela", null),
                        new Contract.Case(fechado, List.of(), "caixa", null)));

        var triagem = List.of("#######", "#.a.b.#", "#.....#", "#DR...#", "#######");
        add("c18", "Triagem",
                "Entregue o pedido em três mapas. Muda o produto, o que o robô já carrega, e uma passagem pode estar fechada.",
                List.of("Antes de escrever, desenhe as decisões: quais perguntas o robô faz e em que ordem?",
                        "Chefão do capítulo: nenhum comando novo. Combine if, elif, else, holding(), order(0) e can_move.",
                        "Um if pode ficar dentro de outro. Comece pela pergunta mais geral: o robô já carrega alguma coisa?"),
                "if holding() == nil then\n  print(\"buscar\")\nend\nprint(\"entregar\")", List.of(),
                "Se a casa acima do robô estiver fechada, contorne pela direita: leste, norte, norte e oeste.",
                "", 20,
                triagem, List.of(new Arrival("chip", 0)), 40, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#######", "#.a.b.#", "#.#...#", "#DR...#", "#######"),
                                List.of(new Arrival("caixa", 0)), null, null),
                        new Contract.Case(triagem, List.of(new Arrival("caixa", 0)), "caixa", null)));

        // Capítulo 4 · Automatizar tarefas. O if testa uma vez; o while volta a testar depois de cada repetição.
        add("c19", "Até a marca",
                "Leve a caixa até a doca, quatro casas à direita. Use um contador e um while. Depois do drop(), imprima o contador.",
                List.of("Quantas vezes o robô vai testar a condição? E quantas vezes vai andar?",
                        "while quer dizer enquanto. while condição do ... end repete as linhas até end enquanto a condição for true. A cada volta, o robô testa de novo.",
                        "Um contador é uma variável que começa em 0 e aumenta 1 a cada volta. < significa menor que: passos < 4 é true com 0, 1, 2 e 3, e false com 4."),
                """
                        let passos = 0
                        while passos < 3 do
                          move(east)
                          passos = passos + 1
                        end
                        print(passos)""",
                List.of("while", "do"),
                "Troque o 3 do exemplo por 4. Depois do while, faça drop() e print(passos). O console deve mostrar 4.",
                "let passos = 0\n", 10,
                List.of("#######", "#....a#", "#R...D#", "#######"), List.of(new Arrival("caixa", 0)), 12, caixaNaMao,
                Checks.console("4"));

        add("c20", "Rota circular",
                "Entregue 8 caixas. Copiar e colar 8 vezes não é o caminho!",
                List.of("Em que casa começa a segunda entrega? Compare com o início da primeira.",
                        "Como true é sempre verdadeiro, while true do repete as linhas até end enquanto o turno durar. O turno acaba sozinho quando todos os pedidos forem entregues.",
                        "Termine cada volta no mesmo lugar onde começou, para a próxima volta funcionar igual.",
                        "Depois deste contrato você libera os turnos livres, que dão dinheiro."),
                """
                        while true do
                          move(east)
                          move(west)
                        end""",
                List.of(),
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

        var balcao = List.of("#######", "#DR.a.#", "#######");
        add("c21", "Chegou pedido?",
                "Os pedidos chegam aos poucos. Não busque nada antes de o cliente pedir. Os horários mudam de um mapa para o outro.",
                List.of("Teste dois momentos no replay. O que acontece com a fila vazia e quando chega um pedido?",
                        "order_count() diz quantos pedidos estão esperando agora. wait() fica parado um tick.",
                        "Dentro do while true, pergunte se a fila está vazia. Se estiver, espere. Senão, faça a entrega."),
                """
                        if order_count() == 0 then
                          wait()
                        else
                          print(order(0))
                        end""",
                List.of("order_count", "wait"),
                "Coloque o if do exemplo dentro de um while true e troque o print pela viagem completa.",
                "",
                15,
                balcao, List.of(new Arrival("caixa", 0), new Arrival("caixa", 15), new Arrival("caixa", 30)),
                70, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(balcao,
                        List.of(new Arrival("caixa", 10), new Arrival("caixa", 25), new Arrival("caixa", 45)), null, null)));

        add("c22", "Endereço variável",
                "Busque a caixa e entregue. Em cada mapa a estante fica num lugar diferente: pergunte ao robô onde ela está.",
                List.of("Pause no primeiro movimento. No Inspetor, compare x() e y() com o endereço da estante.",
                        "x() diz a coluna do robô e y() a linha. A coluna cresce para a direita e a linha cresce para baixo.",
                        "shelf_x(item) e shelf_y(item) dizem a coluna e a linha da estante do item. Com while e uma comparação (<, >), o robô anda até chegar, seja qual for a distância."),
                """
                        let item = order(0)
                        while y() > shelf_y(item) do
                          move(north)
                        end
                        while x() < shelf_x(item) do
                          move(east)
                        end""",
                List.of("x", "y", "shelf_x", "shelf_y"),
                "Guarde x() e y() da partida em variáveis antes de sair. Na volta, ande para a esquerda até a coluna guardada, desça até a linha guardada e dê um passo para a doca.",
                "",
                15,
                List.of("#######", "#...a.#", "#.....#", "#DR...#", "#######"), List.of(new Arrival("caixa", 0)),
                30, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#######", "#.....#", "#....a#", "#DR...#", "#######"),
                        List.of(new Arrival("caixa", 0)), null, null)));

        add("c23", "Quanto andei?",
                "Entregue os dois pedidos. Conte os passos de cada volta até a doca e imprima só a soma, no fim.",
                List.of("Antes de rodar, conte no mapa: quantos passos tem cada volta? Qual é a soma?",
                        "dock_x() e dock_y() dizem a coluna e a linha da doca. Com elas, o robô volta sem você contar casas.",
                        "Um acumulador é uma variável que junta valores: começa em 0 e, a cada passo da volta, soma 1. Ela só é impressa depois do último drop()."),
                """
                        let total = 0
                        while x() > dock_x() do
                          move(west)
                          total = total + 1
                        end
                        print(total)""",
                List.of("dock_x", "dock_y"),
                "Use um contador de entregas no while de fora: while entregas < 2 do. Leia order(0) de novo em cada viagem.",
                "let total = 0\nlet entregas = 0\nlet item = \"\"\n",
                15,
                List.of("########", "#DR.a.b#", "########"), List.of(new Arrival("caixa", 0), new Arrival("chip", 0)),
                40, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("###########", "#DR...a..b#", "###########"),
                        List.of(new Arrival("chip", 0), new Arrival("caixa", 0)), null, List.of("13"))),
                Checks.console("8"));

        add("c24", "Saída de emergência",
                "Leve a caixa até a doca do outro lado da parede. Procure a passagem andando para a direita. No segundo mapa não há passagem: desista antes do tick 10.",
                List.of("No mapa sem passagem, o que o robô faz se continuar procurando?",
                        "break sai do while na hora, mesmo que a condição ainda seja true. Use quando achar o que procurava.",
                        "tick() diz o tick atual. while tick() < 10 do limita a busca: a repetição acaba sozinha se a passagem não aparecer."),
                """
                        while tick() < 10 do
                          if can_move(north) then
                            break
                          end
                          move(east)
                        end""",
                List.of("break", "tick"),
                "Depois da busca, confira de novo com can_move(north). Só suba se houver passagem; depois ande para a esquerda até dock_x().",
                "",
                15,
                List.of("##########", "#D.......#", "####.#####", "#R......a#", "##########"),
                List.of(new Arrival("caixa", 0)), 20, caixaNaMao,
                List.of(new Contract.Case(
                        List.of("########################", "#D.....................#", "########################",
                                "#R.....................#", "########################"),
                        List.of(), "caixa", null)));

        var plantaoA = List.of("##########",
                "#.a.b.c.d#",
                "#........#",
                "#........#",
                "#R.......#",
                "#D.......#",
                "##########");
        var plantaoB = List.of("##########",
                "#d.c.b.a.#",
                "#........#",
                "#........#",
                "#.......R#",
                "#.......D#",
                "##########");
        add("c25", "Plantão",
                "Atenda os pedidos de dois galpões com o mesmo código. Eles chegam em horários diferentes, e estantes e doca mudam de lugar.",
                List.of("Antes de escrever, desenhe a rota: o que o robô faz com a fila vazia? E quando a estante fica à esquerda da doca?",
                        "Chefão do capítulo: nenhum comando novo. Combine while true, order_count(), wait() e as coordenadas.",
                        "Use um while para cada direção. Se o robô já estiver na coluna certa, o while não repete nenhuma vez."),
                """
                        while x() < dock_x() do
                          move(east)
                        end
                        while x() > dock_x() do
                          move(west)
                        end""",
                List.of(),
                "Na ida, suba até a linha da estante e depois acerte a coluna. Na volta, acerte a coluna da doca e depois desça.",
                "",
                25,
                plantaoA, List.of(new Arrival("bateria", 0), new Arrival("caixa", 12), new Arrival("tela", 30)),
                120, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(plantaoB,
                        List.of(new Arrival("caixa", 0), new Arrival("chip", 15), new Arrival("bateria", 35)), null, null)));

        // Capítulo 5 · Organizar código. Uma função dá nome a uma tarefa; parâmetros são o que ela recebe.
        add("c26", "Uma viagem",
                "Entregue duas caixas. Escreva a viagem uma vez só, dentro de uma função entregar(), e chame-a duas vezes.",
                List.of("Quais linhas se repetem nas duas viagens?",
                        "fn cria uma função: um bloco de código com nome. As linhas entre fn e end só rodam quando a função é chamada.",
                        "Para chamar, escreva o nome com parênteses: entregar(). Cada chamada executa o bloco inteiro e depois volta para a linha seguinte."),
                """
                        fn ida()
                          move(east)
                          move(east)
                        end
                        ida()
                        print("cheguei")""",
                List.of("fn"),
                "Termine a viagem no lugar onde ela começou: depois do drop(), um passo para a direita.",
                "fn entregar()\n  // uma viagem completa aqui\nend\n",
                10,
                List.of("########", "#DR..a.#", "########"), List.of(new Arrival("caixa", 0), new Arrival("caixa", 0)),
                30, Scenario.Rules.NORMAL);

        add("c27", "Direção de entrada",
                "Crie andar(direcao), que anda enquanto houver passagem. Use a mesma função na ida e na volta. O corredor muda de tamanho de um mapa para o outro.",
                List.of("O que muda entre a ida e a volta? Só a direção?",
                        "Um parâmetro é um nome entre os parênteses do fn. Ele recebe o valor passado na chamada: andar(east) faz direcao valer east.",
                        "Dentro da função, use o parâmetro como uma variável: can_move(direcao) e move(direcao)."),
                """
                        fn passo_duplo(direcao)
                          move(direcao)
                          move(direcao)
                        end
                        passo_duplo(east)
                        passo_duplo(west)""",
                List.of(),
                "A estante fica no fim do corredor e a doca no começo. andar(east), pick(), andar(west), drop().",
                "fn andar(direcao)\n  // ande enquanto can_move(direcao)\nend\n",
                10,
                List.of("########", "#DR...a#", "########"), List.of(new Arrival("caixa", 0)),
                40, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("##############", "#DR.........a#", "##############"),
                        List.of(new Arrival("caixa", 0)), null, null)));

        add("c28", "Destino",
                "Escreva ir(tx, ty), que leva o robô até a coluna tx e a linha ty. Use a mesma função para ir à estante e voltar à doca, nos dois mapas.",
                List.of("Quantos valores a função precisa receber para saber aonde ir?",
                        "Uma função pode ter vários parâmetros, separados por vírgula. Na chamada, os valores entram na mesma ordem: ir(3, 1) faz tx valer 3 e ty valer 1.",
                        "Dentro de ir, um while para cada direção. Assim ela serve para qualquer destino."),
                """
                        fn mostrar(a, b)
                          print(a)
                          print(b)
                        end
                        mostrar(x(), y())""",
                List.of(),
                "Chame ir(shelf_x(\"caixa\"), shelf_y(\"caixa\")) e depois ir(dock_x(), dock_y()).",
                "fn ir(tx, ty)\n  // um while para cada direção\nend\n",
                15,
                List.of("########", "#..a...#", "#......#", "#R.....#", "#D.....#", "########"),
                List.of(new Arrival("caixa", 0)), 30, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("########", "#......#", "#.....a#", "#.R....#", "#....D.#", "########"),
                        List.of(new Arrival("caixa", 0)), null, null)));

        add("c29", "Função que responde",
                "Crie distancia(a, b), que responde quantas colunas há entre a e b, sempre positiva ou zero. Imprima a distância do robô até a estante e da estante até a doca.",
                List.of("Qual é a distância entre as colunas 2 e 5? E entre 5 e 2? E entre 2 e 2?",
                        "return devolve um valor para quem chamou e sai da função na hora. Assim a chamada vira um valor: let d = distancia(2, 5).",
                        "Se a for maior que b, a resposta é a - b. Senão, é b - a."),
                """
                        fn dobro(n)
                          return n * 2
                        end
                        print(dobro(4))""",
                List.of("return"),
                "print(distancia(x(), shelf_x(\"caixa\"))) e depois print(distancia(shelf_x(\"caixa\"), dock_x())).",
                "fn distancia(a, b)\n  // devolva a diferença, sempre positiva ou zero\nend\n",
                10,
                List.of("########", "#R..a.D#", "########"), List.of(), 10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#########", "#D..a..R#", "#########"), List.of(), null, List.of("3", "3")),
                        new Contract.Case(List.of("#####", "#.a.#", "#.R.#", "#D..#", "#####"), List.of(), null, List.of("0", "1"))),
                Checks.console("3", "2"));

        var escopo = List.of("###########", "#DR.a.b.c.#", "###########");
        add("c30", "Dentro e fora",
                "Faça três entregas com entregar(item). Ao fim de cada viagem, imprima quantos passos ela teve. No fim, imprima o total de entregas.",
                List.of("O contador de passos deve começar do zero em cada viagem? E o de entregas?",
                        "let dentro de uma fn cria uma variável local: ela nasce em cada chamada e some quando a função termina.",
                        "let fora das funções cria uma variável global: todas as partes do código veem a mesma. Dentro da fn, entregas = entregas + 1 atualiza a global."),
                """
                        let total = 0
                        fn contar()
                          let agora = 1
                          total = total + agora
                        end
                        contar()
                        contar()
                        print(total)""",
                List.of(),
                "Declare passos dentro de entregar e entregas fora. Repita while entregas < 3 do entregar(order(0)) end.",
                "let entregas = 0\nfn entregar(item)\n  let passos = 0\n  // ...\nend\n",
                15,
                escopo, List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 0)),
                70, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(escopo, List.of(new Arrival("tela", 0), new Arrival("caixa", 0), new Arrival("chip", 0)),
                        null, List.of("13", "6", "10", "3"))),
                Checks.console("5", "10", "14", "3"));

        add("c31", "Central de rotas",
                "Atenda quatro produtos em dois galpões, com estantes e doca em lugares diferentes. Organize o código em funções.",
                List.of("Antes de escrever, liste as tarefas: esperar, escolher o pedido, ir até um ponto, pegar e entregar. Quais viram funções?",
                        "Chefão do capítulo: nenhum comando novo. Combine fn, parâmetros e return com o que você já sabe.",
                        "Se a navegação estiver toda em ir(tx, ty), corrigir uma rota é mexer em um lugar só."),
                """
                        fn entregar(item)
                          print("buscar " + item)
                        end
                        entregar("caixa")""",
                List.of(),
                "Declare as funções no começo do código, fora do while.",
                "",
                25,
                List.of("##########",
                        "#.a.b.c.d#",
                        "#........#",
                        "#........#",
                        "#R.......#",
                        "#D.......#",
                        "##########"),
                List.of(new Arrival("chip", 0), new Arrival("tela", 10), new Arrival("bateria", 22), new Arrival("caixa", 34)),
                200, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("##########",
                                "#c.a.d.b.#",
                                "#........#",
                                "#........#",
                                "#...R....#",
                                "#...D....#",
                                "##########"),
                        List.of(new Arrival("bateria", 0), new Arrival("caixa", 12), new Arrival("chip", 24), new Arrival("tela", 36)),
                        null, null)));

        // Capítulo 6 · Encontrar erros. Cada contrato começa com um código com defeito para consertar.
        add("c32", "A linha que falta",
                "O código inicial não compila. Leia a mensagem do editor, encontre o bloco sem end e entregue a caixa.",
                List.of("Antes de mexer: quais blocos o código abre? Onde cada um deveria fechar?",
                        "Todo while, if e fn abre um bloco, e cada bloco precisa do seu end. Sem ele, o robô não sabe onde a repetição acaba.",
                        "A mensagem de erro aponta onde o robô percebeu o problema, que pode ser depois do lugar do defeito. Siga a indentação para achar o bloco aberto."),
                """
                        while x() < 3 do
                          move(east)
                        end""",
                List.of(),
                "O primeiro while deveria terminar logo depois de passos = passos + 1.",
                """
                        let passos = 0
                        while passos < 3 do
                          move(east)
                          passos = passos + 1
                        pick()
                        while x() > dock_x() do
                          move(west)
                        end
                        drop()
                        """,
                10,
                List.of("########", "#DR..a.#", "########"), List.of(new Arrival("caixa", 0)), 20, Scenario.Rules.NORMAL);

        add("c33", "Uma casa a mais",
                "O robô passa da estante. Descubra por que e conserte, nos dois mapas.",
                List.of("Rode o código e conte os passos no replay. Quantos deveriam ser?",
                        "Rastrear é acompanhar os valores linha a linha. Um print(passos) dentro do while mostra o contador a cada volta. Compare com a posição do robô.",
                        "<= quer dizer menor ou igual. passos <= 3 ainda é true com 3, então o robô anda mais uma vez. Erros de uma casa a mais são muito comuns."),
                """
                        let i = 0
                        while i <= 2 do
                          print(i)
                          i = i + 1
                        end""",
                List.of(),
                "Troque uma comparação. A distância até a estante é shelf_x(\"caixa\") - x().",
                """
                        let alvo = shelf_x("caixa") - x()
                        let passos = 0
                        while passos <= alvo do
                          move(east)
                          passos = passos + 1
                        end
                        pick()
                        while x() > dock_x() do
                          move(west)
                        end
                        drop()
                        """,
                10,
                List.of("#########", "#DR..a..#", "#########"), List.of(new Arrival("caixa", 0)), 30, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("###########", "#DR....a..#", "###########"),
                        List.of(new Arrival("caixa", 0)), null, null)));

        add("c34", "Preso na repetição",
                "O robô não para de andar. Use o depurador para descobrir por que o contador não muda e conserte.",
                List.of("Se o contador nunca chegar a 3, quando o while termina?",
                        "Clique no número da linha do move para criar um ponto de parada. O replay pausa ali, e o Inspetor mostra o valor de cada variável naquele momento.",
                        "Compare passos e proximo a cada parada. Qual variável o while testa? Qual delas a linha de baixo muda?"),
                """
                        let a = 0
                        let b = 0
                        b = a + 1
                        print(a)
                        print(b)""",
                List.of(),
                "O incremento precisa mudar a mesma variável que o while testa.",
                """
                        let passos = 0
                        let proximo = 0
                        while passos < 3 do
                          move(east)
                          proximo = passos + 1
                        end
                        pick()
                        while x() > dock_x() do
                          move(west)
                        end
                        drop()
                        """,
                10,
                List.of("########", "#DR..a.#", "########"), List.of(new Arrival("caixa", 0)), 30, Scenario.Rules.NORMAL);

        add("c35", "Pedido esquecido",
                "Entregue caixa, chip e caixa, nessa ordem. O código inicial insiste no primeiro pedido. Descubra onde.",
                List.of("O que o robô deveria buscar na segunda viagem? E o que ele busca?",
                        "No Inspetor, marque o olho ao lado de item. O replay pausa toda vez que item muda de valor.",
                        "Se o replay nunca pausa, item nunca muda. Uma variável guarda o valor do momento em que foi lida: para ver o pedido novo, é preciso ler order(0) de novo."),
                """
                        let item = order(0)
                        print(item)
                        item = "chip"
                        print(item)""",
                List.of(),
                "Leia o pedido dentro do while, no começo de cada viagem.",
                """
                        let item = order(0)
                        let entregas = 0
                        while entregas < 3 do
                          while x() < shelf_x(item) do
                            move(east)
                          end
                          pick()
                          while x() > dock_x() do
                            move(west)
                          end
                          drop()
                          entregas = entregas + 1
                        end
                        """,
                10,
                List.of("#########", "#DR.a.b.#", "#########"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0)), 50, Scenario.Rules.NORMAL);

        var revisaoA = List.of("##########",
                "#.a.b.c.d#",
                "#........#",
                "#........#",
                "#R.......#",
                "#D.......#",
                "##########");
        add("c36", "Revisão de turno",
                "Um colega sugeriu este código e jura que funciona. Teste nos dois mapas, ache o caso que o contradiz e conserte sem quebrar o que já funcionava.",
                List.of("O código foi testado num mapa em que todos os pedidos chegam logo. O que acontece se o robô voltar e a fila estiver vazia?",
                        "Chefão do capítulo: nenhum comando novo. Rode, leia a mensagem, pause no replay e confira as variáveis.",
                        "Uma sugestão pronta é uma segunda opinião, não uma garantia. Procure o caso em que ela falha antes de confiar nela."),
                """
                        if order_count() == 0 then
                          print("fila vazia")
                        end""",
                List.of(),
                "Antes de ler order(0), espere enquanto a fila estiver vazia.",
                """
                        fn ir(tx, ty)
                          while y() > ty do move(north) end
                          while x() < tx do move(east) end
                          while x() > tx do move(west) end
                          while y() < ty do move(south) end
                        end
                        let feitas = 0
                        while feitas < 3 do
                          let item = order(0)
                          ir(shelf_x(item), shelf_y(item))
                          pick()
                          ir(dock_x(), dock_y())
                          drop()
                          feitas = feitas + 1
                        end
                        """,
                20,
                revisaoA, List.of(new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("caixa", 0)),
                150, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(revisaoA,
                        List.of(new Arrival("bateria", 0), new Arrival("chip", 40), new Arrival("caixa", 80)), null, null)));

        // Capítulo 7 · Trabalhar com dados. Uma lista guarda vários valores em ordem; o índice começa em zero.
        var umaUnidade = new Scenario.Rules(null, false, false, 1, 1000, 1, 50, 50);
        add("c37", "Endereços",
                "Entregue duas caixas. Cada estante de caixa tem uma unidade só. Guarde as colunas numa lista e busque na posição 0 e depois na posição 2.",
                List.of("Na lista [2, 4, 6], qual número está na posição 2?",
                        "Uma lista guarda vários valores em ordem, entre colchetes: let estantes = [2, 4, 6].",
                        "O índice é o número da posição e começa em zero: estantes[0] é 2 e estantes[2] é 6."),
                """
                        let estantes = [2, 4, 6]
                        print(estantes[0])
                        print(estantes[2])""",
                List.of(Vocabulary.LIST),
                "Uma função buscar(coluna) que anda até a coluna, pega, volta à doca e entrega serve para as duas viagens.",
                "let estantes = [2, 4, 6]\n",
                10,
                List.of("#########", "#Ra.b.a.#", "#D......#", "#########"),
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 0)), 40, umaUnidade);

        add("c38", "Estante transferida",
                "O chip mudou da coluna 4 para a 5. Atualize a lista, imprima as três colunas e busque o chip na posição nova.",
                List.of("Depois da troca, o que a lista guarda em cada posição?",
                        "Dá para trocar um valor da lista pelo índice: estantes[1] = 5 substitui o segundo valor.",
                        "Os outros valores continuam onde estavam. Só a posição 1 muda."),
                """
                        let precos = [10, 20, 30]
                        precos[1] = 25
                        print(precos[1])""",
                List.of(),
                "Imprima estantes[0], estantes[1] e estantes[2]. O console deve mostrar 2, 5 e 6.",
                "let estantes = [2, 4, 6]\n",
                10,
                List.of("#########", "#Ra..ba.#", "#D......#", "#########"),
                List.of(new Arrival("chip", 0)), 30, Scenario.Rules.NORMAL,
                Checks.console("2", "5", "6"));

        var inventario = List.of("##########",
                "#.a.a.a.a#",
                "#........#",
                "#R.......#",
                "#D.......#",
                "##########");
        add("c39", "Inventário",
                "Cada estante tem uma caixa só. Guarde as quatro colunas numa lista e esvazie uma por uma.",
                List.of("Com quatro estantes, quais são os índices? Existe estantes[4]?",
                        "len(lista) diz quantos itens ela tem. Com um contador i e while i < len(estantes), o robô passa por todos, um de cada vez.",
                        "O último índice é len(estantes) - 1. Pedir estantes[4] numa lista de quatro itens é um erro."),
                """
                        let estantes = [2, 4, 6, 8]
                        let i = 0
                        while i < len(estantes) do
                          print(estantes[i])
                          i = i + 1
                        end""",
                List.of("len"),
                "As estantes estão na linha y = 1. Depois de cada entrega, passe para a próxima: i = i + 1.",
                "",
                10,
                inventario,
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0)),
                100, umaUnidade);

        var fila = List.of("###########", "#DR.a.b.c.#", "###########");
        add("c40", "Ler a fila",
                "Imprima a fila de pedidos, um item por linha, e depois atenda todos. A fila muda de um mapa para o outro.",
                List.of("Se dois pedidos forem de caixa, quantas vezes caixa aparece no console?",
                        "orders() devolve a fila de pedidos como uma lista, do mais antigo para o mais novo.",
                        "for item in lista do ... end roda o bloco uma vez para cada item da lista, na ordem, sem contador."),
                """
                        for cor in ["azul", "verde"] do
                          print(cor)
                        end""",
                List.of("for", "in", "orders"),
                "Primeiro o for com print. Depois, um while order_count() > 0 com uma viagem para order(0).",
                "",
                10,
                fila, List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0)),
                80, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(fila, List.of(new Arrival("chip", 0), new Arrival("chip", 0), new Arrival("tela", 0)),
                        null, List.of("chip", "chip", "tela"))),
                Checks.console("caixa", "chip", "caixa"));

        var cacamba = new Scenario.Rules(null, false, false, 0, 0, 3, 50, 50);
        var lote = List.of("########", "#DR..a.#", "########");
        add("c41", "Viagem em lote",
                "A caçamba leva até 3 itens. Em cada viagem, pegue o que a fila pede, até 3, e entregue. Não traga nada a mais.",
                List.of("Com 5 pedidos, quantos itens vão na primeira viagem? E na segunda?",
                        "for i in 0..3 do ... end conta 0, 1 e 2: o número da direita fica de fora. O intervalo a..b só existe no for.",
                        "Com a caçamba, pick() empilha itens e drop() entrega todos os que têm pedido. O que sobrar fica no robô."),
                """
                        for i in 0..3 do
                          print(i)
                        end""",
                List.of(),
                "Antes de cada viagem, guarde quantos itens pegar: order_count(), mas no máximo 3. Use esse número no for.",
                "",
                15,
                lote, List.of(new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0),
                        new Arrival("caixa", 0), new Arrival("caixa", 0)),
                60, cacamba,
                List.of(new Contract.Case(lote, List.of(new Arrival("caixa", 0), new Arrival("caixa", 0),
                        new Arrival("caixa", 0), new Arrival("caixa", 0)), null, null)),
                Checks.rules(Rule.NO_LEFTOVER));

        add("c42", "Separar produtos",
                "Monte uma lista só com os pedidos de chip e imprima a lista. Não precisa entregar nada.",
                List.of("Numa fila sem chips, o que a lista vai ter?",
                        "[] é uma lista vazia. push(lista, valor) põe um valor no fim da lista.",
                        "Filtrar é percorrer a fila e guardar só o que interessa: um if dentro do for decide o push."),
                """
                        let pares = []
                        for n in [1, 2, 3, 4] do
                          if n == 2 or n == 4 then
                            push(pares, n)
                          end
                        end
                        print(pares)""",
                List.of("push"),
                "Comece com let chips = []. No fim, print(chips).",
                "",
                10,
                fila, List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("chip", 0)),
                10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(fila, List.of(new Arrival("caixa", 0), new Arrival("tela", 0)), null, List.of("[]"))),
                Checks.console("[\"chip\", \"chip\"]").with(Rule.CONSOLE_ONLY));

        add("c43", "Carga exata",
                "Atenda todos os pedidos em lotes de até 3 itens. Releia a fila depois de cada entrega e volte sem sobras.",
                List.of("Com sete pedidos e lotes de três, quantas viagens são? O que vai na última?",
                        "Chefão do capítulo: nenhum comando novo. Combine orders(), for, push, len e a caçamba.",
                        "Monte o lote no começo da viagem: uma lista vazia e um push para cada pedido, enquanto len(lote) < 3."),
                """
                        let lote = []
                        for item in orders() do
                          if len(lote) < 3 then
                            push(lote, item)
                          end
                        end
                        print(lote)""",
                List.of(),
                "Uma função que anda até uma coluna, para a direita ou para a esquerda, serve para cada estante do lote e para a doca.",
                "",
                25,
                fila, List.of(new Arrival("tela", 0), new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0),
                        new Arrival("tela", 0), new Arrival("chip", 0), new Arrival("caixa", 0)),
                120, cacamba,
                List.of(new Contract.Case(fila, List.of(new Arrival("chip", 0), new Arrival("chip", 0), new Arrival("tela", 0),
                        new Arrival("caixa", 0), new Arrival("tela", 0), new Arrival("chip", 0)), null, null)),
                Checks.rules(Rule.NO_LEFTOVER));

        // Capítulo 8 · Coordenar robôs. Os robôs agem no mesmo tick: dividem o chão e a fila de pedidos.
        add("c44", "Duas cabines",
                "Agora são dois robôs, cada um no seu corredor. Programe os dois: cada um faz uma entrega.",
                List.of("O código que serve para o R0 serve para o R1? Compare o lado da estante e o da doca em cada corredor.",
                        "Cada robô tem a sua aba, R0 e R1, com o código só dele. Clique num robô no armazém para abrir a aba dele.",
                        "Os dois agem no mesmo tick, mas as variáveis são separadas: um nome criado em R0 não existe em R1."),
                """
                        // Esta linha está na aba R0. A aba R1 pode ter outra.
                        print("cabine de cima")""",
                List.of(),
                "R0 anda para a direita e R1 para a esquerda. Cada um dá três passos até a estante e mais quatro até a doca.",
                "",
                30,
                List.of("##########",
                        "#R..a...D#",
                        "#........#",
                        "##########",
                        "#D...b..R#",
                        "#........#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0)), 30, Scenario.Rules.NORMAL,
                Checks.rules(Rule.EVERY_ROBOT_DELIVERS));

        add("c45", "Uma equipe",
                "Escreva a função de viagem uma vez só, na aba Comum. Cada robô imprime o seu número uma vez e entrega só o seu produto.",
                List.of("Os dois robôs rodam o mesmo código. Como cada um descobre qual produto é o seu?",
                        "A aba Comum roda primeiro em todos os robôs. Uma função escrita lá, como ir(), vale nas abas R0 e R1.",
                        "robot_id() diz o número do robô, contando a partir de zero, e robot_count() diz quantos robôs há na equipe. Com um if, o mesmo código toma decisões diferentes em cada robô."),
                """
                        // Na aba Comum
                        let meu = "chip"
                        if robot_id() == 0 then
                          meu = "caixa"
                        end
                        print(meu)""",
                List.of("robot_id", "robot_count"),
                "Use print(robot_id()) no começo. Depois, conte três viagens num while: espere enquanto o seu produto não estiver em orders().",
                "",
                60,
                List.of("##########",
                        "#.a....b.#",
                        "#........#",
                        "#........#",
                        "#R......R#",
                        "#D......D#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("chip", 15), new Arrival("caixa", 20),
                        new Arrival("caixa", 35), new Arrival("chip", 40)),
                80, Scenario.Rules.NORMAL,
                Checks.rules(Rule.RUN_TO_END, Rule.EVERY_ROBOT_DELIVERS, Rule.ONE_PRODUCT_EACH, Rule.PRINTS_OWN_ID));

        add("c46", "Distribuir cartas",
                "Três robôs, quatro produtos e o mesmo código para todos. Cada um monta a sua lista de produtos.",
                List.of("Distribua os quatro produtos no papel. Use print(meus) depois do laço e confira a lista de cada robô.",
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
                List.of(),
                "Escreva tudo na aba Comum. Uma função que procura o primeiro pedido da sua lista ajuda: um for dentro "
                        + "de outro for.",
                "",
                70,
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

        add("c47", "Vez de passar",
                "Os dois robôs buscam caixas na mesma estante e cruzam o mesmo corredor. Entreguem as 8 sem travar.",
                List.of("Teste a regra de prioridade. Quando os robôs se encontram, qual espera e qual desvia?",
                        "Quando outro robô está na casa da frente, move() não anda e devolve false. Se os dois insistirem, "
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
                100,
                List.of("##########",
                        "#........#",
                        "#DR....Ra#",
                        "#........#",
                        "##########"),
                List.of(new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0),
                        new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0), new Arrival("caixa", 0)),
                130, Scenario.Rules.NORMAL);

        var disputa = List.of("###########",
                "#....a....#",
                "#.........#",
                "#R.......R#",
                "#D.......D#",
                "###########");
        add("c48", "Pedido disputado",
                "Dois robôs, uma estante e a mesma fila. Busque só o que você reservou: cada pedido vale uma única coleta.",
                List.of("Se os dois robôs lerem order(0) no mesmo tick, quantas caixas saem da estante?",
                        "Uma reserva dá a um robô o direito de atender um pedido. claim(i) tenta reservar o pedido i e responde true só para quem conseguiu.",
                        "claimed(i) diz se o pedido i já tem dono. As duas respondem na hora, sem gastar tick. Se outro robô chegou antes, procure o próximo pedido ou espere.",
                        "Neste capítulo a Central de despacho é emprestada. Nos turnos livres, claim e claimed dependem de comprá-la na árvore de melhorias."),
                """
                        for i in 0..order_count() do
                          if not claimed(i) then
                            print(claim(i))
                          end
                        end""",
                List.of("claim", "claimed"),
                "Escreva uma função que percorre a fila e devolve true quando claim(i) der certo. Guarde dock_x() e dock_y() no começo, para cada robô voltar à sua doca.",
                "",
                110,
                disputa, List.of(new Arrival("caixa", 0)), 55, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(disputa, List.of(new Arrival("caixa", 0), new Arrival("caixa", 6),
                        new Arrival("caixa", 24), new Arrival("caixa", 30)), null, null)),
                Checks.rules(Rule.EVERY_ROBOT_DELIVERS_IF_ENOUGH, Rule.NO_EXTRA_PICKS).lending("despacho"));

        var picoPedidos = List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 0),
                new Arrival("tela", 10), new Arrival("caixa", 12), new Arrival("chip", 14),
                new Arrival("caixa", 25), new Arrival("caixa", 25), new Arrival("tela", 30),
                new Arrival("chip", 40), new Arrival("tela", 42), new Arrival("caixa", 44));
        add("c49", "Hora do pico",
                "Entregue 12 pedidos com três robôs. Todos precisam participar e as duas docas precisam receber carga.",
                List.of("O que pode dar errado quando três robôs dividem a mesma fila e o mesmo chão? Liste antes de escrever.",
                        "Chefão do capítulo: nenhum comando novo. Combine a função de viagem no Comum, a reserva com claim e a prioridade para passar.",
                        "dock_x() e dock_y() apontam a doca mais próxima de onde o robô está. Pergunte depois de pegar a carga.",
                        "Com três robôs, a prioridade precisa separar todos: se dois desviarem no mesmo tick para o mesmo lado, continuam frente a frente. Faça cada um esperar um tempo diferente antes de desviar.",
                        "Desafio extra: termine sem nenhuma colisão."),
                """
                        fn livre_ao_lado()
                          if can_move(north) then return north end
                          return south
                        end
                        print(livre_ao_lado())""",
                List.of(),
                "Junte o reservar do contrato 48 com o passo do 47. Aqui bater na parede reprova: antes de desviar, confira com can_move. Quem ficar sem pedido deve sair da frente das docas: guarde x() e y() da partida e volte para lá.",
                "",
                130,
                List.of("###############",
                        "#..a...b...c..#",
                        "#.............#",
                        "#.............#",
                        "#.............#",
                        "#D...R.R.R...D#",
                        "###############"),
                picoPedidos, 140, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("###############",
                        "#D...R.R.R...D#",
                        "#.............#",
                        "#.............#",
                        "#.............#",
                        "#..c...a...b..#",
                        "###############"), picoPedidos, null, null)),
                Checks.rules(Rule.EVERY_ROBOT_DELIVERS, Rule.EVERY_DOCK_USED).lending("despacho"));

        // Capítulo 9 · Construir algoritmos. O mesmo conjunto de pedidos pode ser pesquisado ou organizado de vários jeitos.
        var pecas = List.of("###########", "#DR.a.b.c.#", "###########");
        add("c50", "Procurar uma peça",
                "Escreva uma função que procura um item numa lista e devolve o índice da primeira vez que ele aparece, ou nil se faltar. Imprima o resultado de procurar chip em orders(). Não precisa entregar nada.",
                List.of("Em que momento dá para ter certeza de que um item não está na lista?",
                        "Busca linear é ler um por um, do começo, até achar. É o que você faz ao procurar um nome numa lista fora de ordem.",
                        "return encerra a função na hora, mesmo no meio de um laço. Achou, devolve o índice. Se o laço terminou sem achar, o item não está lá: devolva nil.",
                        "O índice importa, então percorra as posições, de 0 até len(lista), em vez dos itens. Uma lista vazia também precisa funcionar."),
                """
                        fn tem(lista, alvo)
                          for item in lista do
                            if item == alvo then return true end
                          end
                          return false
                        end
                        print(tem(["azul", "verde"], "verde"))""",
                List.of(),
                "Use for i in 0..len(lista) e compare lista[i] com o alvo. O return nil fica depois do end do for, não dentro dele.",
                "",
                50,
                pecas, List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("chip", 0)),
                10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(pecas, List.of(new Arrival("chip", 0), new Arrival("caixa", 0)), null, List.of("0")),
                        new Contract.Case(pecas, List.of(new Arrival("caixa", 0), new Arrival("tela", 0)), null, List.of("nil")),
                        new Contract.Case(pecas, List.of(), null, List.of("nil"))),
                Checks.console("1").with(Rule.CONSOLE_ONLY));

        add("c51", "Mais perto",
                "Descubra qual pedido da fila tem a estante mais perto do robô. Imprima a posição dele na fila e, depois, a distância. Em caso de empate, vale o primeiro. Não precisa entregar nada.",
                List.of("Nas distâncias 7, 3, 3 e 8, qual posição ganha? O que o seu código faz quando encontra o segundo 3?",
                        "Para achar o menor valor, guarde o melhor visto até agora e compare cada novo valor com ele. Se o novo for menor, ele passa a ser o melhor.",
                        "Guarde duas coisas: a menor distância e a posição em que ela apareceu. Comece com o primeiro da fila, não com zero: nenhuma distância seria menor que zero.",
                        "Tudo fica no mesmo corredor. A distância é a diferença entre as colunas, sempre positiva, como no contrato 29."),
                """
                        let notas = [4, 9, 6]
                        let maior = notas[0]
                        for n in notas do
                          if n > maior then
                            maior = n
                          end
                        end
                        print(maior)""",
                List.of(),
                "Troque a posição só quando a distância nova for menor (<). Com <=, o último empate ganha.",
                "",
                60,
                List.of("##################", "#d....c..RD.b...a#", "##################"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("bateria", 0)),
                10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("##############", "#.aR.D.c....b#", "##############"),
                                List.of(new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("caixa", 0)), null, List.of("2", "1")),
                        new Contract.Case(List.of("##############", "#.aR.D.c....b#", "##############"),
                                List.of(new Arrival("tela", 0)), null, List.of("0", "4"))),
                Checks.console("1", "3").with(Rule.CONSOLE_ONLY));

        add("c52", "Rota ordenada",
                "Monte uma lista com a coluna da estante de cada pedido, na ordem da fila. Ordene da menor para a maior e imprima a lista uma vez. Não precisa entregar nada.",
                List.of("Com [6, 2, 6, 4], como fica a lista depois da primeira troca? E depois da segunda?",
                        "Ordenar por seleção é repetir o que você já fez: ache o menor valor e troque-o com o primeiro. Depois repita no trecho que falta, a partir da segunda posição.",
                        "Trocar dois valores pede uma variável extra. Sem ela, o primeiro valor se perde quando você escreve por cima dele.",
                        "Valores repetidos continuam repetidos: a lista ordenada tem o mesmo tamanho da original."),
                """
                        let xs = [8, 5]
                        let guardado = xs[0]
                        xs[0] = xs[1]
                        xs[1] = guardado
                        print(xs)""",
                List.of(),
                "São dois laços, um dentro do outro. O de fora diz qual posição preencher (i). O de dentro procura a posição do menor valor entre i e o fim.",
                "",
                80,
                List.of("#########", "#.b.c.a.#", "#RD.....#", "#########"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0), new Arrival("tela", 0)),
                10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#########", "#c.b.a.d#", "#RD.....#", "#########"),
                        List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("bateria", 0),
                                new Arrival("chip", 0), new Arrival("tela", 0)), null, List.of("[1, 3, 3, 5, 7]"))),
                Checks.console("[2, 4, 6, 6]").with(Rule.CONSOLE_ONLY));

        add("c53", "Desfazer a rota",
                "Suba até a caixa anotando cada passo. Depois de pegar, desfaça o caminho casa por casa até a partida e entregue na doca ao lado.",
                List.of("Se a ida foi leste, leste e norte, qual é o primeiro passo da volta?",
                        "Uma pilha é uma lista em que se mexe só no fim, como uma pilha de pratos: o último que entra é o primeiro que sai. push põe no fim.",
                        "pop(lista) tira o último valor da lista e devolve. É o contrário de push.",
                        "A cada passo da ida, guarde a direção de volta, que é a oposta. Na volta, cada pop entrega o próximo passo, já na ordem inversa.",
                        "Suba sempre que der e, quando não der, vá para a direita. Os mapas têm desvios: na volta, confie na pilha."),
                """
                        let pilha = []
                        push(pilha, "prato azul")
                        push(pilha, "prato verde")
                        print(pop(pilha))
                        print(len(pilha))""",
                List.of("pop"),
                "Enquanto não chegar à estante: se can_move(north), suba e guarde south; senão, vá para east e guarde west. Na volta, repita move(pop(pilha)) enquanto len(pilha) > 0.",
                "",
                90,
                List.of("#######", "####a.#", "#DR...#", "#######"),
                List.of(new Arrival("caixa", 0)), 30, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("##########", "#####..a.#", "###....###", "#DR.....##", "##########"),
                        List.of(new Arrival("caixa", 0)), null, null)),
                Checks.rules(Rule.RETRACES_STEPS));

        var chegada = List.of("#############", "#DR.c..b..a.#", "#############");
        add("c54", "Ordem de chegada",
                "Atenda os pedidos na ordem em que chegaram, guardando-os numa fila sua. Alguns chegam enquanto o robô está no meio de uma viagem.",
                List.of("Se um pedido chega enquanto o robô atende o primeiro, em que lugar da fila ele entra?",
                        "Numa fila, o primeiro que entra é o primeiro que sai, como no caixa do mercado. push põe no fim, como na pilha. O que muda é o lado de onde se tira.",
                        "remove(lista, i) tira o item da posição i e devolve. remove(fila, 0) atende quem chegou primeiro, e os outros andam uma posição.",
                        "order(0) já faria isso com os pedidos. Construir a sua fila é o treino: no próximo capítulo ela vai guardar casas do mapa, e aí não haverá order(0)."),
                """
                        let fila = ["ana", "bia"]
                        push(fila, "caio")
                        print(remove(fila, 0))
                        print(fila)""",
                List.of("remove"),
                "Quando a sua fila esvaziar, copie os pedidos de orders() com push. Se ela continuar vazia, wait(). Senão, atenda remove(fila, 0). Quem chegar no meio entra na próxima cópia.",
                "",
                100,
                chegada, List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("tela", 5)),
                110, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(chegada, List.of(new Arrival("chip", 3), new Arrival("caixa", 8),
                        new Arrival("tela", 10), new Arrival("chip", 60)), null, null)),
                Checks.rules(Rule.ARRIVAL_ORDER));

        var cacambaCheia = new Scenario.Rules(null, false, false, 0, 0, 3, 50, 50);
        add("c55", "Dois despachos",
                "Três pedidos, uma viagem só. Compare duas rotas que saem da doca, passam pelas três estantes e voltam à doca: por ordem de chegada e sempre pela estante mais próxima. Imprima a sequência e os passos da primeira, depois a sequência e os passos da segunda. No fim, entregue tudo.",
                List.of("As duas rotas passam pelas mesmas estantes. Quando dá para terem o mesmo total de passos?",
                        "Chefão do capítulo: nenhum comando novo. Combine a busca do menor, a fila e uma função que soma os passos de uma sequência.",
                        "São quatro linhas no console: a lista da rota por chegada, os passos dela, a lista da rota pela mais próxima e os passos dela. Os passos são calculados, sem andar.",
                        "Mais próxima quer dizer mais perto de onde o robô estaria naquele ponto da rota. Comece em dock_x() e, a cada escolha, passe para a coluna da estante escolhida.",
                        "As rotas empatam quando percorrem o mesmo trecho do corredor em ordens diferentes. E escolher sempre a mais próxima nem sempre ganha: confira o terceiro mapa.",
                        "Desafio extra: ache uma fila em que mudar a ordem não muda o total, mas muda a espera do primeiro cliente."),
                """
                        let resta = ["caixa", "chip", "tela"]
                        let rota = []
                        push(rota, remove(resta, 1))
                        print(rota)
                        print(resta)""",
                List.of(),
                "Escreva passos(rota): comece em dock_x(), some a distância até cada estante e, no fim, a volta à doca. Para a segunda rota, copie os pedidos para uma lista e retire dela, um a um, o mais próximo da coluna atual.",
                "",
                140,
                List.of("###############", "#..a..RD.b..c.#", "###############"),
                List.of(new Arrival("tela", 0), new Arrival("caixa", 0), new Arrival("chip", 0)), 60, cacambaCheia,
                List.of(new Contract.Case(List.of("##############", "#RD..b..a..c.#", "##############"),
                                List.of(new Arrival("tela", 0), new Arrival("caixa", 0), new Arrival("chip", 0)), null,
                                List.of("[\"tela\", \"caixa\", \"chip\"]", "18", "[\"chip\", \"caixa\", \"tela\"]", "18")),
                        new Contract.Case(List.of("#############", "#.aRDb....c.#", "#############"),
                                List.of(new Arrival("chip", 0), new Arrival("tela", 0), new Arrival("caixa", 0)), null,
                                List.of("[\"chip\", \"tela\", \"caixa\"]", "16", "[\"chip\", \"caixa\", \"tela\"]", "18"))),
                Checks.console("[\"tela\", \"caixa\", \"chip\"]", "22", "[\"chip\", \"tela\", \"caixa\"]", "18"));

        // Capítulo 10 · Resolver problemas avançados. Um robô só: cada passo custa um tick, então basta contar passos.
        add("c56", "Desenhar o piso",
                "Monte uma matriz do galpão com 1 nas paredes e 0 nas casas livres. Imprima cada linha, de cima para baixo. Depois imprima o valor de três casas: o canto (0, 0), a casa do robô e a casa (3, 1).",
                List.of("Num galpão de 7 colunas e 5 linhas, quantas listas a matriz tem? E quantos valores cada uma guarda?",
                        "Matriz é uma tabela de linhas e colunas. Aqui ela é uma lista de linhas, e cada linha é outra lista.",
                        "wall(x, y) diz se a casa é parede. width() conta as colunas e height() conta as linhas do galpão.",
                        "Para ler uma casa, a linha vem primeiro: mapa[y][x]. É o contrário de wall(x, y), e trocar os dois é o erro mais comum.",
                        "Crie uma lista nova para cada linha, dentro do laço. Se a mesma lista entrar várias vezes na matriz, mudar uma linha muda todas."),
                """
                        let tabela = []
                        for linha in 0..2 do
                          let nova = []
                          for coluna in 0..3 do
                            push(nova, linha * 10 + coluna)
                          end
                          push(tabela, nova)
                        end
                        print(tabela)
                        print(tabela[1][2])
                        print(wall(0, 0))""",
                List.of("wall", "width", "height"),
                "O laço de fora percorre y de 0 até height(), e o de dentro percorre x de 0 até width(). Se wall(x, y), ponha 1 na linha; senão, ponha 0. A casa do robô é mapa[y()][x()].",
                "",
                110,
                List.of("#######",
                        "#D.#..#",
                        "#.....#",
                        "#R.#..#",
                        "#######"),
                List.of(), 10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#####",
                                "#...#",
                                "#.#.#",
                                "#D#.#",
                                "#..R#",
                                "#####"), List.of(), null,
                        List.of("[1, 1, 1, 1, 1]", "[1, 0, 0, 0, 1]", "[1, 0, 1, 0, 1]", "[1, 0, 1, 0, 1]",
                                "[1, 0, 0, 0, 1]", "[1, 1, 1, 1, 1]", "1", "0", "0"))),
                Checks.console("[1, 1, 1, 1, 1, 1, 1]", "[1, 0, 0, 1, 0, 0, 1]", "[1, 0, 0, 0, 0, 0, 1]",
                        "[1, 0, 0, 1, 0, 0, 1]", "[1, 1, 1, 1, 1, 1, 1]", "1", "0", "1"));

        add("c57", "Portas ao redor",
                "Escreva uma função que recebe uma casa e devolve a lista das vizinhas livres, na ordem cima, baixo, esquerda e direita. Cada vizinha é um par [x, y]. Imprima as vizinhas da casa do robô e depois as da doca.",
                List.of("Quantas saídas tem um beco? E um cruzamento?",
                        "Cada casa tem até quatro vizinhas. Para cima, y diminui 1. Para baixo, y aumenta 1. Para os lados, só x muda.",
                        "can_move só responde sobre a casa onde o robô está. wall(x, y) responde sobre qualquer casa, sem sair do lugar.",
                        "Um dos galpões não tem parede em volta, e o robô começa na borda. Fora do galpão wall responde true. Já uma matriz sua daria erro se o índice não existisse."),
                """
                        for d in [[0, -1], [1, 0]] do
                          let nx = x() + d[0]
                          let ny = y() + d[1]
                          print([nx, ny])
                          print(wall(nx, ny))
                        end""",
                List.of(),
                "Percorra as quatro diferenças [[0, -1], [0, 1], [-1, 0], [1, 0]]. Some cada uma à casa recebida e use push para guardar [nx, ny] só quando não for parede.",
                "",
                120,
                List.of("#######",
                        "#D#.#.#",
                        "#..R..#",
                        "###.###",
                        "#######"),
                List.of(), 10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("..R..",
                                ".#.#.",
                                "....D"), List.of(), null,
                        List.of("[[2, 1], [1, 0], [3, 0]]", "[[4, 1], [3, 2]]"))),
                Checks.console("[[3, 1], [3, 3], [2, 2], [4, 2]]", "[[1, 2]]"));

        add("c58", "Rastro de tinta",
                "Imagine tinta derramada na doca, espalhando-se de casa em casa. Conte quantas casas ela alcança, incluindo a doca, e imprima o total. O robô não precisa andar.",
                List.of("Num caminho circular, a tinta chega à mesma casa por dois lados. Como contá-la uma vez só?",
                        "Comece com a doca numa fila. Retire a primeira casa, olhe as vizinhas livres e ponha as novas no fim da fila. Quando a fila esvaziar, a tinta parou.",
                        "Marque a casa como visitada no momento em que ela entra na fila. Se marcar só ao sair, outra vizinha pode colocá-la de novo antes disso.",
                        "Guarde as marcas numa matriz do tamanho do galpão, como no contrato 56. Consultar visto[y][x] é mais rápido do que procurar a casa numa lista.",
                        "Casas cercadas por paredes ficam sem tinta. Por isso contar todas as casas livres não resolve."),
                """
                        // um corredor de 4 casas, numeradas de 0 a 3
                        let visto = [false, true, false, false]
                        let fila = [1]
                        while len(fila) > 0 do
                          let casa = remove(fila, 0)
                          print(casa)
                          for v in [casa - 1, casa + 1] do
                            if v >= 0 and v < 4 and not visto[v] then
                              visto[v] = true
                              push(fila, v)
                            end
                          end
                        end""",
                List.of(),
                "Monte a matriz visto com false em tudo e marque a doca. Some 1 ao total para cada casa retirada da fila. Uma vizinha só entra se não for parede e se visto[ny][nx] ainda for false.",
                "",
                140,
                List.of("########",
                        "#D...#.#",
                        "#.##.#.#",
                        "#R...###",
                        "########"),
                List.of(), 10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#########",
                                "#..#...##",
                                "#.D..#.R#",
                                "#..#...##",
                                "####.####",
                                "##.....##",
                                "#########"), List.of(), null, List.of("22"))),
                Checks.console("10"));

        add("c59", "Ondas de distância",
                "Calcule quantos passos separam a doca de cada casa. Imprima quatro distâncias, nesta ordem: a da própria doca, a do robô, a da estante de caixa e a da estante de chip. Uma casa sem caminho vale -1.",
                List.of("Se uma casa está a 3 passos da doca, que distâncias as vizinhas dela podem ter?",
                        "É o rastro de tinta com um número no lugar da marca. A doca vale 0, as vizinhas valem 1, as vizinhas delas valem 2, e assim por diante.",
                        "Essa busca por camadas se chama busca em largura, ou BFS. A fila garante que as casas mais perto saem antes, então a primeira distância que uma casa recebe já é a menor.",
                        "Comece a matriz com -1 em tudo. O -1 faz dois papéis: diz que a casa ainda não foi visitada e, no fim, que não há caminho até ela.",
                        "Paredes obrigam a dar a volta. Por isso subtrair as colunas, como no contrato 29, não serve aqui."),
                """
                        // um corredor de 4 casas: a partida é a casa 1
                        let dist = [-1, 0, -1, -1]
                        let casa = 1
                        dist[casa - 1] = dist[casa] + 1
                        dist[casa + 1] = dist[casa] + 1
                        print(dist)""",
                List.of(),
                "Ao retirar a casa [cx, cy] da fila, olhe as vizinhas livres. Se dist[ny][nx] == -1, guarde dist[cy][cx] + 1 e ponha a vizinha na fila. A distância do robô é dist[y()][x()].",
                "",
                160,
                List.of("########",
                        "#RD#a#b#",
                        "#..#.###",
                        "#......#",
                        "########"),
                List.of(), 10, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#########",
                                "#a#..b..#",
                                "###.###.#",
                                "#D......#",
                                "#..###.R#",
                                "#########"), List.of(), null, List.of("0", "7", "-1", "6"))),
                Checks.console("0", "1", "6", "-1"));

        add("c60", "O labirinto",
                "Entregue todos os pedidos em dois labirintos. No terceiro mapa há um pedido só, e o robô precisa usar o menor número de passos possível, da partida à estante e da estante à doca.",
                List.of("O robô está numa casa com distância 5 até o alvo. Para qual vizinha ele deve ir?",
                        "Chefão da trilha: nenhum comando novo. Ir na direção do alvo termina num beco, então calcule antes de andar.",
                        "Faça a busca em largura partindo do alvo, não do robô. Assim cada casa sabe quantos passos faltam, e basta andar para uma vizinha com valor um menor.",
                        "São duas buscas por entrega: uma com a estante como alvo e outra com a doca. Uma função ir(tx, ty) serve para as duas.",
                        "Cálculos grandes cabem num tick: as operações que o robô não usa acumulam, até 100 mil.",
                        "Desafio extra: a doca e as paredes não mudam de lugar. Guarde o mapa de distâncias dela e calcule uma vez só."),
                """
                        // um corredor de 4 casas: o alvo é a casa 3
                        let dist = [3, 2, 1, 0]
                        let casa = 0
                        while dist[casa] > 0 do
                          if dist[casa + 1] == dist[casa] - 1 then
                            casa = casa + 1
                          end
                          print(casa)
                        end""",
                List.of(),
                "Transforme a busca do contrato 59 numa função que recebe o alvo e devolve a matriz. Em ir(tx, ty), enquanto não chegar, procure a direção cuja vizinha não é parede e vale dist[y()][x()] - 1.",
                "",
                250,
                List.of("#############",
                        "#D....#....a#",
                        "####.##.###.#",
                        "#R.....#....#",
                        "#.###.##.##.#",
                        "#...#....#b.#",
                        "#############"),
                List.of(new Arrival("caixa", 0), new Arrival("chip", 0), new Arrival("caixa", 0), new Arrival("chip", 0)),
                300, Scenario.Rules.NORMAL,
                List.of(new Contract.Case(List.of("#############",
                                "#.....#....a#",
                                "#.###.#.###.#",
                                "#...#D#..c#.#",
                                "#.#.###.#.#.#",
                                "#R#.....#..b#",
                                "#############"),
                                List.of(new Arrival("caixa", 0), new Arrival("tela", 0), new Arrival("chip", 0), new Arrival("caixa", 0)),
                                null, null),
                        new Contract.Case(List.of("###########",
                                "#R........#",
                                "#.#.#####.#",
                                "#.#.#...#.#",
                                "#.#...#a..#",
                                "#.#####.#.#",
                                "#D......#.#",
                                "###########"),
                                List.of(new Arrival("caixa", 0)), null, null)),
                Checks.rules(Rule.SHORTEST_ROUTE_IF_SINGLE_ORDER));
    }

    private Curriculum() {
    }

    private static void add(String id, String title, String goal, List<String> lesson, String example, List<String> unlocks,
                            String hint, String starter, long reward, List<String> plan, List<Arrival> orders,
                            int maxTicks, Scenario.Rules rules) {
        add(id, title, goal, lesson, example, unlocks, hint, starter, reward, plan, orders, maxTicks, rules, List.of(), Checks.NONE);
    }

    private static void add(String id, String title, String goal, List<String> lesson, String example, List<String> unlocks,
                            String hint, String starter, long reward, List<String> plan, List<Arrival> orders,
                            int maxTicks, Scenario.Rules rules, Checks checks) {
        add(id, title, goal, lesson, example, unlocks, hint, starter, reward, plan, orders, maxTicks, rules, List.of(), checks);
    }

    private static void add(String id, String title, String goal, List<String> lesson, String example, List<String> unlocks,
                            String hint, String starter, long reward, List<String> plan, List<Arrival> orders,
                            int maxTicks, Scenario.Rules rules, List<Contract.Case> extraCases) {
        add(id, title, goal, lesson, example, unlocks, hint, starter, reward, plan, orders, maxTicks, rules, extraCases, Checks.NONE);
    }

    private static void add(String id, String title, String goal, List<String> lesson, String example, List<String> unlocks,
                            String hint, String starter, long reward, List<String> plan, List<Arrival> orders,
                            int maxTicks, Scenario.Rules rules, List<Contract.Case> extraCases,
                            Checks checks) {
        Contract c = new Contract(id, CONTRACTS.size() + 1, title, goal, lesson, example.strip(), unlocks, hint,
                starter, reward, plan, orders, maxTicks, rules, extraCases, checks);
        CONTRACTS.put(id, c);
        for (String word : unlocks) {
            if (TAUGHT_BY.putIfAbsent(word, c) != null) {
                throw new IllegalStateException(word + " ensinado duas vezes");
            }
        }
    }

    public static Optional<Place> place(Contract c) {
        for (Chapter ch : CHAPTERS) {
            int first = CONTRACTS.get(ch.first()).number();
            int last = CONTRACTS.get(ch.last()).number();
            if (c.number() >= first && c.number() <= last) {
                return Optional.of(new Place(ch, c.number() - first + 1, last - first + 1));
            }
        }
        return Optional.empty();
    }

    public static boolean startsBroken(Contract c) {
        return BROKEN.contains(c.id());
    }

    public static List<Chapter> chapters() {
        return CHAPTERS;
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
        return learned(completed, Set.of());
    }

    /** Como {@link #learned(Set)}, mais as palavras que o jogador já usava quando mudaram de contrato. */
    public static Set<String> learned(Set<String> completed, Set<String> kept) {
        Set<String> learned = new HashSet<>(kept);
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
        return refusal(completed, Set.of());
    }

    public static Function<String, String> refusal(Set<String> completed, Set<String> kept) {
        Set<String> learned = learned(completed, kept);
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
        return vocabulary(completed, Set.of());
    }

    public static Vocabulary vocabulary(Set<String> completed, Set<String> kept) {
        return refusal(completed, kept)::apply;
    }

    /** Tudo que a trilha ensina, na ordem (o cliente usa para montar o manual). */
    public static List<String> syllabus() {
        return new ArrayList<>(TAUGHT_BY.keySet());
    }

    public static Optional<Contract> teacherOf(String word) {
        return Optional.ofNullable(TAUGHT_BY.get(word));
    }
}

# Armazém Autônomo — Ementa de programação em 60 contratos

Proposta curricular para revisão antes da implementação. Público adulto sem experiência em programação. Ao final, o jogador deverá conseguir explicar uma decisão do robô, escrever e depurar uma estratégia e demonstrar que ela funciona em um mapa desconhecido.

## Recorte do curso DevPauloCunha

A referência é a trilha “Do zero a engenheiro de software na era da IA” em `curso/trilha.md`. A ementa detalhada disponível é da etapa inicial, fora deste recorte. Os 60 desafios abaixo são uma adaptação dos objetivos da trilha.

- **Etapa 3, pensamento computacional.** Antes do primeiro comando, traçar um caminho sem código. Depois, dividir entregas em partes e reconhecer padrões.
- **Etapa 5, primeiro código.** Variáveis, condições, repetições e funções na [linguagem do jogo](linguagem.md). Os conceitos se transferem para Python, mas a sintaxe aqui é a dos robôs.
- **Etapa 6, leitura e correção.** Prever resultados desde a primeira aula. Depois, consertar programas de terceiros com o replay.
- **Etapas 8 e 9, revisão e testes.** Conferir uma solução sugerida e testar variantes. Uma sugestão pronta faz o papel de segunda opinião. Nenhuma conta de IA é necessária.

Ficam de fora informática básica, segurança digital, ferramentas externas e publicação de software. Listas, frota e busca em mapas são aplicações próprias do jogo.

## Como jogar cada aula

1. **Prever.** Mostrar o mapa e perguntar o que vai acontecer antes de abrir o exemplo.
2. **Aprender.** Apresentar o problema em linguagem comum, explicar o termo novo e mostrar um trecho curto que roda naquela aula.
3. **Praticar.** Alterar o exemplo, executar e comparar a previsão com o replay.
4. **Dominar.** No último contrato de cada capítulo, resolver uma variante sem comandos novos. As dicas continuam disponíveis.

Cada linha descreve uma missão e uma prova observável. Quando houver vários casos, o mesmo programa deve passar em todos. Números de pedidos são metas propostas. Limites de tempo serão calibrados com soluções de referência. A primeira versão deve aceitar soluções alternativas corretas.

## 1. Pensar como programador · 01–05

Um algoritmo é uma sequência de passos para resolver um problema. Começar contando casas e narrando a viagem.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 01 | Quatro passos · sequência | Aponte o caminho até a doca. Cada `move(east)` anda uma casa à direita e consome uma unidade de tempo, o tick. | Chegar em quatro movimentos com a caixa inicial. Entrega automática. |
| 02 | A parada certa · ordem | Pare na estante e use `pick()` para pegar a caixa. | A caixa aparece na mão antes de chegar à doca. |
| 03 | Entrega manual · decomposição | Divida a viagem em ir, pegar, seguir e entregar com `drop()`. | Concluir uma entrega sem ajuda automática. |
| 04 | Caminho de volta · direção | A doca está atrás da partida. Use `west` para voltar à esquerda. | Ultrapassar a posição inicial na volta e entregar. |
| 05 | **Chefão — Doca escondida** | A estante fica à direita e a doca à esquerda da partida. Planeje a segunda viagem a partir da doca. | Entregar duas caixas em viagens consecutivas. |

**Medalha** — Primeira rota. **Extra** — eliminar movimentos desnecessários.

## 2. Guardar informações · 06–11

Uma variável dá nome a um valor. Acompanhar o valor antes e depois de cada mudança.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 06 | Direção com nome · `let` | Guarde `east` em `ida` e use `move(ida)`. | Chegar à estante usando a direção guardada. Como treino, trocar o valor para o mapa espelhado. |
| 07 | Mudança de rumo · atribuição | Mude `rumo` de `north` (subir) para `south` (descer) usando `=` sem repetir `let`. | Buscar acima da partida e entregar abaixo. |
| 08 | Etiquetas · texto e número | Use `print` para mostrar o texto “caixa” e o número 2. Compare `2 + 1` com `"2" + "1"`. | O console mostra 3 e 21 nessa ordem. |
| 09 | Saldo da carga · soma e subtração | Comece com zero. Some um depois de pegar e subtraia um depois de entregar. | Imprimir 0, 1 e 0 em acordo com a carga real. |
| 10 | Caixas por lote · agrupamento | Calcule o total de 3 lotes de 4 com `*`. Use `/` para descobrir quantas viagens de 2 itens completam o serviço. | Imprimir 12 itens e 6 viagens. |
| 11 | **Chefão — Fechamento** | Faça duas entregas e atualize o saldo. Cada entrega vale 5 e cada viagem custa 2. | Entregar ambas e imprimir os saldos 3 e 6. |

**Medalha** — Conferente. **Extra** — mudar o custo em um só lugar e prever o novo saldo.

## 3. Tomar decisões · 12–18

Uma condição é uma pergunta de resposta sim ou não. O robô representa essas respostas por `true` e `false`.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 12 | Tem passagem? · booleanos | Consulte `can_move(east)` antes de andar e imprima a resposta. | Obter verdadeiro no corredor e falso diante da parede. |
| 13 | Posso avançar? · `if then end` | Execute o passo apenas quando houver passagem. | Avançar no mapa livre e permanecer parado no outro, sem bater. |
| 14 | Caixa ou chip · `else` | Leia o primeiro pedido com `order(0)`. Use `==` para comparar e `=` para guardar. | Entregar o produto certo em duas variantes com pedidos diferentes. |
| 15 | Terceira opção · `elif` | Acrescente uma rota para tela entre as alternativas anteriores. | Resolver cada um dos três pedidos possíveis. |
| 16 | Mãos vazias · ausência | `holding()` informa a carga. `nil` significa ausência. Use `!=` para testar se já há carga. | Entregar começando com ou sem caixa, sem coleta desnecessária. |
| 17 | Regras combinadas · lógica | Use `and` para exigir duas condições, `or` para aceitar uma delas e `not` para inverter uma resposta. | Avançar apenas com caminho livre e carga de caixa ou chip. Testar também vazio e bloqueado. |
| 18 | **Chefão — Triagem** | Escolha o produto, confira a carga inicial e adapte a rota a uma passagem fechada. | Passar em três mapas sem batidas nem coleta errada. |

**Medalha** — Despachante. **Extra** — prever qual ramo será executado antes de cada teste.

## 4. Automatizar tarefas · 19–25

O `if` testa uma vez. O `while` volta a testar depois de cada repetição.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 19 | Até a marca · contador | Comece em 0. Enquanto o contador for menor que 4, ande e some 1. Use `while ... do ... end`. | Parar após quatro passos sem executar o quinto. |
| 20 | Rota circular · repetição | Envolva uma viagem completa em `while true`. Termine cada volta na partida. | Entregar oito caixas. Liberar turnos livres. |
| 21 | Chegou pedido? · espera | Consulte `order_count()`. Com fila vazia, use `wait()` para passar um tick. | Atender três chegadas espaçadas sem buscar antes da hora. |
| 22 | Endereço variável · coordenadas | Compare `x()` e `y()` com `shelf_x(item)` e `shelf_y(item)`. A coluna cresce à direita e a linha para baixo. | Chegar à estante em duas posições diferentes. |
| 23 | Quanto andei? · acumulador | Some as distâncias de duas viagens horizontais até a doca indicada por `dock_x()` e `dock_y()`. | Entregar e imprimir a soma dos passos de retorno medida no replay. |
| 24 | Saída de emergência · `break` | Procure uma abertura e saia do laço ao encontrá-la. Use `tick()` para limitar a busca. | Encontrar a passagem ou encerrar a busca em dez ticks quando ela faltar. |
| 25 | **Chefão — Plantão** | Receba pedidos em horários diferentes e navegue por coordenadas. | Entregar seis pedidos em dois mapas sem insistir contra paredes. |

**Medalha** — Automação. **Extra** — reduzir esperas com pedidos disponíveis.

## 5. Organizar código · 26–31

Uma função dá nome a uma tarefa. Parâmetros são informações que ela recebe ao ser chamada.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 26 | Uma viagem · `fn` | Extraia a sequência repetida para `entregar()`. | Duas chamadas completam duas viagens. |
| 27 | Direção de entrada · parâmetro | Crie `andar(direcao)` para percorrer um trecho livre. | Usar a mesma função na ida e na volta. |
| 28 | Destino · dois parâmetros | Escreva `ir(tx, ty)` para chegar a uma coluna e linha em piso livre. | Visitar estante e doca com endereços diferentes. |
| 29 | Função que responde · `return` | Calcule a distância entre duas colunas, sempre positiva ou zero. | Testar 2 e 5, 5 e 2, 2 e 2. Obter 3, 3, 0. |
| 30 | Dentro e fora · escopo | Separe o contador local de passos do total global de entregas. | O primeiro reinicia por viagem e o segundo termina em 3. |
| 31 | **Chefão — Central de rotas** | Combine funções de seleção, deslocamento e entrega. | Atender quatro produtos com posições trocadas entre dois mapas. |

**Medalha** — Organizador. **Extra** — alterar a navegação em uma única função.

## 6. Encontrar erros · 32–36

Antes de editar, indique o primeiro momento em que o resultado real difere do esperado. Cada missão começa com código que contém um defeito.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 32 | A linha que falta · sintaxe | Leia a mensagem do editor e encontre o bloco sem `end`. | Compilar e entregar uma caixa. |
| 33 | Uma casa a mais · rastreamento | Use `print` para comparar o contador com a posição. Investigue o uso de `<=` (menor ou igual) no lugar de `<`. | Parar na estante sem ultrapassá-la. |
| 34 | Preso na repetição · depurador | Clique no número da linha de movimento para pausar o replay ali. No Inspetor, descubra por que o contador não muda. | Corrigir o incremento e sair do laço após três passos. |
| 35 | Pedido esquecido · variável observada | Marque o olho ao lado de item para pausar quando ele mudar. Descubra onde o programa mantém o pedido anterior. | Entregar caixa, chip e caixa nessa ordem. |
| 36 | **Chefão — Revisão de turno** | Teste uma sugestão de código que funciona apenas se houver pedido na partida. Encontre um caso que a contradiz e corrija. | Passar com chegada imediata e tardia, sem quebrar o caso que já funcionava. |

**Medalha** — Detetive. **Extra** — reproduzir a falha com o menor número de ações.

## 7. Trabalhar com dados · 37–43

Uma lista guarda vários valores em ordem. O índice é o número da posição e começa em zero.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 37 | Endereços · lista | Crie `[2, 4, 6]` e consulte as posições 0 e 2. | Visitar as colunas 2 e 6 nessa ordem. |
| 38 | Estante transferida · atualização | Substitua o segundo endereço com `estantes[1] = 5`. | Imprimir 2, 5, 6 e coletar na nova posição. |
| 39 | Inventário · tamanho | Use `len` e um contador para visitar cada estante uma vez. | Esgotar quatro estantes de uma unidade sem acessar o índice 4. |
| 40 | Ler a fila · iteração | `orders()` lista os pedidos pendentes. Use `for item in orders() do` para ler um por vez. | Imprimir a fila em ordem, inclusive nomes repetidos. |
| 41 | Viagem em lote · intervalo | `for i in 0..3` percorre 0, 1 e 2. Limite a coleta à quantidade disponível e à capacidade de três. | Entregar cinco unidades em duas viagens, sem coleta extra. |
| 42 | Separar produtos · filtro | Comece com `[]`. Use `push(lista, item)` para acrescentar só os pedidos de chip. | Obter dois chips de uma fila mista e uma lista vazia de outra. |
| 43 | **Chefão — Carga exata** | Monte lotes a partir dos pedidos pendentes. Releia a fila após cada descarga. | Atender sete pedidos mistos em três viagens, voltando sem sobras. |

**Medalha** — Inventarista. **Extra** — testar uma fila cujo tamanho seja múltiplo de três.

## 8. Coordenar robôs · 44–49

Dois robôs podem agir no mesmo tick. Cada um tem suas próprias variáveis, mas ambos usam o mesmo chão e atendem a mesma fila.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 44 | Duas cabines · abas individuais | Programe R0 e R1 em corredores separados. | Cada robô conclui uma entrega. |
| 45 | Uma equipe · aba Comum | Compartilhe a função de viagem. Use `robot_id()` para distinguir os robôs numerados de zero em diante. | Cada um imprime seu número e atende um produto diferente. |
| 46 | Distribuir cartas · divisão de trabalho | Use `robot_count()` e uma variável vez. Depois do último robô, volte a zero. | Com três robôs, distribuir quatro produtos para 0, 1, 2 e 0, sem duplicação. |
| 47 | Vez de passar · prioridade | Ao encontrar a passagem ocupada, um robô espera e o outro segue pela lateral. | Cruzar o corredor nos dois sentidos sem ficar frente a frente indefinidamente. |
| 48 | Pedido disputado · reserva | Uma reserva dá a um robô o direito de atender o pedido. Consulte `claimed(i)` e só busque se `claim(i)` responder verdadeiro. | Dois robôs disputam um pedido. Apenas o vencedor coleta. |
| 49 | **Chefão — Hora do pico** | Combine divisão, reserva e desvio com três robôs e duas docas. | Entregar 12 pedidos. Cada robô participa e as duas docas recebem carga. |

**Medalha** — Coordenador. **Extra** — repetir sem colisões. No 48 e no 49, emprestar o módulo Despacho, conjunto de comandos de reserva, sem exigir compra na loja.

## 9. Construir algoritmos · 50–55

O mesmo conjunto de pedidos pode ser pesquisado ou organizado de formas diferentes. Prever a ordem de saída antes de rodar.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 50 | Procurar uma peça · busca linear | Leia os itens um por vez. Devolva o primeiro índice procurado ou `nil` se faltar. | Testar item no início, repetido, ausente e lista vazia. |
| 51 | Mais perto · mínimo | Guarde o menor percurso visto e a posição correspondente. Em empate mantenha o primeiro. | Em [7, 3, 3, 8], escolher o índice 1. |
| 52 | Rota ordenada · seleção | Ache o menor valor e troque-o com o primeiro. Repita no trecho ainda desordenado. | Transformar [6, 2, 6, 4] em [2, 4, 6, 6] sem perder repetições. |
| 53 | Desfazer a rota · pilha | Guarde as direções de retorno com `push`. `pop` retira e devolve a última. | Desfazer três movimentos na ordem inversa e voltar à partida. |
| 54 | Ordem de chegada · fila | Acrescente ao final com `push`. `remove(fila, 0)` retira e devolve o primeiro. | Atender A, B e C nessa ordem, mesmo se C chegar durante A. |
| 55 | **Chefão — Dois despachos** | Compare atender por chegada e atender o endereço mais próximo, partindo da mesma doca e retornando a ela. | Imprimir as duas sequências corretas e a soma dos passos de cada uma. Explicar por que podem empatar. |

**Medalha** — Analista. **Extra** — encontrar um caso em que mudar a ordem altera a espera do primeiro cliente, mesmo com distância total igual.

## 10. Resolver problemas avançados · 56–60

Uma matriz é uma tabela de linhas e colunas. Nesta etapa há um robô, sem trânsito ou mão única. Cada movimento custa um tick. Assim, contar passos basta para comparar caminhos.

| Nº | Missão e conceito | Tarefa | Como conferir |
|---|---|---|---|
| 56 | Desenhar o piso · matriz | Use `width()` e `height()` para contar colunas e linhas. Crie uma lista nova por linha. Marque paredes com `wall(x, y)`. | Conferir `mapa[y][x]` em um canto, um corredor e uma parede interna num mapa retangular. |
| 57 | Portas ao redor · vizinhos | Teste cima, baixo, esquerda e direita. Descarte paredes e posições fora do mapa. | Listar apenas as saídas válidas de um beco e de um cruzamento. |
| 58 | Rastro de tinta · visitados | Coloque a doca na fila. Marque cada vizinha livre ao entrar na fila para evitar repetições. | Contar todas as casas alcançáveis uma vez, mesmo com um caminho circular. |
| 59 | Ondas de distância · busca em largura | Marque a doca com 0. Ao retirar uma casa da fila, dê às vizinhas inéditas sua distância mais 1. Essa busca por camadas é chamada BFS. | A doca vale 0, as vizinhas valem 1 e uma casa isolada mantém -1. Conferir também uma distância que exige contorno. |
| 60 | **Chefão — O labirinto** | Calcule as distâncias a partir da estante. Ande para uma vizinha com valor um menor. Repita com a doca como alvo. | Entregar quatro pedidos em dois labirintos. Em uma prova com um único pedido, igualar o menor número de passos calculado pelo jogo. |

**Medalha** — Mestre de rotas. **Extra** — reaproveitar o mapa de distâncias quando o alvo e o piso não mudarem.

## Apoio ao jogador

- **Mapa de aprendizagem.** Mostrar os dez capítulos, o contrato atual e a próxima habilidade. Permitir rever exemplos e refazer missões sem receber a recompensa inicial de novo.
- **Dicas em três níveis.** Primeiro uma pergunta, depois uma pista no replay e por fim um trecho parcial. No 46, perguntar quem recebe a quarta carta, mostrar os valores 0, 1, 2, 3 de vez e só então sugerir `if vez == robot_count() then vez = 0 end`.
- **Tentativa antes da comparação.** Após a primeira execução, liberar uma sugestão comentada. Pedir ao jogador que preveja um caso em que ela falha e verifique no replay. Não enviar scripts a serviços externos.
- **Vitória e domínio.** O chefão concede a medalha. Desafios extras são opcionais. Falha mostra o primeiro resultado divergente com o tick e o robô, quando houver.

## Plano de transição e validação

1. Versionar o currículo. Manter os identificadores antigos separados dos novos. O antigo contrato 15 trata de listas e o novo 15 trata de condições.
2. Preservar scripts, saldo, compras, funções aprendidas, filiais e acesso já concedido aos turnos livres. Para novatos, liberar uma prática livre guiada após o 05 com rotas simples. Abrir a economia completa no 20, após a automação.
3. Reconhecer competências já comprovadas. Por exemplo, quem concluiu o antigo 17 já dividiu produtos entre robôs. Oferecer uma prova de capítulo para as lacunas e permitir revisão sem bloquear funções adquiridas. Evitar pagar duas vezes por conteúdo equivalente.
4. Implementar verificações de console, posições, eventos e múltiplas variantes antes de publicar exercícios que dependam delas. Comparar resultados, sem procurar palavras específicas no código. Exercícios de cálculo devem variar os dados para desencorajar respostas fixas.
5. Para cada contrato, executar o exemplo e uma solução válida com o vocabulário disponível. Testar também um erro típico e conferir se a dica explica o problema. Nos chefões, validar um mapa alternativo.
6. Pilotar 01–11 com iniciantes antes de produzir os demais. Observar em que aula pedem ajuda, se conseguem explicar a solução e se repetem o raciocínio em outro mapa.

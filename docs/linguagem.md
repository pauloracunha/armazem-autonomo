# Linguagem dos robôs

Linguagem pequena, com blocos fechados por `end` (estilo Lua). Quebras de linha não importam.
Comentários começam com `//`.

## Valores

| Tipo | Exemplo |
|---|---|
| número (inteiro) | `42`, `-3` |
| texto | `"parafuso"` |
| booleano | `true`, `false` |
| vazio | `nil` |
| lista | `[1, "chip", [2, 3]]`, `[]` |

`nil` e `false` são falsos; todo o resto é verdadeiro (inclusive `0`, `""` e `[]`).

## Variáveis

```
let total = 0        // declara
total = total + 1    // atualiza (precisa ter sido declarada)
```

`let` no nível principal cria uma variável global. Dentro de `fn`, cria uma variável local da função.

## Operadores

| Precedência | Operadores |
|---|---|
| maior | `-x` (negativo) |
| | `*` `/` (divisão inteira) `%` (resto da divisão: `7 % 3` é 1) |
| | `+` `-` (`+` com texto concatena) |
| | `==` `!=` `<` `<=` `>` `>=` |
| | `not` |
| | `and` |
| menor | `or` |

`and` e `or` são de curto-circuito e devolvem um dos operandos (`nil or 7` → `7`).

## Controle

```
if cond then
  ...
elif outra then
  ...
else
  ...
end

while cond do
  if pronto then break end
end

for item in lista do     // uma vez para cada item
  ...
end

for i in 0..n do         // i = 0, 1, ..., n - 1
  ...
end
```

`break` sai do `while` ou do `for` mais interno. No `for` sobre uma lista, itens incluídos com `push` durante o
laço também são visitados (útil numa busca em largura). O intervalo `a..b` só existe no `for`.

## Listas

```
let estantes = [2, 4, 6, 8]
print(estantes[0])       // 2 (o primeiro item é o 0)
estantes[0] = 3          // troca um item
push(estantes, 10)       // põe no fim
let ultimo = pop(estantes)       // tira do fim e devolve (nil se vazia)
let primeiro = remove(estantes, 0)   // tira o item 0 e devolve
print(len(estantes))     // quantos itens (len também mede texto)
let grade = [[0, 0], [0, 0]]
grade[1][0] = 5
```

Listas são passadas por referência: uma função que recebe uma lista e faz `push` muda a lista de quem chamou.
`==` compara os itens (`[1, 2] == [1, 2]` é `true`). Ler ou trocar um índice fora da lista é erro (para crescer,
use `push`).

Limites: 10.000 itens por lista, 10.000 caracteres por texto e cerca de 200.000 itens guardados por robô
(contando todas as listas e textos que ele alcança pelas variáveis).

## Funções

```
fn distancia(a, b)
  if a > b then return a - b end
  return b - a
end
```

Funções ficam no nível principal e podem ser chamadas antes de declaradas. Recursão é permitida,
com limite de profundidade.

## Funções do robô

**Ações**: gastam 1 tick.

| Função | Efeito | Retorna |
|---|---|---|
| `move(dir)` | anda 1 casa (`north`, `south`, `east`, `west`) | `true` se andou |
| `pick()` | pega o item da prateleira onde está | `true` se pegou |
| `drop()` | entrega, na doca, todo item carregado que tem pedido pendente (o mais antigo de cada item; pedido reservado com `claim` só por quem reservou). Numa estante do mesmo item, devolve 1 unidade | `true` se entregou/devolveu |
| `wait()` | não faz nada | `true` |

**Sensores**: instantâneos, não gastam tick.

| Função | Retorna |
|---|---|
| `x()`, `y()` | posição do robô (y cresce para o sul) |
| `holding()` | item na mão ou `nil` |
| `order_count()` | pedidos que já chegaram e esperam entrega |
| `order(i)` | item do i-ésimo pedido esperando entrega (0 = mais antigo) ou `nil` |
| `shelf_x(item)`, `shelf_y(item)` | posição da prateleira do item ou `nil` |
| `dock_x()`, `dock_y()` | posição da doca mais próxima |
| `can_move(dir)` | `true` se a casa vizinha está livre (sem parede e sem robô) |
| `robot_id()`, `robot_count()` | id deste robô (começa em 0) e total de robôs |
| `orders()` | lista com o item de cada pedido esperando entrega, do mais antigo ao mais novo |
| `wall(x, y)` | `true` se a casa é parede (ou fica fora do galpão); estantes e docas não são parede |
| `width()`, `height()` | tamanho do galpão em casas |
| `tick()` | tick atual |
| `print(v)` | escreve no console |

**Módulos**: sensores comprados na árvore de melhorias. Sem o módulo, o código não compila e a
mensagem de erro diz qual módulo comprar. Ao abrir uma filial, as funções dos módulos que o jogador
já teve (e as dos mutadores que já usou) continuam compilando, mesmo que a melhoria tenha zerado: sem
a melhoria elas respondem o neutro (`cargo_cap()` é 1, `broken()` é `false`, `repair()` só espera,
`order_qty(i)` é 1). No desafio do dia as funções dos mutadores compilam sempre.

| Função | Módulo | Retorna |
|---|---|---|
| `order_deadline(i)`, `order_value(i)` | Scanner de pedidos | prazo (tick) e valor do pedido i |
| `path_dir(x, y)` | Navegação GPS | direção do primeiro passo do menor caminho até (x, y), ignorando robôs; `nil` se já chegou ou não há caminho |
| `robot_x(i)`, `robot_y(i)` | Radar de frota | posição do robô i ou `nil` |
| `stock(x, y)` | Mapa de estoque | unidades na estante em (x, y) ou `nil` |
| `nearest_x(item)`, `nearest_y(item)` | Mapa de estoque | estante do item mais perto a pé, preferindo as que têm estoque |
| `claim(i)` | Central de despacho | reserva o pedido i; `false` se ele já tinha dono |
| `claimed(i)` | Central de despacho | o pedido i já está reservado? |
| `cargo_count()`, `cargo(i)` | Caçamba dupla | quantos itens o robô carrega / o item i da caçamba |
| `cargo_cap()` | Caçamba dupla | quantos itens cabem na caçamba (1, 2 ou 3) |

**Estoque (turnos livres)**: cada estante começa com 4 unidades (8 com Estoque reforçado) e recebe 1 a
cada 6 ticks (3 com Reposição rápida). `pick()` numa estante vazia falha. Os galpões maiores têm
várias estantes do mesmo produto; `shelf_x/shelf_y` continuam apontando a primeira (linha a linha).

**Caçamba**: com Caçamba dupla/tripla, `pick()` empilha até 2/3 itens; `holding()` devolve o primeiro.

## Depurar no replay

Cada turno executado à mão (contrato, turno livre ou desafio) grava, tick a tick, a linha em que cada robô
pediu a ação, a função em que estava e as variáveis naquele momento. A aba **Inspetor** mostra isso no
replay; clicar no número de uma linha cria um ponto de parada, e o 👁 de uma variável pausa o replay quando
ela muda. Os turnos automáticos (enquanto o jogador está fora) não gravam esse rastro.

## Liberação gradual

Nada disso está disponível de uma vez. Cada palavra e função é ensinada por um contrato da trilha
na ordem abaixo.

| Contrato | Novidade |
|---|---|
| 1–5 | 1 · `move`, `east` · 2 · `pick` · 3 · `drop` · 4 · `west` · 5 · duas viagens |
| 6–11 | 6 · `let` · 7 · `north`, `south` · 8 · `print` · 9–11 · saldo, lotes e fechamento |
| 12–18 | 12 · `can_move`, `true`, `false` · 13 · `if`, `then`, `end` · 14 · `else`, `order` · 15 · `elif` · 16 · `holding`, `nil` · 17 · `and`, `or`, `not` · 18 · triagem |
| 19–25 | 19 · `while`, `do` · 20 · `while true` · 21 · `order_count`, `wait` · 22 · `x`, `y`, `shelf_x/y` · 23 · `dock_x/y` · 24 · `break`, `tick` · 25 · plantão |
| 26–31 | 26 · `fn` · 27 · parâmetro · 28 · dois parâmetros · 29 · `return` · 30 · escopo · 31 · central de rotas |
| 32–36 | código com defeito para consertar: 32 · `end` que falta · 33 · `<=` no lugar de `<` · 34 · incremento errado · 35 · pedido lido uma vez só · 36 · revisão de turno |
| 37–43 | 37 · `[]` · 38 · troca pelo índice · 39 · `len` · 40 · `for`, `in`, `orders` · 41 · intervalo `0..n` e caçamba · 42 · `push` · 43 · carga exata |
| 44–49 | 44 · abas R0 e R1 · 45 · aba Comum, `robot_id`, `robot_count` · 46 · divisão de trabalho · 47 · prioridade e desvio · 48 · `claim`, `claimed` · 49 · hora do pico |
| 50–55 | 50 · busca linear · 51 · mínimo · 52 · ordenação por seleção · 53 · pilha e `pop` · 54 · fila e `remove` · 55 · dois despachos |
| 56–60 | 56 · matriz, `wall`, `width`, `height` · 57 · vizinhos · 58 · visitados · 59 · busca em largura · 60 · o labirinto |

Nos contratos 8 a 11, 19, 23, 29, 30, 38, 40, 45 e 55, o programa continua após a última entrega para permitir imprimir o resultado.
No 42, no 50, no 51 e no 52 só vale o console: os pedidos servem para preencher `orders()`. No 41 e no 43, o robô precisa terminar
sem carga sobrando. O console deve conter somente as linhas pedidas. No 9 e no 11, a ordem dos prints em relação às ações também conta.

Os contratos 12 a 18, 21 a 25, 27 a 31, 33, 36, 40 a 43 e 48 a 60 têm vários mapas. O mesmo código roda em cada um e só passa se resolver todos sem bater,
sem `pick()` recusado e sem entregar o que ninguém pediu. Um mapa sem pedidos termina quando o programa acaba, e o
programa precisa acabar antes do fim do turno.

No 44, no 45 e no 49, todo robô precisa entregar. No 45, cada um imprime o seu número e atende um produto diferente. No 48,
coletar mais caixas do que pedidos reprova. No 49, todas as docas precisam receber carga. O 48 e o 49 emprestam a
Central de despacho; nos turnos livres, `claim` e `claimed` continuam dependendo da compra.

No 53, depois de pegar, o robô precisa voltar à partida pelas mesmas casas da ida, na ordem inversa. No 54, as entregas
precisam seguir a ordem de chegada. No 55, além das quatro linhas do console, todos os pedidos precisam ser entregues.

Do 56 ao 59 não há pedidos: só vale o console. No 60, o mapa com um pedido só exige o menor número de passos, da partida
à estante e da estante à doca. Esperar não conta como passo.

Quando uma palavra muda para um contrato mais adiante, quem já podia usá-la continua podendo (`player_kept_words`).

O manual do jogo mostra só o que já foi ensinado.

## Regras da simulação

1. Todos os robôs rodam o **mesmo código**. Use `robot_id()` para dividir o trabalho.
2. A cada tick, cada robô executa até chamar uma ação. Os sensores enxergam o estado do começo do tick.
3. As ações são resolvidas em ordem de id. Um robô não entra numa casa ocupada por outro robô.
4. A cada tick o robô ganha 10.000 operações para rodar entre uma ação e outra; as que ele não usa acumulam até
   100.000, para caber um cálculo grande de vez em quando (como uma busca em largura). Quem passa do que tem sem
   agir gera erro (loop infinito).
5. Os pedidos chegam ao longo do turno. Entregar no prazo paga o valor cheio; atrasado, metade.
6. O turno termina quando o tempo acaba, quando todos os pedidos são entregues ou quando todos os
   robôs encerram o programa. Use um loop com `wait()` para esperar novos pedidos.
7. Uma pane (erro de execução) encerra o turno, mas o que já foi entregue é pago.

## Economia

- **faturamento**: soma dos pagamentos do turno, creditada no saldo
- **árvore de melhorias**: frota, galpão, linhas de produto, operação e módulos; cada nó tem custo e requisitos
- **melhorias contínuas**: compráveis para sempre; o nível n custa base × 1,15ⁿ (Expansão do galpão × 1,8ⁿ,
  Robô extra × 1,4ⁿ)
- **galpões gerados**: a expansão k gera um galpão de (16 + 4k)×(10 + 2k), com 4 + 2k vagas de robô e uma doca
  a mais por nível; o Robô extra só pode ser comprado se houver vaga
- **nível do armazém**: XP de 1 por entrega, +1 no prazo, +1 expressa; do nível L para o L+1 são 100 × L^1,5 XP;
  cada nível acima do 1 dá +2% de pedidos e de faturamento
- **combo**: no turno livre, a n-ésima entrega seguida sem batida (BUMP ou BLOCKED de qualquer robô) paga
  mais min(10% × (n − 1), 100%) do valor; uma batida zera a sequência
- **pedido dourado**: cerca de 2% dos pedidos do turno livre valem 10× (★ na fila)
- **filial**: com o pavilhão e $50.000 faturados na filial atual, abre-se a próxima; saldo, melhorias e níveis
  zeram (módulos, código, contratos e XP ficam) e o prestígio passa a 1 + 0,1 × √(faturamento acumulado ÷ 10.000)
- **mutadores** (escolhidos ao abrir a filial; bônus somados no faturamento):
  mão única +15% (linha par só para leste, ímpar só para oeste), quebra +20% (pane a cada ~120 ações;
  `broken()` e `repair()` ×3), pedido composto +25% (35% dos pedidos pedem 2-3 unidades; `order_qty(i)`),
  estoque compartilhado +20% (estantes do mesmo produto dividem metade da capacidade somada), ruído +15%
  (10% dos movimentos escorregam, evento SLIP)
- **turnos automáticos**: fora do jogo, um turno a cada 10 min (até 8 h); o código salvo do turno livre joga o
  próximo turno uma vez e cada turno fora paga 50% desse faturamento (com os bônus), sem meta nem XP
- **desafio do dia**: mesmo galpão (pavilhão 16×10, 4 robôs, caçamba dupla, todos os módulos) e mesmos pedidos
  para todos, pela data (UTC); um dia em seis sem mutador. Roda o código do turno livre; melhorias, nível e
  prestígio não contam. Ranking: faturamento, depois menos ticks, depois menos tokens. Superar o próprio
  melhor do dia paga a diferença
- **medalhas** (+250 XP cada): nota S, todos no prazo, combo ×2, pedido dourado, 10 turnos livres seguidos sem
  batida, tudo entregue com menos de 40 tokens, 4+ robôs sem batida, 100 turnos, filial, desafio do dia, pódio
- **nota do turno**: cada pedido vale 1 ponto no prazo (0,5 atrasado) e +0,25 se expresso; S com ≥ 90% dos
  pontos e todos entregues, A ≥ 75%, B ≥ 50%, senão C
- **tamanho** e **operações** do código continuam aparecendo no resultado, como informação

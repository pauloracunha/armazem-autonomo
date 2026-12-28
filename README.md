# Armazém Autônomo

Jogo de programação: você escreve o script que controla robôs de um centro de distribuição. Os robôs
buscam itens nas prateleiras e entregam os pedidos na doca.

O jogo ensina a programar **devagar**: uma trilha de 56 **contratos guiados** apresenta um comando
por vez. No primeiro só existem `move` e `east`. `while`, `if`, variáveis, funções, o segundo
robô, listas, `for` e a busca em largura aparecem cada um no contrato que precisa deles, com explicação, exemplo e dica. Usar algo
ainda não ensinado dá um erro amigável dizendo em qual contrato ele aparece.

Os nove primeiros capítulos da [ementa de 60 contratos](docs/ementa-60-contratos.md) ocupam as posições 1 a 55.
O 56 (Caminho mais curto) é provisório, até o capítulo 10 substituí-lo.
A partir do capítulo 3 (Tomar decisões), muitos contratos têm vários mapas e o mesmo código precisa resolver todos.
No capítulo 6 (Encontrar erros), cada contrato começa com um código com defeito para consertar com o replay e o depurador.
Após o 5º, **Treinar** executa o código no contrato atual sem avançar nem pagar a recompensa.
O treino salva o código no editor.

Após o contrato 20 (Rota circular) abrem os **turnos livres**: cada entrega paga (valor cheio no prazo, metade
atrasada), e o lucro compra melhorias numa árvore: mais robôs, galpão maior (com corredores de
estantes repetindo os produtos), estoque e reposição, caçambas de 2-3 itens, novas linhas de produto
e módulos que liberam funções extras (mapa de estoque, central de despacho, GPS, radar).

A progressão não tem teto: as **melhorias contínuas** (prateleiras altas, marca forte, logística
negociada, marketing) podem ser compradas para sempre, cada nível 15% mais caro que o anterior;
depois do pavilhão, a **Expansão do galpão** gera plantas cada vez maiores (20×12, 24×14, …, sempre com
corredores de 2 casas, mais estantes, docas e vagas de robô) e o **Robô extra** preenche as vagas; e
cada entrega dá **XP** para o nível do armazém (+2% de pedidos e de faturamento por nível).

No turno livre, entregas seguidas sem nenhuma batida da frota formam um **combo** (+10% por entrega,
até 2×), cerca de 2% dos pedidos são **dourados** (valem 10×) e cada turno recebe uma **nota** de S a C.

Com o pavilhão e $50 mil faturados, dá para abrir uma **filial**: saldo, melhorias e níveis zeram, mas o
código, os contratos, os módulos e o nível do armazém continuam, e o faturamento vira um multiplicador
permanente (1 + 0,1 × √(faturamento ÷ 10 mil)). Cada filial pode ligar **mutadores** que pagam mais e trazem
problemas novos: mão única, quebra (`repair()`), pedido composto (`order_qty(i)`), estoque compartilhado e ruído.

Para voltar todo dia: enquanto o jogador está fora, o armazém roda **turnos automáticos** com o código salvo
(um a cada 10 min, até 8 h, pagando metade). O **desafio do dia** dá a todos o mesmo galpão e os mesmos
pedidos (sorteados pela data, às vezes com um mutador), com ranking por faturamento, ticks e tamanho do código;
superar o próprio recorde do dia paga a diferença. E **medalhas** premiam técnica: nota S, combo máximo,
10 turnos sem batida, código com menos de 40 tokens, frota de 4 sem batida, pódio no desafio e outras.

Nos turnos livres as estantes têm **estoque limitado** que se repõe aos poucos: com a frota
crescendo, uma estante só não dá conta, e o galpão maior passa a valer pelas estantes extras. As melhorias também exigem contratos concluídos
(o 3º robô, por exemplo, só depois do contrato 47, "Vez de passar", que ensina a evitar travamentos).

Cada turno livre é diferente (quantidade de pedidos, rajadas, pedidos ⚡ urgentes) e premia código
melhor, não só código que funciona:

- **entrega expressa** (até a metade do prazo): +50%;
- **turno completo** antes do fim: +$1 a cada 2 ticks que sobrarem;
- **meta do turno**, sorteada com ele (entregar tudo até o tick N, nenhuma colisão, N expressas,
  tudo no prazo): bônus de 25% do valor dos pedidos.

A demanda cresce com a capacidade comprada (robôs, docas, galpão), e o prazo cresce com o tamanho
do galpão. Depois de cada turno, o relatório de trânsito aponta robôs travados (com link para o
momento no replay) e o chão mostra em vermelho onde houve colisões.

Contratos e turnos livres guardam códigos separados, porque os mapas são outros.

```
fn go_to(tx, ty)
  while x() < tx do move(east) end
  while x() > tx do move(west) end
  while y() < ty do move(south) end
  while y() > ty do move(north) end
end

while true do
  if order_count() == 0 then
    wait()                     // os pedidos chegam ao longo do turno
  else
    let item = order(0)
    go_to(shelf_x(item), shelf_y(item))
    pick()
    go_to(dock_x(), dock_y())
    drop()                     // $$$
  end
end
```

## Destaques técnicos

- **Linguagem própria, interpretador do zero**: lexer → parser descendente recursivo → AST →
  compilador para bytecode → máquina virtual de pilha. Sem bibliotecas de parsing.
- **VM retomável**: ao chamar uma ação (`move`, `pick`…) a VM pausa e devolve o controle ao
  simulador. Vários robôs rodam no mesmo tick de forma **determinística**, sem threads.
- **Execução segura no servidor**: o código do jogador nunca vira código Java. Há limite de
  operações por tick (detecta loop infinito), de profundidade de chamadas e de tamanho do código.
- **Simulação determinística**: mesma entrada, mesmo resultado. Os pedidos de cada turno vêm de
  uma semente (jogador + número do turno). Por isso o **dinheiro é calculado no servidor**: o
  cliente só envia o código.
- **Economia persistida**: PostgreSQL + Spring Data JPA + Flyway. Bloqueio otimista (`@Version`)
  impede gastar o mesmo saldo duas vezes em compras simultâneas. Os testes usam H2 em modo
  PostgreSQL com as mesmas migrações.
- **Currículo como dados de domínio**: `Curriculum` define os contratos (planta, pedidos, aula,
  o que cada um ensina). O compilador recebe um `Vocabulary` e as funções bloqueadas, e recusa o
  que não foi ensinado. Um teste garante que todo contrato tem solução usando **só** o vocabulário
  liberado até ele, e que o código do contrato anterior não basta (o conceito novo é necessário).
- **Scripts por robô**: aba Comum + uma aba por robô, compiladas juntas (`FleetProgram`); erros
  de compilação e de execução apontam a aba e a linha certas.
- **Árvore de melhorias como regras de domínio**: `UpgradeCatalog` (nós, custos, requisitos) e
  `WarehouseBuilder` (planta, frota, pedidos, prazos e valores a partir do que foi comprado).
  Módulos liberam funções da linguagem: sem o módulo, o compilador recusa a chamada e diz o que comprar.
- **API REST com Spring Boot 4**: erros no padrão RFC 9457 (`ProblemDetail`); erro de compilação
  volta como 422 com linha e coluna.
- **Solução de referência testada** em todos os tamanhos de galpão, garantindo que cada configuração dá lucro.
- **Frontend de jogo sem frameworks**: renderizador isométrico em pixel art (canvas de baixa
  resolução com escala inteira), sprites gerados por código, iluminação com dithering, partículas,
  sons sintetizados com Web Audio, tela da árvore de melhorias e editor com destaque de sintaxe.
  Detalhes e pesquisa em [docs/relatorio-frontend.md](docs/relatorio-frontend.md).

## Arquitetura

```
src/main/java/com/armazemautonomo
├── lang/    Linguagem: Lexer, Parser, Ast, Compiler, Chunk/Instr/OpCode, Vm
├── sim/      Simulação: Floor, Scenario (pedidos com chegada/prazo/valor), Simulation, RunResult
├── economy/  Trilha de contratos (Curriculum), árvore de melhorias (UpgradeCatalog), WarehouseBuilder
├── player/   Jogador, histórico de turnos (JPA), PlayerService (compra e execução de turno)
└── api/      Controllers REST, DTOs, tratamento de erros
src/main/resources
├── db/migration/  Esquema do banco (Flyway)
└── static/        Cliente web: index.html, css/game.css, js/ (renderer, main, editor, audio, pixel)
```

Fluxo de uma execução:

```
POST /api/players/me/shifts  { "code": "..." }   (cabeçalho X-Player-Token)
  → Compiler.compile(code, natives liberadas pelos módulos)   // 422 com linha/coluna; turno não é gasto
  → WarehouseBuilder.scenario(melhorias, semente, nº do turno)
  → Simulation.run(scenario, program)                         // uma Vm por robô
       a cada tick:
         1. cada robô roda até pedir uma ação (sensores leem o estado do início do tick)
         2. ações resolvidas em ordem de id (colisão, parede, pegar, entregar)
         3. grava um quadro do replay
  → credita RunResult.earnings no jogador e grava o turno no histórico
  ← { number, earnings, balance, floor, orders, result { frames[], logs[], ... } }
```

O navegador só desenha os quadros. Quem decide o resultado e o pagamento é o servidor.

## Rodando

### Com Docker (recomendado, não precisa de JDK)

```bash
docker compose up -d --build     # sobe em http://localhost:8085
docker compose logs -f app       # acompanha os logs
docker compose down              # para

docker compose run --rm test     # roda os testes dentro do container
```

| Variável | Padrão | Uso |
|---|---|---|
| `APP_PORT` | `8085` | porta no host |
| `APP_BIND` | `127.0.0.1` | use `0.0.0.0` para acessar de outro aparelho da rede |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `armazem` | banco PostgreSQL (serviço `db`, dados no volume `db-data`) |
| `GOOGLE_CLIENT_ID` | vazio | ID do cliente OAuth do login com Google; **obrigatório para jogar** |
| `LEGAL_OPERATOR` / `LEGAL_EMAIL` | vazio | responsável pelo jogo e e-mail de contato, mostrados na política de privacidade e nos termos; vazio deixa as páginas marcadas como rascunho |

A imagem usa build multi-stage (JDK para compilar, só JRE para rodar), roda sem root e tem healthcheck.

### Login com Google

Só joga quem entrou com o Google: sem `GOOGLE_CLIENT_ID` a tela inicial não deixa ninguém entrar. Para configurar:

1. No [Google Cloud Console](https://console.cloud.google.com/apis/credentials), crie uma credencial
   **ID do cliente OAuth** do tipo **Aplicativo da Web** (configure antes a tela de consentimento OAuth).
2. Em **Origens JavaScript autorizadas**, adicione o endereço do jogo, por exemplo `http://localhost:8085`
   e o domínio de produção (com `https://`). Não precisa de URI de redirecionamento.
3. Suba o app com o ID: `GOOGLE_CLIENT_ID=xxxx.apps.googleusercontent.com docker compose up -d --build`
   (ou ponha a variável num arquivo `.env` ao lado do `compose.yaml`).

Como funciona: o botão do Google Identity Services entrega um ID token ao navegador; o servidor confere
assinatura, emissor, público e validade com a biblioteca oficial do Google e devolve um token de sessão
(o banco guarda só o hash). O primeiro login cria o armazém da conta. Convidados de antes do login
obrigatório não jogam mais pelo id, mas o navegador manda esse id no login e o armazém dele passa para a
conta (se a conta já tinha armazém, ela abre o dela).

### Produção

`compose.prod.yaml` soma ao `compose.yaml`: Caddy na frente com HTTPS automático (Let's Encrypt), app sem
porta exposta no host, logs com rotação e backup diário do banco.

1. Servidor com Docker, domínio apontando (registro A/AAAA) para ele e portas 80 e 443 abertas.
2. `cp .env.example .env` e preencha `DOMAIN`, `DB_PASSWORD` (senha longa), `GOOGLE_CLIENT_ID`, `LEGAL_OPERATOR`
   e `LEGAL_EMAIL`. Sem eles o compose não sobe. No Google Cloud, a origem autorizada é `https://` + `DOMAIN`.
3. `docker compose -f compose.yaml -f compose.prod.yaml up -d --build`

Na tela de consentimento OAuth do Google, use `https://DOMAIN/privacidade.html` e `https://DOMAIN/termos.html`
como links da política de privacidade e dos termos. Os textos são um rascunho: revise antes de publicar,
de preferência com alguém da área jurídica.

O serviço `backup` grava um `pg_dump` por dia em `./backups` e apaga os com mais de `BACKUP_KEEP_DAYS` dias
(padrão 14). **Copie essa pasta para fora do servidor** (rclone, rsync, etc.). Para restaurar:
`docker compose exec -T db pg_restore -U armazem -d armazem --clean < backups/armazem-AAAAMMDD-HHMMSS.dump`.

Proteções do app:

- **Limites por minuto** (`rate.*` em `application.properties`): 300 requisições por IP, 10 logins por IP e
  30 turnos por sessão. Passou: 429 com `Retry-After`.
- **Sessões** expiram após `SESSION_TTL` (padrão 60 dias) sem uso. Uma faxina diária (4h30 UTC) apaga as
  vencidas e os convidados antigos parados há mais de 180 dias (contas Google nunca são apagadas por ela).
- **Cabeçalhos**: CSP (só o próprio site, Google Fonts e o login do Google), `nosniff`, `frame-ancestors
  'none'`, `Referrer-Policy` e HSTS quando a requisição chega por HTTPS.
- **Excluir conta**: no botão de conta, apaga o jogador e tudo dele (`DELETE /api/players/me`).
- `FORWARD_HEADERS=framework` (já ligado no `compose.prod.yaml`) faz o app ler o IP real do
  `X-Forwarded-For` do Caddy. Não ligue sem um proxy na frente: o cliente poderia forjar o IP.

### Sem Docker

Requisitos: **JDK 25** e um PostgreSQL acessível (variáveis `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`,
`DB_PASSWORD`). Os testes não precisam de banco (H2). O Maven Wrapper já vem no projeto.

```bash
./mvnw spring-boot:run   # http://localhost:8085 (mude com a variável PORT)
./mvnw test
```

## API

| Método | Rota | Descrição |
|---|---|---|
| GET | `/api/players/me` | Saldo, armazém, prévia do próximo turno, árvore e histórico |
| DELETE | `/api/players/me` | Exclui a conta e todo o progresso |
| POST | `/api/players/me/upgrades/{id}` | Compra uma melhoria (409 se faltar saldo ou requisito) |
| POST | `/api/players/me/shifts` | Executa `{ "code": comum, "robots": [...], "mode": "CONTRACT" \| "FREE" \| "DAILY" }`: o contrato atual, um turno livre ou o desafio do dia; devolve pagamento + replay (+ medalhas e posição no ranking) |
| POST | `/api/players/me/branches` | Abre uma filial com `{ "mutators": [...] }` |
| POST | `/api/players/me/away` | Paga os turnos automáticos desde a última atividade |
| PUT | `/api/players/me/code` | Salva os scripts (comum + por robô) |
| GET | `/api/demo` | Turno de demonstração da tela inicial |
| GET | `/api/auth/config` | `{ "googleClientId" }`, nulo se o login com Google estiver desligado |
| POST | `/api/auth/google` | Entra com `{ "credential": idToken }`; cria o jogador no primeiro login; com o `X-Player-Token` de um convidado antigo, leva o progresso dele; devolve `{ token, outcome, guestLeftBehind }` |
| POST | `/api/auth/logout` | Encerra a sessão deste navegador |

As rotas `/me` usam o cabeçalho `X-Player-Token` com o token de sessão do login com Google. Sem sessão
válida respondem 401.

## A linguagem

Veja [docs/linguagem.md](docs/linguagem.md).

## Próximos passos

- [ ] Contas de usuário (Spring Security + JWT) vinculando o jogador anônimo
- [x] Desafio do dia com ranking (mesmo galpão para todos)
- [ ] Posicionar estantes e docas livremente na planta (editor de layout)
- [ ] Assistir execução ao vivo via WebSocket
- [x] Estoque limitado com reposição, estantes repetidas nos galpões maiores, caçamba de vários itens, reserva de pedidos
- [ ] Mais melhorias: esteiras, recarga de bateria
- [ ] OpenAPI/Swagger, Testcontainers, deploy

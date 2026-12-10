# Relatório: frontend de jogo do Armazém Autônomo

Data: 08/12/2026

## 1. Objetivo

Fazer o cliente web parecer um jogo de verdade, com visual **3D em pixel art** (isométrico), sem
perder o que já funcionava: o servidor continua executando e validando o código do jogador, e o
navegador só desenha o replay.

## 2. O que a pesquisa indicou

| Tema | Recomendação | Fonte |
|---|---|---|
| Pixel art nítida | Desenhar num canvas pequeno e ampliar por **fator inteiro**, com `imageSmoothingEnabled = false` e `image-rendering: pixelated`. Escala fracionária borra. | [MDN: Crisp pixel art look](https://developer.mozilla.org/en-US/docs/Games/Techniques/Crisp_pixel_art_look), [MDN: imageSmoothingEnabled](https://developer.mozilla.org/en/docs/Web/API/CanvasRenderingContext2D/imageSmoothingEnabled) |
| Posições sub-pixel | Arredondar a posição dos sprites antes de desenhar, para evitar tremido e borrão. | [Cinevva: pixel art rendering](https://app.cinevva.com/tutorials/pixel-art-rendering.html), [Kirupa forum](https://forum.kirupa.com/t/why-do-my-pixel-art-sprites-look-blurry-when-the-camera-moves/680167) |
| "Juice" | Tremor de tela curto (0,1 a 0,3 s), partículas, easing e textos flutuantes. Combinar efeitos funciona melhor. Tremer só o mundo, nunca o HUD. | [itch.io: juicy with simple effects](https://itch.io/blog/1059831/making-a-game-feel-juicy-with-simple-effects), [GameAnalytics: squeezing more juice](https://www.gameanalytics.com/blog/squeezing-more-juice-out-of-your-game-design), [Medium: practical juicing](https://medium.com/@dvdfu/practical-juicing-for-game-devs-efe9b06c246b) |
| Cuidado com o excesso | Efeito demais esconde o que importa na mecânica. O juice deve reforçar a jogabilidade, não enfeitar. | [GameDeveloper: 6 mistakes](https://gamedeveloper.com/design/6-mistakes-that-ll-drain-the-juice-out-of-your-game), [arXiv 2011.09201](https://arxiv.org/pdf/2011.09201) |
| Estrelas em jogos de programação | Estrelas atreladas a uma única solução "ótima" incomodam jogadores. Melhor separar "passou ou não" de métricas de eficiência, mostrar as estrelas na seleção de fases e oferecer "tentar de novo" na tela de resultado. | [Spinward Engineering: scoring levels](https://dorfl.itch.io/spinward-engineering/devlog/797334/scoring-levels), [Steam review](https://steamcommunity.com/id/neizod/recommended/619150/) |
| Som | SFX retrô com Web Audio: oscilador + varredura de frequência + envelope de volume, e ruído para impactos. Não precisa de arquivos. | [web.dev: Web Audio for games](https://web.dev/articles/webaudio-games), [MDN: Audio for Web games](https://developer.mozilla.org/en-US/docs/Games/Techniques/Audio_for_Web_Games), [jsfxr](https://www.jsdelivr.com/package/npm/jsfxr) |

A pesquisa não trouxe material bom sobre ordenação de profundidade em cenas isométricas. Usei o
método clássico do pintor: desenhar em ordem crescente de `x + y`.

## 3. Diagnóstico da versão anterior

1. A visão era de cima, chapada, com quadrados e círculos. Parecia uma ferramenta, não um jogo.
2. Não havia telas de jogo: nada de título, seleção de fases, briefing ou tela de resultado.
3. Sem retorno ao jogador: bater numa parede ou entregar um pedido passava despercebido.
4. Sem progressão: nenhuma meta, estrela ou desbloqueio.
5. O editor era um `textarea` cru, sem cores, e o erro só aparecia em texto.
6. Não havia como descobrir coordenadas, que são essenciais para programar o robô.

## 4. Melhorias

Legenda: ✅ implementado · ⏭ próximo passo

### Visual 3D em pixel art
- ✅ **Projeção isométrica 2:1** (losangos de 32×16 px) num canvas de baixa resolução, ampliado
  pelo maior fator inteiro que cabe na tela. Pixels sempre nítidos.
- ✅ **Sprites gerados por código** (`fillRect` pixel a pixel): paredes de tijolo, estantes com
  caixas, doca listrada e robôs. Não há assets de terceiros, então não há questão de licença e o
  visual é 100% próprio.
- ✅ **Blocos com 3 faces** (topo claro, esquerda média, direita escura), com luz vindo da esquerda.
- ✅ **Corte das paredes da frente** (muretas baixas), como num diorama, para não esconder os robôs.
- ✅ **Iluminação com dithering ordenado** (matriz de Bayer 4×4): poças de luz de lâmpadas no
  piso, com sombreamento em pixel art em vez de gradiente.
- ✅ **Oclusão ambiente**: o piso escurece junto às paredes.
- ✅ **Ordenação de profundidade** por `x + y`. Robôs em movimento usam a maior profundidade entre
  origem e destino.
- ✅ **Robôs animados**: esteira girando, balanço ao andar, olhos na direção do movimento, LED da
  antena piscando, piscar de olhos e caixa carregada por cima.
- ✅ **Cores de item distintas por fase**: a paleta é distribuída entre os itens da fase, para não
  haver dois tons parecidos.
- ✅ Scanlines e vinheta leves por cima do canvas.

### Game feel
- ✅ Movimento com easing (ease-in-out) entre ticks.
- ✅ Poeira ao andar; brilho ao pegar; explosão de partículas e "+1" ao entregar.
- ✅ Batida em parede ou robô: o robô "empurra" a parede, a tela treme 0,22 s, aparece "!" vermelho
  e toca um som de impacto.
- ✅ "?" laranja quando `pick()`/`drop()` falha.
- ✅ Sons sintetizados (passo, pegar, entregar, batida, vitória, falha, erro, estrela), um por
  tick para não virar barulho, com botão de mudo que fica salvo.

### Estrutura de jogo
- ✅ **Tela de título** com uma execução real do motor rodando em loop ao fundo.
- ✅ **Seleção de fases** com miniatura isométrica de cada mapa, estrelas, recorde e cadeado.
- ✅ **Briefing** ("ordem de serviço") com descrição, número de robôs e pedidos, e as metas.
- ✅ **3 estrelas** com métricas independentes: ★ concluir, ★★ meta de ticks, ★★★ meta de tamanho
  de código. As metas ficam no JSON da fase e o servidor as entrega na API (`goals`). Toda solução
  que passa ganha ★; as outras estrelas premiam soluções diferentes (rápida ou enxuta), não uma
  única resposta.
- ✅ **Tela de resultado** com estrelas animadas, contagem de pontos, "NOVO RECORDE!", e os botões
  Replay, Melhorar código e Próxima fase.
- ✅ **Desbloqueio progressivo** e progresso salvo no navegador.
- ✅ Telas próprias para falha ("TURNO FALHOU") e para erro ("PANE NO ROBÔ", com robô, linha e tick).

### HUD e controles
- ✅ Contador de tick e barra do turno, metas e recorde.
- ✅ **Tickets de pedido** (papel) que riscam ao entregar e ficam vermelhos quando o prazo estoura.
- ✅ Controle do replay: reiniciar, play/pausa, avançar um tick, linha do tempo, velocidade
  (½×, 1×, 2×, 4×) e "Pular".
- ✅ **Tooltip de coordenadas**: passar o mouse sobre o mapa mostra `x`/`y`, o tipo de casa, o item
  da estante e o robô que está nela.
- ✅ Atalhos: `Ctrl+Enter` executa, `Espaço` dá play/pausa, `→` avança um tick, `F1` abre o manual.

### Editor
- ✅ Destaque de sintaxe (palavras-chave, ações, sensores, direções, números, textos e comentários).
- ✅ Linha com erro destacada no editor e no gutter, com rolagem automática até ela.
- ✅ Auto-indentação após `do`/`then`/`else`/`fn`; `Tab` insere 2 espaços; o `Ctrl+Z` continua
  funcionando.
- ✅ No servidor: o erro de token faltando (ex.: `while x < 5` sem `do`) agora aponta a linha
  certa, e não a seguinte.

### Bugs encontrados nos testes
- ✅ A fonte Press Start 2P não tem acentos ("AUTÔNOMO" saía errado). Troquei por **Silkscreen**,
  que tem o subset latino completo.
- ✅ A mureta tinha as mesmas listras amarelas da doca. Agora é cinza com faixa vermelha.
- ✅ Condição de corrida: o resultado de uma execução antiga podia aparecer por cima do erro da
  execução nova. Agora uma nova execução cancela o resultado pendente.

### Acessibilidade (rodada 2)
- ✅ **Cor + símbolo por item**: cada item da fase recebe um par distinto (8 matizes × 8 silhuetas:
  círculo, quadrado vazado, triângulo, losango, cruz, xis, coração, listras). O símbolo aparece numa
  placa 9×9 no topo da estante e acima da caixa carregada pelo robô. A mesma placa é exportada como
  imagem (`toDataURL`) para os tickets, a dica do mouse e o briefing. Quem não distingue cores
  identifica o item pela forma.
- ✅ **Legenda de itens no briefing**, com o nome do símbolo.
- ✅ **Réguas de coordenadas** nas bordas do mapa: `x` em ciano e `y` em rosa, as mesmas cores da
  dica do mouse. Contar casas era a maior dificuldade para programar o `go_to`.
- ✅ **Modo alto contraste** (botão ◐, fica salvo): piso liso sem dithering nem manchas, grade forte
  em todas as casas, réguas brancas, texto e bordas mais claros e sem scanlines.
- Primeira versão das etiquetas descartada no teste visual: com 5×5 pixels e símbolo escuro sobre
  fundo colorido, as formas cheias (o círculo, por exemplo) viravam quadrados. A versão final usa
  7×7, com o símbolo colorido sobre placa escura.

### Próximos passos
- ⏭ Música ambiente (trilha procedural curta, com volume separado dos efeitos).
- ⏭ Folha de sprites desenhada à mão (Aseprite) para robôs e estantes, mantendo o motor atual.
- ⏭ Tutorial interativo na fase 1 (setas apontando a estante e a doca).
- ⏭ Ranking online por fase, depois do login (JWT) no backend.
- ⏭ Celular: editor com teclado de atalhos (`move`, `north`…) e layout empilhado mais confortável.
- ⏭ Testes automatizados do front (Playwright), comparando screenshots do renderizador.

## 5. Arquitetura do cliente

```
static/
├── index.html          telas (título, fases, jogo), HUD, modais e manual
├── css/game.css        UI pixel art: bordas recortadas, botões com relevo, tickets, animações em steps()
└── js/
    ├── main.js         fluxo das telas, execução no servidor, replay, HUD, atalhos
    ├── renderer.js     Scene: projeção isométrica, sprites, iluminação, profundidade, partículas
    ├── pixel.js        primitivas: losango, bloco 3D, dithering de Bayer, fonte 3×5, paleta de itens
    ├── audio.js        SFX sintetizados com Web Audio
    ├── editor.js       destaque de sintaxe, gutter, auto-indentação
    └── progress.js     estrelas, recordes, desbloqueio (localStorage)
```

Sem frameworks e sem etapa de build: são módulos ES nativos servidos pelo Spring Boot.

## 6. Como foi verificado

- 53 testes do backend passando (incluindo as metas de estrela e o novo caso de erro do parser).
- Acessibilidade conferida no Chrome, na fase 4: etiquetas nas estantes e na caixa carregada,
  ícones nos tickets e na legenda, réguas e modo alto contraste.
- Teste manual no Chrome:
  - título, seleção de fases e briefing;
  - vitória na fase 1 com 3 estrelas;
  - fase 4 com paredes internas (ordem de profundidade correta) e prazos;
  - fase 5 com dois robôs e colisão proposital;
  - erro de compilação disparado durante um replay.

// Fluxo do jogo: título → turno (código, execução no servidor, replay) ⇄ árvore de melhorias.
// O dinheiro e as compras vivem no servidor; o navegador só guarda o token da sessão do Google.

import { Scene, ROBOT_COLORS } from "./renderer.js";
import { sfx, toggleMute, isMuted } from "./audio.js";
import { Editor, highlightLine } from "./editor.js";
import { itemPalette, itemIconURL, itemSymbol } from "./pixel.js";

const $ = (id) => document.getElementById(id);
const pad = (n, size = 3) => String(n).padStart(size, "0");
const SUFFIXES = ["", "K", "M", "B", "T", "Qa", "Qi"];
/** Números grandes ficam curtos: 12.345 → 12,3K; 3.400.000 → 3,4M. Abaixo de 10 mil, por extenso. */
const compact = (n) => {
  const v = Number(n);
  if (Math.abs(v) < 10_000) return v.toLocaleString("pt-BR");
  const tier = Math.min(SUFFIXES.length - 1, Math.floor(Math.log10(Math.abs(v)) / 3));
  const scaled = v / 10 ** (tier * 3);
  return `${scaled.toLocaleString("pt-BR", { maximumFractionDigits: Math.abs(scaled) < 100 ? 1 : 0 })}${SUFFIXES[tier]}`;
};
const money = (n) => `$${compact(n)}`;
/** Bônus sobre o faturamento (Marca forte × nível do armazém), em %. */
const bonusPercent = (stats) => Math.round((stats.payoutMultiplier - 1) * 100);
const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;
const escapeHtml = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
const icon = (item) => `<img class="item-icon" src="${itemIconURL(item)}" alt="" title="${escapeHtml(itemSymbol(item).name)}">`;

const TOKEN_KEY = "armazem:token";
const FLASH_KEY = "armazem:flash"; // aviso mostrado depois de recarregar (login, saída)
const SPEEDS = [{ label: "1×", tps: 5 }, { label: "2×", tps: 10 }, { label: "4×", tps: 20 }, { label: "8×", tps: 40 }, { label: "½×", tps: 2.5 }];
const CATEGORY_ICONS = { FROTA: "🤖", GALPAO: "▦", PRODUTOS: "▣", OPERACAO: "⏱", MODULOS: "⚙", CONTINUAS: "∞" };

const state = {
  screen: "title",
  player: null,
  pendingPlayer: null, // estado novo do jogador, aplicado quando o resultado do turno aparece
  level: null,
  shift: null, // resposta do último turno executado
  result: null,
  cash: [], // dinheiro acumulado por quadro do replay
  playhead: 0,
  playing: false,
  lastFrame: 0,
  hudFrame: -1,
  outcomeShown: true,
  speed: 0,
  running: false,
  briefed: false,
  title: { frames: null, playhead: 0, lastFrame: 0 },
  // depurador do replay
  inspect: 0, // robô inspecionado
  watch: new Set(), // variáveis que pausam o replay quando mudam
  traceCache: [], // por robô: o estado do script em cada quadro
  hasTrace: false,
  pane: "console",
};

const scene = new Scene($("game-canvas"));
const titleScene = new Scene($("title-canvas"));
// ================================================================ scripts: aba Comum + uma aba por robô

let saveTimer = 0;
/**
 * Um editor por aba (textarea próprio: cada aba mantém seu Ctrl+Z e sua rolagem).
 * Contratos e turno livre têm mapas diferentes, então cada modo tem o seu conjunto de abas.
 */
const editorSets = { CONTRACT: { common: null, robots: [] }, FREE: { common: null, robots: [] } };
// o desafio do dia roda o mesmo código do turno livre
editorSets.DAILY = editorSets.FREE;
let editors = editorSets.CONTRACT;
const robotColor = (id) => ROBOT_COLORS[id % ROBOT_COLORS.length];

function createEditor() {
  const wrap = document.createElement("div");
  wrap.className = "editor";
  wrap.hidden = true;
  wrap.innerHTML = `
    <div class="gutter-wrap"><pre class="gutter" aria-hidden="true">1</pre></div>
    <div class="code-wrap">
      <pre class="highlight" aria-hidden="true"></pre>
      <textarea spellcheck="false" autocomplete="off" autocapitalize="off"></textarea>
    </div>`;
  $("editor-stack").append(wrap);
  const ed = new Editor({
    textarea: wrap.querySelector("textarea"),
    highlight: wrap.querySelector(".highlight"),
    gutter: wrap.querySelector(".gutter"),
    onChange: () => {
      clearTimeout(saveTimer);
      saveTimer = setTimeout(saveScripts, 800);
      renderTabs();
    },
    onRun: () => run(),
  });
  ed.wrap = wrap;
  return ed;
}

function editorFor(tab) {
  return tab === "common" ? editors.common : editors.robots[tab];
}

function currentEditor() {
  return editorFor(state.tab);
}

/** Cria as abas que faltam (ex.: robô novo comprado) sem mexer no que o jogador está digitando. */
function syncEditors(p) {
  editors = editorSets[state.mode];
  const contract = state.mode === "CONTRACT";
  if (!editors.common) {
    editors.common = createEditor();
    editors.common.value = (contract ? p.contractCode : p.code) ?? "";
  }
  while (editors.robots.length < Math.max(robotsInMode(p), 1)) {
    const id = editors.robots.length;
    const ed = createEditor();
    const saved = (contract ? p.contractRobots : p.robotScripts)[id];
    // primeiro turno livre: um esqueleto que só usa o que já foi ensinado
    ed.value = saved ?? (!contract && id === 0 ? p.starterRobot : "");
    editors.robots.push(ed);
  }
  // abre na aba onde está o laço principal: R0 para quem começou agora, Comum para quem veio da versão antiga
  if (state.tab === undefined) state.tab = isBlank(editors.robots[0]?.value ?? "") && !isBlank(editors.common.value) ? "common" : 0;
  selectTab(state.tab, false);
}

function scripts() {
  return { code: editors.common.value, robots: editors.robots.map((e) => e.value), mode: state.mode };
}

function saveScripts() {
  if (editors.common) return playerApi("/me/code", { method: "PUT", body: scripts() });
  return Promise.resolve();
}

/** Só comentários e espaços: o robô roda apenas o Comum. */
const isBlank = (code) => !code.replace(/\/\/.*$/gm, "").trim();

/** Quantos robôs o modo atual usa: o contrato tem o seu cenário; o turno livre, o armazém comprado. */
function robotsInMode(p = state.player) {
  if (state.mode === "DAILY") return p.daily.stats.robots;
  return state.mode === "CONTRACT" && p.contract ? p.contract.floor.robots.length : p.stats.robots;
}

/** A aba Comum só aparece quando a trilha a apresenta (ou se já houver código nela). */
function commonVisible() {
  return !!state.player?.commonTab || !isBlank(editors.common?.value ?? "");
}

function renderTabs() {
  const tabs = (commonVisible() ? [{ key: "common", label: "⚙ Comum", title: "Roda primeiro em todos os robôs" }] : [])
    .concat(editors.robots.slice(0, robotsInMode()).map((e, id) => ({ key: id, label: `R${id}`, color: robotColor(id), title: `Script do robô ${id}`, empty: isBlank(e.value) })));
  $("script-tabs").innerHTML = tabs.map((t, i) => `
    <button class="script-tab${t.key === state.tab ? " active" : ""}${t.empty ? " empty" : ""}${state.errorTab === t.key ? " has-error" : ""}"
      role="tab" aria-selected="${t.key === state.tab}" data-tab="${t.key}" title="${t.title} (Alt+${i})"
      ${t.color ? `style="--robot:${t.color}"` : ""}>
      ${t.color ? `<i class="dot" aria-hidden="true"></i>` : ""}${t.label}${t.empty ? `<small>vazio</small>` : ""}
    </button>`).join("");
  $("script-tabs").querySelectorAll("[data-tab]").forEach((b) => {
    b.onclick = () => {
      sfx.click();
      selectTab(b.dataset.tab === "common" ? "common" : Number(b.dataset.tab));
    };
  });
  // no começo da trilha há um robô e nenhuma aba Comum: editor simples, sem abas
  const single = tabs.length === 1;
  $("script-tabs").hidden = single;
  $("tab-hint").hidden = single;
  const ed = currentEditor();
  $("tab-hint").innerHTML = state.tab === "common"
    ? `Roda <b>primeiro em todos</b> os robôs. Funções definidas aqui valem em todas as abas.`
    : isBlank(ed?.value ?? "")
      ? commonVisible() ? `Aba vazia: o robô ${state.tab} executa só o <b>Comum</b>.` : `Aba vazia: o robô ${state.tab} fica parado.`
      : `Só o <b>robô ${state.tab}</b>${commonVisible() ? ", logo depois do Comum" : ""}. Clique num robô no armazém para trocar.`;
}

function selectTab(tab, focus = true) {
  if (tab === "common" && !commonVisible()) tab = 0;
  if (tab !== "common" && (!editors.robots[tab] || tab >= robotsInMode())) tab = commonVisible() ? "common" : 0;
  state.tab = tab;
  const active = editorFor(tab).wrap;
  document.querySelectorAll("#editor-stack .editor").forEach((w) => { w.hidden = w !== active; });
  $("term-file").textContent = tab === "common" ? "comum.robo" : `robo-${tab}.robo`;
  $("term-file").style.color = tab === "common" ? "" : robotColor(tab);
  scene.selected = tab === "common" ? null : tab;
  if (tab !== "common" && tab !== state.inspect) {
    state.inspect = tab;
    state.watch.clear();
    state.hudFrame = -1;
  }
  currentEditor().refresh();
  renderTabs();
  renderConsole(state.logs);
  if (focus) currentEditor().textarea.focus();
}

/** Leva o jogador à aba e à linha do erro. */
function showErrorAt(scope, robot, line) {
  for (const ed of [editors.common, ...editors.robots]) if (ed.errorLine) ed.setError(null);
  const tab = scope === "ROBOT" ? robot : "common";
  state.errorTab = tab;
  selectTab(tab);
  currentEditor().setError(line);
}

function clearErrors() {
  state.errorTab = undefined;
  for (const ed of [editors.common, ...editors.robots]) if (ed.errorLine) ed.setError(null);
  renderTabs();
}

// ================================================================ API

/** Requisições em andamento: acima de um instante, mostra a barra de carregamento no topo. */
let pending = 0;
let loadingTimer = null;

function trackLoading(delta) {
  pending += delta;
  if (pending > 0 && !loadingTimer && !document.body.classList.contains("loading")) {
    loadingTimer = setTimeout(() => {
      loadingTimer = null;
      if (pending > 0) document.body.classList.add("loading");
    }, 150);
  } else if (pending === 0) {
    clearTimeout(loadingTimer);
    loadingTimer = null;
    document.body.classList.remove("loading");
  }
}

async function api(path, { method = "GET", body, headers = {} } = {}) {
  trackLoading(+1);
  try {
    const res = await fetch(path, {
      method,
      headers: { ...(body !== undefined ? { "Content-Type": "application/json" } : {}), ...headers },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    const data = res.status === 204 ? {} : await res.json().catch(() => ({}));
    return { ok: res.ok, status: res.status, body: data };
  } catch {
    return { ok: false, status: 0, body: { detail: "Sem conexão com o servidor" } };
  } finally {
    trackLoading(-1);
  }
}

function playerApi(path, options = {}) {
  return api(`/api/players${path}`, { ...options, headers: { "X-Player-Token": localStorage.getItem(TOKEN_KEY) ?? "" } });
}

/** Erro de quem precisa entrar com o Google: a tela volta ao título, onde fica o botão. */
function authError(detail) {
  sessionStorage.setItem(FLASH_KEY, detail);
  const err = new Error(detail);
  err.auth = true;
  return err;
}

/** O jogador da sessão do Google deste navegador. Sem sessão não há jogo. */
async function ensurePlayer() {
  if (state.player) return state.player;
  if (!isSignedIn()) throw authError("Entre com o Google para jogar.");
  const { ok, status, body } = await playerApi("/me");
  if (ok) return applyPlayer(body);
  if (status === 401) {
    localStorage.removeItem(TOKEN_KEY);
    throw authError(body.detail ?? "Entre com o Google de novo.");
  }
  throw new Error(body.detail ?? "Não foi possível abrir o jogo");
}

function applyPlayer(p) {
  state.player = p;
  $("btn-account").hidden = false;
  // modo válido: contrato enquanto houver; turno livre só depois de liberado
  if (!state.mode || (state.mode === "CONTRACT" && !p.contract) || (state.mode !== "CONTRACT" && !p.freeShifts)) {
    state.mode = p.contract ? "CONTRACT" : "FREE";
  }
  $("money").textContent = compact(p.money);
  $("money-box").title = `Saldo da empresa: $${Number(p.money).toLocaleString("pt-BR")}`;
  renderReputation(p.reputation);
  $("rep-box").hidden = state.screen === "title" || !p.freeShifts;
  updateTopBar();
  renderManual();
  const buyable = p.upgrades.filter((u) => !u.owned && u.available && u.affordable).length;
  $("shop-badge").hidden = buyable === 0;
  $("shop-badge").textContent = buyable;
  document.querySelectorAll("[data-module]").forEach((el) =>
    el.classList.toggle("locked", !p.stats.modules.includes(el.dataset.module)));
  syncEditors(p);
  return p;
}

/** Nível do armazém e a barra de XP até o próximo. */
function renderReputation(r) {
  if (!r) return;
  const span = r.nextLevel - r.levelStart;
  const done = r.xp - r.levelStart;
  $("rep-level").textContent = r.level;
  $("rep-bar").style.width = `${Math.min(100, (100 * done) / span)}%`;
  $("rep-box").title = `Nível ${r.level} do armazém · ${compact(done)}/${compact(span)} XP até o nível ${r.level + 1}`
    + ` · +${r.bonusPercent}% em pedidos e faturamento`;
}

function updateTopBar() {
  const p = state.player;
  const contract = state.mode === "CONTRACT" && p.contract;
  const daily = state.mode === "DAILY" && p.daily;
  $("top-kind").textContent = contract ? "CONTRATO" : daily ? "DESAFIO" : "TURNO";
  // com o resultado de um turno na tela, mostra o número dele (o próximo só depois de "Próximo turno")
  const shown = state.shift?.mode === "FREE" ? state.shift.number : p.nextShift;
  $("top-shift").textContent = daily ? dayLabel(daily.day) : pad(contract ? p.contract.number : shown, 2);
  $("top-title").textContent = contract
    ? p.contract.title
    : daily
      ? `Desafio do dia · ${plural(daily.stats.robots, "robô", "robôs")}${daily.mutator ? ` · ${daily.mutator.name}` : ""}`
      : `Galpão ${p.stats.width}×${p.stats.height} · ${plural(p.stats.robots, "robô", "robôs")}`;
  $("mode-switch").hidden = !p.freeShifts || state.screen !== "game";
  $("mode-switch").querySelectorAll("[data-mode]").forEach((b) => {
    const disabled = b.dataset.mode === "CONTRACT" && !p.contract;
    b.disabled = disabled;
    b.title = disabled ? "Trilha concluída!" : b.title;
    b.classList.toggle("primary", b.dataset.mode === state.mode);
    b.setAttribute("aria-pressed", String(b.dataset.mode === state.mode));
  });
}

function setMode(mode) {
  if (mode === state.mode) return;
  // salva o código do modo que está saindo antes de trocar de abas
  clearTimeout(saveTimer);
  saveScripts();
  clearErrors();
  state.mode = mode;
  state.result = null;
  state.shift = null;
  state.tab = undefined;
  updateTopBar();
  renderManual();
  syncEditors(state.player);
  loadPreview();
  briefing();
}

// ================================================================ manual: só o que já foi ensinado

const FUNCTIONS = new Set(["move", "pick", "drop", "wait", "x", "y", "holding", "robot_id", "robot_count", "tick",
  "order_count", "order", "shelf_x", "shelf_y", "dock_x", "dock_y", "can_move", "print",
  "len", "push", "pop", "remove", "orders", "wall", "width", "height"]);
const word = (w) => `<code>${escapeHtml(w)}${FUNCTIONS.has(w) ? "()" : ""}</code>`;

const MANUAL = [
  { group: "Ações", note: "gastam 1 tick", items: [
    ["move", "move(dir)", "anda 1 casa · devolve true se andou"],
    ["pick", "pick()", "pega o item da estante onde está"],
    ["drop", "drop()", "entrega o item na doca listrada · numa estante do mesmo item, devolve"],
    ["wait", "wait()", "fica parado 1 tick"]] },
  { group: "Direções", items: [
    ["east", "east", "leste: anda para a direita na régua x"],
    ["west", "west", "oeste: anda para a esquerda na régua x"],
    ["north", "north", "norte: sobe (y diminui)"],
    ["south", "south", "sul: desce (y aumenta)"]] },
  { group: "Repetição e decisão", items: [
    ["while", "while cond do … end", "repete o bloco enquanto cond for verdadeira"],
    ["true", "true", "verdadeiro (while true repete para sempre)"],
    ["if", "if condição then … end", "executa o trecho se a condição for verdadeira"],
    ["else", "else … end", "executa a alternativa se a condição for falsa"],
    ["elif", "elif cond then", "mais uma condição dentro do if"],
    ["not", "not   and   or", "inverte / exige as duas / basta uma"],
    ["break", "break", "sai do while (ou do for) na hora"],
    ["false", "false   nil", "falso / nada (ex.: holding() de mãos vazias)"]] },
  { group: "Variáveis e funções", items: [
    ["let", "let nome = valor", "cria uma variável; depois nome = novo valor"],
    ["fn", "fn nome(a, b) … end", "cria uma função; declare fora do while"],
    ["return", "return valor", "devolve um valor e sai da função"]] },
  { group: "Listas", items: [
    ["[]", "[1, 2, 3]   xs[i]   xs[i] = v", "lista; o primeiro item é xs[0]"],
    ["len", "len(xs)", "quantos itens a lista (ou o texto) tem"],
    ["for", "for v in xs do … end", "repete para cada item da lista"],
    ["in", "for i in 0..n do … end", "conta de 0 até n - 1"],
    ["push", "push(xs, v)", "põe no fim da lista"],
    ["pop", "pop(xs)", "tira do fim e devolve (nil se vazia)"],
    ["remove", "remove(xs, i)", "tira o item i e devolve (remove(fila, 0) = primeiro da fila)"]] },
  { group: "Sensores", note: "grátis, não gastam tick", items: [
    ["order", "order(i)", "item do pedido i (0 = o mais antigo)"],
    ["order_count", "order_count()", "quantos pedidos estão esperando"],
    ["print", "print(v)", "escreve no console"],
    ["x", "x()   y()", "onde o robô está"],
    ["shelf_x", "shelf_x(item)   shelf_y(item)", "onde fica a estante do item"],
    ["dock_x", "dock_x()   dock_y()", "a doca mais próxima"],
    ["can_move", "can_move(dir)", "a casa vizinha está livre?"],
    ["holding", "holding()", "o item na mão (ou nil)"],
    ["tick", "tick()", "o tick atual"],
    ["robot_id", "robot_id()   robot_count()", "quem sou eu / quantos robôs"],
    ["orders", "orders()", "lista com o item de cada pedido esperando, do mais antigo ao mais novo"],
    ["wall", "wall(x, y)", "a casa (x, y) é parede? (fora do galpão também conta)"],
    ["width", "width()   height()", "tamanho do galpão"]] },
];

const MODULE_DOCS = [
  ["scanner", "order_deadline(i)   order_value(i)", "prazo e valor do pedido i"],
  ["gps", "path_dir(x, y)", "direção do 1º passo do menor caminho até (x, y)"],
  ["radar", "robot_x(i)   robot_y(i)", "posição do robô i"],
  ["inventario", "stock(x, y)", "unidades na estante em (x, y) (nil se não é estante)"],
  ["inventario", "nearest_x(item)   nearest_y(item)", "a estante do item mais perto a pé, de preferência com estoque"],
  ["despacho", "claim(i)", "reserva o pedido i para este robô · false se já tinha dono"],
  ["despacho", "claimed(i)", "o pedido i já foi reservado?"],
  ["garra-2", "cargo_count()   cargo(i)", "quantos itens carrega / o item i da caçamba"],
  ["garra-2", "cargo_cap()", "quantos itens cabem na caçamba (1 sem Caçamba dupla)"],
  ["manutencao", "broken()", "o robô está em pane? (mutador Quebra)"],
  ["manutencao", "repair()", "ação: conserta um pouco; 3 chamadas tiram o robô da pane"],
  ["composto", "order_qty(i)", "unidades que ainda faltam no pedido i (mutador Pedido composto)"],
];

function renderManual() {
  const p = state.player;
  const learned = new Set(p.syllabus.filter((e) => e.learned).map((e) => e.word));
  const pending = p.syllabus.filter((e) => !e.learned).length;
  let html = "";
  for (const { group, note, items } of MANUAL) {
    const known = items.filter(([w]) => learned.has(w));
    if (!known.length) continue;
    html += `<h3>${group}${note ? ` <small>${note}</small>` : ""}</h3><dl>`
      + known.map(([, code, text]) => `<dt><code>${escapeHtml(code)}</code></dt><dd>${escapeHtml(text)}</dd>`).join("")
      + "</dl>";
  }
  if (learned.has("while")) html += `<p class="hint">Comparações: <code>== != &lt; &gt; &lt;= &gt;=</code> · contas: <code>+ - * /</code> · <code>%</code> dá o resto da divisão (5 % 2 = 1) · textos entre aspas: <code>"chip"</code></p>`;
  const borrowed = state.mode === "CONTRACT" ? p.contract?.modules ?? [] : [];
  const modules = MODULE_DOCS.filter(([m]) => p.stats.modules.includes(m) || borrowed.includes(m));
  if (modules.length) {
    html += `<h3>Módulos <small>comprados na árvore, já usados em outra filial ou emprestados pelo contrato</small></h3><dl>`
      + modules.map(([, code, text]) => `<dt><code>${escapeHtml(code)}</code></dt><dd>${escapeHtml(text)}</dd>`).join("") + "</dl>";
  }
  if (p.commonTab) {
    html += `<h3>Scripts por robô</h3><p>A aba <b>Comum</b> roda primeiro em todos os robôs; depois cada robô roda a sua aba
      (<b>R0</b>, <b>R1</b>…). Clique num robô no armazém para abrir a aba dele.</p>`;
  }
  if (pending) html += `<p class="locked-count">🔒 Novos comandos aparecem a cada contrato, quando você precisar deles.</p>`;
  $("manual-words").innerHTML = html;
}

/** Meta opcional do turno livre, no HUD. {@code achieved}: undefined na prévia, true/false no resultado. */
function renderGoal(goal, achieved) {
  $("hud-goal").hidden = !goal;
  if (!goal) return;
  $("hud-goal").classList.toggle("met", achieved === true);
  $("hud-goal").classList.toggle("missed", achieved === false);
  $("hud-goal-text").innerHTML = `${achieved === true ? "✓ " : achieved === false ? "✗ " : ""}${escapeHtml(goal.text)}
    <b>+${money(goal.reward)}</b>`;
}

/**
 * Analisa o replay: colisões por robô e o maior período em que cada um ficou parado tentando andar
 * (provável travamento entre robôs ou contra a parede).
 */
function trafficReport(frames) {
  const robots = frames[0].robots.map((r, id) => ({ id, hits: 0, best: null, cur: null }));
  for (let i = 1; i < frames.length; i++) {
    const f = frames[i], prev = frames[i - 1];
    for (const rb of robots) {
      const now = f.robots[rb.id], before = prev.robots[rb.id];
      const hit = f.events.some((e) => e.robot === rb.id && (e.type === "BUMP" || e.type === "BLOCKED"));
      if (hit) rb.hits++;
      if (now.x === before.x && now.y === before.y) {
        rb.cur ??= { start: prev.tick, x: now.x, y: now.y, ticks: 0, hits: 0, frame: i - 1 };
        rb.cur.ticks++;
        if (hit) rb.cur.hits++;
      } else {
        rb.cur = null;
      }
      // conta como travado só se, parado, ele tentou andar várias vezes
      if (rb.cur && rb.cur.hits >= 3 && (!rb.best || rb.cur.ticks > rb.best.ticks)) rb.best = { ...rb.cur };
    }
  }
  const total = robots.reduce((n, r) => n + r.hits, 0);
  const stuck = robots.filter((r) => r.best && r.best.ticks >= 8).map((r) => ({ robot: r.id, ...r.best }));
  return { total, stuck };
}

function trafficHtml(report, robots) {
  if (!report.total) return robots > 1 ? `<p class="traffic ok">🚦 Nenhuma colisão no turno.</p>` : "";
  const lines = report.stuck.map((s) => `
    <li><button class="link" data-jump="${s.frame}" data-robot="${s.robot}">
      <i class="dot" style="--robot:${robotColor(s.robot)}"></i>Robô ${s.robot} ficou travado <b>${s.ticks} ticks</b>
      em (${s.x}, ${s.y}) a partir do tick ${s.start}</button></li>`).join("");
  return `<div class="traffic">
    <p>🚦 <b>${plural(report.total, "colisão", "colisões")}</b> (batidas em parede ou em outro robô).
      ${report.stuck.length ? "Clique para ver no replay:" : "O chão vermelho no replay mostra onde."}</p>
    ${lines ? `<ul>${lines}</ul>` : ""}
    ${report.stuck.length && robots > 1 ? `<p class="hint">Dois robôs insistindo um contra o outro travam para sempre.
      Dê prioridade a um (o outro espera ou desvia)${state.mode === "FREE" ? ": veja o contrato “Vez de passar”" : ""}.</p>` : ""}
  </div>`;
}

/** Liga os botões "ver no replay" de um relatório de trânsito no modal aberto. */
function bindTrafficJumps() {
  $("modal-body").querySelectorAll("[data-jump]").forEach((b) => {
    b.onclick = () => {
      $("modal").close();
      state.playing = false;
      state.playhead = Number(b.dataset.jump);
      selectTab(Number(b.dataset.robot), false);
      updateTransport();
      updateHud(true);
    };
  });
}

/** Novidade de um contrato: os comandos ensinados, ou a técnica quando não há comando novo. */
function novelty(unlocks) {
  return unlocks.length ? unlocks.map(word).join(" ") : `<span class="technique">técnica, sem comando novo</span>`;
}

/** Converte planta + pedidos da API no formato que o renderizador desenha. */
function levelFrom(floor, orders, maxTicks) {
  return { ...floor, orders, maxTicks };
}

// ================================================================ conta: login com Google

const auth = { clientId: null, ready: null };

/** Carrega o Google Identity Services só se o servidor tiver um ID de cliente configurado. */
function loadGoogle() {
  if (auth.ready) return auth.ready;
  auth.ready = (async () => {
    const { ok, body } = await api("/api/auth/config");
    if (!ok || !body.googleClientId) return false;
    auth.clientId = body.googleClientId;
    await new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = "https://accounts.google.com/gsi/client";
      script.async = true;
      script.onload = resolve;
      script.onerror = () => reject(new Error("Não foi possível carregar o login do Google"));
      document.head.append(script);
    });
    google.accounts.id.initialize({
      client_id: auth.clientId,
      callback: onGoogleCredential,
      cancel_on_tap_outside: true,
    });
    return true;
  })().catch(() => false);
  return auth.ready;
}

function renderGoogleButton(el) {
  el.replaceChildren();
  google.accounts.id.renderButton(el, { theme: "filled_black", size: "large", text: "signin_with", shape: "rectangular", locale: "pt-BR" });
}

/** O Google devolveu o ID token: o servidor confere e responde com o token de sessão. */
async function onGoogleCredential(response) {
  // um id de convidado antigo neste navegador vai junto: o armazém dele passa para a conta
  const { ok, body } = await api("/api/auth/google", {
    method: "POST",
    body: { credential: response.credential },
    headers: { "X-Player-Token": localStorage.getItem(TOKEN_KEY) ?? "" },
  });
  if (!ok) {
    toast(body.detail ?? "Não foi possível entrar com o Google");
    return;
  }
  localStorage.setItem(TOKEN_KEY, body.token);
  const messages = {
    LINKED: "Pronto! Seu armazém agora está salvo na sua conta Google.",
    RETURNING: body.guestLeftBehind
      ? "Bem-vindo de volta! Esta conta já tinha um armazém: o progresso de convidado deste navegador ficou de fora."
      : "Bem-vindo de volta!",
    CREATED: "Bem-vindo! Seu armazém fica salvo na sua conta Google.",
  };
  sessionStorage.setItem(FLASH_KEY, messages[body.outcome] ?? "Você entrou com o Google.");
  location.hash = "#turno";
  location.reload();
}

async function logout() {
  if (state.player) {
    clearTimeout(saveTimer);
    await saveScripts();
  }
  await api("/api/auth/logout", { method: "POST", headers: { "X-Player-Token": localStorage.getItem(TOKEN_KEY) ?? "" } });
  localStorage.removeItem(TOKEN_KEY);
  if (window.google?.accounts?.id) google.accounts.id.disableAutoSelect();
  sessionStorage.setItem(FLASH_KEY, "Você saiu. Entre com o Google para voltar ao seu armazém.");
  location.hash = "";
  location.reload();
}

/** Token antigo de convidado (o id do jogador): não abre o jogo, só vai junto no login. */
const isGuestToken = (t) => /^[0-9a-f-]{36}$/i.test(t ?? "");
const isSignedIn = () => {
  const token = localStorage.getItem(TOKEN_KEY);
  return !!token && !isGuestToken(token);
};

/**
 * Caixa de login da tela inicial. Sem sessão: só o botão do Google (o JOGAR some).
 * Com sessão: nome da conta, JOGAR e "Sair".
 */
async function renderLoginBox() {
  const signedIn = isSignedIn();
  $("btn-play").hidden = !signedIn;
  $("press-enter").hidden = !signedIn;
  $("login-box").hidden = false;
  $("btn-logout-title").hidden = !signedIn;
  if (signedIn) {
    $("google-button-title").replaceChildren();
    const player = await ensurePlayer().catch((err) => {
      if (err.auth) renderLoginBox().then(showFlash);
      return null;
    });
    if (!player) return;
    const account = player.account;
    $("login-text").innerHTML = `Conectado como <b>${escapeHtml(account?.name ?? account?.email ?? "conta Google")}</b>`;
    return;
  }
  $("login-text").textContent = "Carregando o login…";
  const hasGoogle = await loadGoogle();
  if (isSignedIn()) return;
  if (!hasGoogle) {
    $("login-text").textContent = "O login com Google não está disponível agora. Tente de novo mais tarde.";
    return;
  }
  $("login-text").textContent = isGuestToken(localStorage.getItem(TOKEN_KEY))
    ? "Agora é preciso entrar com o Google para jogar. O armazém deste navegador vai junto para a sua conta."
    : "Entre com o Google para jogar. Seu armazém fica salvo na conta, em qualquer aparelho.";
  renderGoogleButton($("google-button-title"));
}

function accountDialog() {
  const account = state.player?.account;
  openModal(`<h2 class="modal-title">Conta</h2>
    <div class="account-card">
      <p class="brief-text">Conectado com o Google como <b>${escapeHtml(account?.name ?? account?.email ?? "")}</b>
        ${account?.email ? `<br><span class="dim">${escapeHtml(account.email)}</span>` : ""}</p>
      <p class="brief-text">Seu armazém fica salvo na conta: entre com ela em qualquer aparelho para continuar.</p>
      <p class="legal-links"><a href="privacidade.html" target="_blank" rel="noopener">Política de Privacidade</a>
        · <a href="termos.html" target="_blank" rel="noopener">Termos de Uso</a></p>
    </div>
    <div class="modal-actions"><button class="pbtn link-danger" data-action="delete">Excluir conta</button>
      <button class="pbtn" data-action="logout">Sair</button>
      <button class="pbtn primary" data-action="ok">OK</button></div>`, { logout, delete: confirmDeleteAccount });
}

function confirmDeleteAccount() {
  openModal(`<h2 class="modal-title">Excluir conta?</h2>
    <div class="account-card">
      <p class="brief-text">Isto apaga <b>para sempre</b> o seu armazém: dinheiro, melhorias, filiais, códigos,
        medalhas e posições no ranking, além do nome e do e-mail guardados da sua conta Google.</p>
      <p class="brief-text">Não tem como desfazer. Se entrar com o Google de novo, começa do zero.</p>
    </div>
    <div class="modal-actions"><button class="pbtn danger" data-action="delete">Excluir para sempre</button>
      <button class="pbtn primary" data-action="ok">Cancelar</button></div>`, { delete: deleteAccount });
}

async function deleteAccount() {
  clearTimeout(saveTimer);
  const { ok, body } = await playerApi("/me", { method: "DELETE" });
  if (!ok) {
    toast(body.detail ?? "Não foi possível excluir a conta");
    return;
  }
  localStorage.removeItem(TOKEN_KEY);
  if (window.google?.accounts?.id) google.accounts.id.disableAutoSelect();
  sessionStorage.setItem(FLASH_KEY, "Conta excluída. Seus dados foram apagados.");
  location.hash = "";
  location.reload();
}

function showFlash() {
  const text = sessionStorage.getItem(FLASH_KEY);
  if (!text) return;
  sessionStorage.removeItem(FLASH_KEY);
  toast(text);
}

// ================================================================ telas

function show(name) {
  state.screen = name;
  document.body.dataset.screen = name;
  for (const s of ["title", "shop", "game"]) $(`screen-${s}`).hidden = s !== name;
  const inGame = name !== "title";
  $("top-level").hidden = !inGame;
  $("money-box").hidden = !inGame;
  $("rep-box").hidden = !inGame || !state.player?.freeShifts;
  $("btn-shop").hidden = name !== "game";
  $("btn-shift").hidden = name !== "shop";
  if (state.player) updateTopBar();
}

async function route() {
  const hash = location.hash;
  if (hash === "#melhorias" || hash === "#turno") {
    let away = null;
    try {
      await ensurePlayer();
      // ao abrir o jogo, paga os turnos que rodaram enquanto o jogador esteve fora
      if (!state.awayChecked) {
        state.awayChecked = true;
        away = await collectAway();
      }
    } catch (err) {
      if (err.auth) {
        // sem sessão: volta ao título, onde fica o botão do Google
        history.replaceState(null, "", location.pathname);
        showTitle();
        showFlash();
        return;
      }
      showTitle();
      connectionError(err);
      return;
    }
    if (hash === "#melhorias") {
      showShop();
      if (away) awayDialog(away);
    } else openShift(away);
  } else {
    showTitle();
  }
}

async function showTitle() {
  show("title");
  renderLoginBox();
  if (titleScene.level) {
    titleScene.activate();
    titleScene.resize();
    return;
  }
  // a tela inicial mostra uma execução real do motor num armazém já evoluído
  const { ok, body } = await api("/api/demo");
  if (!ok) return;
  titleScene.setLevel(levelFrom(body.floor, body.orders, body.maxTicks));
  titleScene.setFrames(body.result.frames);
  state.title = { frames: body.result.frames, playhead: 0, lastFrame: 0 };
}

/** Prepara a tela de jogo com a prévia do próximo turno (sem replay). */
function loadPreview() {
  const p = state.player;
  state.shift = null;
  state.playedContract = null;
  state.result = null;
  state.cash = [];
  state.level = state.mode === "CONTRACT" && p.contract
    ? levelFrom(p.contract.floor, p.contract.orders, p.contract.maxTicks)
    : state.mode === "DAILY"
      ? levelFrom(p.daily.floor, p.daily.orders, p.daily.maxTicks)
      : levelFrom(p.floor, p.nextOrders, p.stats.maxTicks);
  state.playhead = 0;
  state.playing = false;
  state.lastFrame = 0;
  state.hudFrame = -1;
  state.outcomeShown = true;
  clearTimeout(state.outcomeTimer);
  $("btn-skip").hidden = true;
  scene.setLevel(state.level);
  $("hud-max").textContent = pad(state.level.maxTicks);
  state.logs = null;
  renderConsole(null);
  const contract = state.mode === "CONTRACT" && p.contract;
  const daily = state.mode === "DAILY";
  $("hud-cash-label").textContent = contract ? "RECOMPENSA" : daily ? "DESAFIO DO DIA" : "CAIXA DO TURNO";
  updateTopBar();
  renderGoal(contract || daily ? null : p.nextGoal);
  $("btn-heat").disabled = true;
  $("btn-practice").hidden = !contract || !p.contracts.some(c => c.id === "c05" && c.done);
  $("btn-run").firstChild.textContent = contract ? "▶ EXECUTAR " : daily ? "▶ JOGAR DESAFIO " : "▶ EXECUTAR TURNO ";
  selectTab(state.tab, false);
  updateTransport();
  updateHud(true);
}

function openShift(away) {
  show("game");
  if (!state.result) loadPreview();
  else {
    scene.activate();
    scene.resize();
  }
  if (!state.briefed) {
    state.briefed = true;
    if (away) awayDialog(away, briefing);
    else briefing();
  } else if (away) {
    awayDialog(away);
  }
}

// ================================================================ turnos automáticos (fora do jogo)

/** Recebe os turnos que o armazém rodou sozinho; devolve o relatório se houve algum. */
async function collectAway() {
  if (!state.player?.freeShifts) return null;
  const { ok, body } = await playerApi("/me/away", { method: "POST" });
  if (!ok || !body.shifts) return null;
  const me = await playerApi("/me");
  if (me.ok) applyPlayer(me.body);
  return body;
}

function awayDialog(r, then) {
  const hours = Math.floor(r.minutes / 60);
  const time = hours ? `${hours} h ${pad(r.minutes % 60, 2)} min` : `${r.minutes} min`;
  if (r.earnings > 0) sfx.win();
  openModal(`
    <p class="kicker">ENQUANTO VOCÊ ESTEVE FORA · ${time}</p>
    <h2 class="modal-title big ${r.earnings > 0 ? "win" : "fail"}">+${money(r.earnings)}</h2>
    <p class="brief-text">O armazém rodou <b>${plural(r.shifts, "turno", "turnos")}</b> sozinho com o seu código salvo do turno livre,
      pagando metade: <b>${money(r.perShift)}</b> por turno, sem meta nem XP.
      Um turno a cada 10 min fora, até 8 h${r.minutes > 480 ? " (o resto do tempo não conta)" : ""}.</p>
    ${r.problem ? `<p class="brief-text mono">O código salvo não compila: ${escapeHtml(r.problem)}</p>` : ""}
    <p class="hint">Código melhor rende mais enquanto você está fora.</p>
    <div class="modal-actions"><button class="pbtn primary" data-action="ok">Bora trabalhar ▶</button></div>`,
  { ok: () => then?.() }, r.earnings > 0 ? "win" : "");
  if (r.earnings > 0) animateCounts();
}

// ================================================================ desafio do dia

const dayLabel = (iso) => `${iso.slice(8, 10)}/${iso.slice(5, 7)}`;

function rankingHtml(d) {
  if (!d.top.length) return `<p class="dim">Ninguém jogou hoje ainda. Seja o primeiro!</p>`;
  const mine = d.top.some((e) => e.you);
  return `<ol class="ranking">${d.top.map((e) => `
    <li class="${e.you ? "you" : ""}"><span>#${e.rank}</span><b>${e.you ? "Você" : escapeHtml(e.name)}</b>
      <em>${money(e.earnings)}</em><small>${e.delivered}/${e.totalOrders} · ${e.ticks} ticks · ${e.codeSize} tokens</small></li>`).join("")}
    ${!mine && d.rank ? `<li class="you"><span>#${d.rank}</span><b>Você</b><em>${money(d.best)}</em><small></small></li>` : ""}
  </ol>
  <p class="dim">${plural(d.players, "jogador", "jogadores")} hoje · desempate: menos ticks, depois menos tokens</p>`;
}

function dailyBriefing() {
  const p = state.player;
  const d = p.daily;
  const s = d.stats;
  openModal(`
    <p class="kicker">DESAFIO DO DIA · ${dayLabel(d.day)}</p>
    <h2 class="modal-title">Galpão ${s.width}×${s.height} · ${plural(s.robots, "robô", "robôs")}</h2>
    <p class="brief-text">Hoje todo mundo joga <b>o mesmo galpão e os mesmos pedidos</b>, com o código do turno livre
      (as abas são as mesmas; aba vazia roda só o Comum). Melhorias, nível e prestígio não contam: só o código.
      Todos os módulos estão instalados e cada robô carrega ${s.carry} itens.
      Vale o seu melhor resultado do dia, e <b>superar o seu recorde paga a diferença</b>.</p>
    <ul class="bonus-list">
      ${d.mutator ? `<li><b class="mut">${escapeHtml(d.mutator.name.toUpperCase())}</b> ${escapeHtml(d.mutator.description)}</li>`
        : "<li>Hoje sem mutador.</li>"}
    </ul>
    <ul class="brief-facts">
      <li><b>${s.robots}</b> robôs</li>
      <li><b>${d.orders.length}</b> pedidos</li>
      <li><b>${d.maxTicks}</b> ticks</li>
      <li>seu melhor <b>${d.best == null ? "—" : money(d.best)}</b>${d.rank ? ` · #${d.rank}` : ""}</li>
    </ul>
    <div class="item-legend">
      <span class="hud-label">PRODUTOS</span>
      ${s.items.map((it) => `<span class="legend-item">${icon(it)} ${escapeHtml(it)} <small>${itemSymbol(it).name}</small></span>`).join("")}
    </div>
    <span class="hud-label">RANKING DE HOJE</span>
    ${rankingHtml(d)}
    <div class="modal-actions">
      <button class="pbtn" data-action="manual">? Manual</button>
      <button class="pbtn primary" data-action="go">Encarar o desafio ▶</button>
    </div>`, {
    go: () => {
      sfx.start();
      currentEditor().textarea.focus();
    },
    manual: () => $("manual").showModal(),
  }, "briefing");
}

function medalLines(medals) {
  return (medals ?? []).map((m) => `<p class="medal-line">🏅 MEDALHA: <b>${escapeHtml(m.name)}</b> · ${escapeHtml(m.description)} <small>+250 XP</small></p>`).join("");
}

function dailyOutcome(r, shift) {
  const p = state.player;
  const crashed = r.status === "RUNTIME_ERROR";
  const late = r.delivered - r.onTime;
  const record = shift.earnings > 0;
  if (crashed) sfx.error();
  else if (record) sfx.win();
  else if (r.delivered > 0) sfx.click();
  else sfx.fail();
  if (shift.medals?.length) setTimeout(() => sfx.star(3), 600);
  const pct = shift.previousBest ? Math.round((100 * r.earnings) / shift.previousBest) : 0;
  openModal(`
    <p class="kicker">DESAFIO DO DIA · ${dayLabel(p.daily.day)} · ${escapeHtml(r.message)}</p>
    <h2 class="modal-title big ${crashed ? "error" : r.delivered ? "win" : "fail"}">
      ${crashed ? "PANE NO ROBÔ" : r.delivered ? "DESAFIO ENCERRADO" : "NENHUMA ENTREGA"}</h2>
    ${crashed ? `<p class="brief-text mono">Robô ${r.error.robot} · ${r.error.scope === "ROBOT" ? `aba R${r.error.robot}` : "aba Comum"}, linha ${r.error.line}: ${escapeHtml(r.error.message)}</p>` : ""}
    ${shift.grade ? `<div class="grade grade-${shift.grade}" title="${Math.round(shift.score * 100)}% dos pontos">${shift.grade}</div>` : ""}
    <div class="payout"><span>FATURAMENTO</span><b data-count="${r.earnings}" data-prefix="$">$0</b></div>
    ${record ? `<p class="record">${shift.previousBest ? "NOVO RECORDE DO DIA!" : "PRIMEIRO RESULTADO DO DIA!"} +${money(shift.earnings)} na conta</p>`
      : shift.previousBest ? `<p class="vs-best">${pct}% do seu melhor de hoje (${money(shift.previousBest)}): nada muda no ranking</p>` : ""}
    ${shift.rank ? `<p class="record">#${shift.rank} no ranking de hoje</p>` : ""}
    ${medalLines(shift.medals)}
    <div class="score-grid">
      <div class="${r.delivered === r.totalOrders ? "met" : ""}"><span>ENTREGAS</span><b>${r.delivered}/${r.totalOrders}</b><small>${r.onTime} no prazo${late ? ` · ${late} atrasada${late > 1 ? "s" : ""}` : ""}</small></div>
      <div><span>TICKS</span><b data-count="${r.ticks}">0</b><small>de ${shift.maxTicks}</small></div>
      <div><span>CÓDIGO</span><b>${r.codeSize}</b><small>tokens</small></div>
    </div>
    <span class="hud-label">RANKING DE HOJE</span>
    ${rankingHtml(p.daily)}
    <div class="modal-actions">
      <button class="pbtn" data-action="replay">⟲ Replay</button>
      ${crashed ? `<button class="pbtn" data-action="fix">Corrigir linha ${r.error.line}</button>` : ""}
      <button class="pbtn" data-action="free">🏭 Turno livre</button>
      <button class="pbtn primary" data-action="again">Tentar de novo ▶</button>
    </div>`, {
    replay,
    fix: () => showErrorAt(r.error.scope, r.error.robot, r.error.line),
    free: () => setMode("FREE"),
    again: () => { loadPreview(); currentEditor().textarea.focus(); },
  }, crashed ? "error" : "win");
  animateCounts();
}

// ================================================================ árvore de melhorias

function showShop() {
  show("shop");
  renderShop();
}

function renderShop() {
  const p = state.player;
  $("shop-money").textContent = money(p.money);

  const thumb = Scene.thumbnail(levelFrom(p.floor, p.nextOrders, p.stats.maxTicks));
  thumb.className = "thumb";
  $("plant-thumb").replaceChildren(thumb);
  const s = p.stats;
  $("plant-stats").innerHTML = `
    <dt>Galpão</dt><dd>${s.width}×${s.height}</dd>
    <dt>Robôs</dt><dd>${s.robots} de ${s.robotSlots} vagas</dd>
    <dt>Docas</dt><dd>${s.docks}</dd>
    <dt>Estantes</dt><dd>${s.shelves} · ${s.stockCapacity} un. cada, +1 a cada ${s.restockTicks} ticks</dd>
    <dt>Caçamba</dt><dd>${s.carry} ${s.carry > 1 ? "itens" : "item"} por robô</dd>
    <dt>Produtos</dt><dd>${s.items.map(icon).join(" ")}</dd>
    <dt>Turno</dt><dd>${s.maxTicks} ticks · ${s.orders} pedidos</dd>
    <dt>Prazo</dt><dd>${s.deadlineWindow} ticks por pedido</dd>
    <dt>Módulos</dt><dd>${s.modules.length ? s.modules.join(", ") : "—"}</dd>
    <dt>Nível</dt><dd>${p.reputation.level} · ${compact(p.reputation.xp - p.reputation.levelStart)}/${compact(p.reputation.nextLevel - p.reputation.levelStart)} XP</dd>
    <dt>Bônus</dt><dd>+${bonusPercent(s)}% no faturamento</dd>
    <dt>Recorde</dt><dd>${money(p.bestEarnings)} num turno</dd>`;
  renderBranch(p);
  renderMedals(p);
  $("trail").innerHTML = p.contracts.map((c) => `
    <li class="${c.done ? "done" : c.current ? "current" : "locked"}">
      <span>${c.done ? "✓" : c.current ? "▶" : "🔒"} ${pad(c.number, 2)}</span>
      <b>${escapeHtml(c.title)}${c.done && c.badge ? " · 🏅 " + escapeHtml(c.badge) : ""}</b>
      <small>${c.done || c.current ? novelty(c.unlocks) : ""}</small>
    </li>`).join("");
  $("history").innerHTML = p.history.length
    ? p.history.map((h) => `<li><span>T${pad(h.number, 2)}${h.grade ? ` <i class="grade-mini grade-${h.grade}">${h.grade}</i>` : ""}</span><b>+${money(h.earnings)}</b>
        <small>${h.delivered}/${h.totalOrders}${h.goal ? " · ★ meta" : ""}${h.status === "RUNTIME_ERROR" ? " · pane" : ""}</small></li>`).join("")
    : `<li class="dim">Nenhum turno ainda.</li>`;

  const byCategory = new Map();
  for (const u of p.upgrades) {
    if (!byCategory.has(u.category)) byCategory.set(u.category, { label: u.categoryLabel, items: [] });
    byCategory.get(u.category).items.push(u);
  }
  $("tree").replaceChildren(...[...byCategory].map(([category, { label, items }]) => {
    const col = document.createElement("section");
    col.className = "branch";
    col.innerHTML = `<h3><span aria-hidden="true">${CATEGORY_ICONS[category] ?? "•"}</span> ${escapeHtml(label)}</h3>`;
    items.forEach((u, i) => col.append(upgradeCard(u, i)));
    return col;
  }));
}

function renderMedals(p) {
  const earned = p.medals.filter((m) => m.earned).length;
  $("medal-count").textContent = `${earned}/${p.medals.length}`;
  $("medal-box").innerHTML = p.medals.map((m) => `
    <span class="medal ${m.earned ? "earned" : ""}" title="${escapeHtml(m.description)}">${m.earned ? "🏅" : "○"} ${escapeHtml(m.name)}</span>`).join("");
}

/** Painel da filial: prestígio atual, o que a próxima daria e os mutadores. */
function renderBranch(p) {
  const b = p.branch;
  const pct = Math.min(100, (100 * b.earnings) / b.required);
  const active = b.mutators.filter((m) => m.active);
  $("branch-box").innerHTML = `
    <p class="branch-line">Filial <b>${b.number}</b> · prestígio <b>×${b.multiplier.toLocaleString("pt-BR", { maximumFractionDigits: 2 })}</b></p>
    ${active.length ? `<p class="branch-muts">${active.map((m) => `<span class="mut">${escapeHtml(m.name)} +${m.bonusPercent}%</span>`).join(" ")}</p>` : ""}
    <div class="rep-track"><i style="width:${pct}%"></i></div>
    <p class="branch-note">${!b.hasPavilion ? "Amplie até o pavilhão para poder abrir uma filial."
      : b.canOpen ? `Nova filial agora: prestígio <b>×${b.nextMultiplier.toLocaleString("pt-BR", { maximumFractionDigits: 2 })}</b>.`
      : `Faturado nesta filial: ${money(b.earnings)} de ${money(b.required)}.`}</p>
    <button class="pbtn ${b.canOpen ? "primary" : ""}" id="btn-branch" ${b.canOpen ? "" : "disabled"}>🏭 Abrir nova filial</button>`;
  $("btn-branch").onclick = () => branchDialog(b);
}

function branchDialog(b) {
  openModal(`
    <p class="kicker">NOVA FILIAL · Nº ${b.number + 1}</p>
    <h2 class="modal-title">Abrir nova filial</h2>
    <p class="brief-text">A filial nova começa do zero: <b>saldo, melhorias e níveis zeram</b>. Continuam o seu código,
      os contratos, os módulos dos robôs e o nível do armazém. Todo o faturamento vira prestígio:
      <b>×${b.multiplier.toLocaleString("pt-BR", { maximumFractionDigits: 2 })} → ×${b.nextMultiplier.toLocaleString("pt-BR", { maximumFractionDigits: 2 })}</b> em todo turno, para sempre.</p>
    <p class="brief-text">Mutadores são opcionais: cada um traz um problema novo e paga mais em toda a filial.</p>
    <ul class="mutators">${b.mutators.map((m) => `
      <li><label><input type="checkbox" value="${m.id}"> <b>${escapeHtml(m.name)}</b> <span class="mut">+${m.bonusPercent}%</span></label>
        <small>${escapeHtml(m.description)}</small></li>`).join("")}</ul>
    <p class="brief-text" id="mut-total">Bônus dos mutadores: +0%</p>
    <div class="modal-actions">
      <button class="pbtn" data-action="cancel">Cancelar</button>
      <button class="pbtn primary" data-action="open">Abrir filial</button>
    </div>`, {
    cancel: () => {},
    open: async () => {
      const mutators = [...$("modal-body").querySelectorAll(".mutators input:checked")].map((i) => i.value);
      const { ok, body } = await playerApi("/me/branches", { method: "POST", body: { mutators } });
      if (!ok) {
        sfx.error();
        toast(body.detail ?? "Não foi possível abrir a filial");
        return;
      }
      sfx.win();
      applyPlayer(body);
      state.result = null;
      state.briefed = false;
      renderShop();
      toast(`Filial ${body.branch.number} aberta! Prestígio ×${body.branch.multiplier.toLocaleString("pt-BR", { maximumFractionDigits: 2 })}`);
    },
  });
  $("modal-body").querySelectorAll(".mutators input").forEach((input) => input.addEventListener("change", () => {
    const total = b.mutators.filter((m) => $("modal-body").querySelector(`input[value="${m.id}"]`).checked)
      .reduce((n, m) => n + m.bonusPercent, 0);
    $("mut-total").textContent = `Bônus dos mutadores: +${total}%`;
  }));
}

function upgradeCard(u, index) {
  const status = u.owned ? "owned" : !u.available ? "locked" : u.affordable ? "buyable" : "expensive";
  const card = document.createElement("article");
  card.className = `node ${status}`;
  card.style.setProperty("--delay", `${index * 50}ms`);
  const reqs = u.requires.filter((r) => !r.owned);
  card.innerHTML = `
    <div class="node-head"><h4>${escapeHtml(u.name)}${u.repeatable ? ` <small class="lvl">Nv ${u.level}</small>` : ""}</h4><span class="cost">${u.owned ? "✓" : money(u.cost)}</span></div>
    <p>${escapeHtml(u.description)}</p>
    ${reqs.length ? `<p class="req">🔒 Requer: ${reqs.map((r) => escapeHtml(r.name)).join(", ")}</p>` : ""}
    ${u.owned ? `<span class="tag">INSTALADO</span>`
      : `<button class="pbtn ${status === "buyable" ? "primary" : ""}" ${status === "buyable" ? "" : "disabled"}>
           ${status === "locked" ? "Bloqueado" : status === "expensive" ? `Faltam ${money(u.cost - state.player.money)}`
             : u.repeatable ? `Nv ${u.level + 1} · ${money(u.cost)}` : `Comprar · ${money(u.cost)}`}
         </button>`}`;
  card.querySelector("button")?.addEventListener("click", (e) => purchase(u, card, e.currentTarget));
  return card;
}

async function purchase(u, card, btn) {
  if (btn.classList.contains("busy")) return;
  btn.disabled = true;
  btn.classList.add("busy");
  const { ok, body } = await playerApi(`/me/upgrades/${u.id}`, { method: "POST" });
  btn.disabled = false;
  btn.classList.remove("busy");
  if (!ok) {
    sfx.error();
    card.classList.remove("shake");
    void card.offsetWidth;
    card.classList.add("shake");
    toast(body.detail ?? "Compra recusada");
    return;
  }
  sfx.star(2);
  applyPlayer(body);
  state.result = null; // o armazém mudou: a próxima visita ao turno mostra a planta nova
  state.briefed = false;
  renderShop();
  const fresh = [...document.querySelectorAll(".node h4")].find((h) => h.firstChild?.textContent.trim() === u.name)?.closest(".node");
  fresh?.classList.add("just-bought");
  toast(`${u.name} instalado!`);
}

function toast(text) {
  const el = document.createElement("div");
  el.className = "toast";
  el.textContent = text;
  document.body.append(el);
  setTimeout(() => el.remove(), 2600);
}

// ================================================================ modais

function openModal(html, actions = {}, kind = "") {
  const modal = $("modal");
  const body = $("modal-body");
  body.className = `modal-body ${kind}`;
  body.innerHTML = html;
  body.querySelectorAll("[data-action]").forEach((btn) => {
    btn.onclick = () => {
      sfx.click();
      modal.close();
      actions[btn.dataset.action]?.();
    };
  });
  if (modal.open) modal.close();
  modal.showModal();
  body.querySelector(".pbtn.primary")?.focus();
}

function briefing() {
  if (state.mode === "CONTRACT" && state.player.contract) {
    contractBriefing();
    return;
  }
  if (state.mode === "DAILY") {
    dailyBriefing();
    return;
  }
  const p = state.player;
  const s = p.stats;
  openModal(`
    <p class="kicker">ORDEM DE SERVIÇO · TURNO ${pad(p.nextShift, 2)}</p>
    <h2 class="modal-title">Galpão ${s.width}×${s.height}</h2>
    <p class="brief-text">Os pedidos chegam ao longo do turno. Cada entrega no prazo paga o valor cheio;
      atrasada, paga ${s.latePercent === 50 ? "metade" : `${s.latePercent}%`}. Cada estante guarda ${s.stockCapacity} unidades
      e recebe 1 a cada ${s.restockTicks} ticks: <code>pick()</code> numa estante vazia falha. Use o lucro na <b>árvore de melhorias</b> para crescer.</p>
    <ul class="bonus-list">
      <li><b class="express">EXPRESSA</b> entregue até a metade do prazo: <b>+${s.expressPercent}%</b></li>
      <li><b>⚡ URGENTE</b> metade do prazo, valor em dobro</li>
      <li><b class="combo">COMBO</b> cada entrega seguida sem batida paga <b>+10%</b> a mais, até <b>×2</b>; qualquer batida zera</li>
      <li><b class="golden">★ DOURADO</b> pedido raro que vale <b>10×</b></li>
      ${p.branch.mutators.filter((m) => m.active).map((m) => `<li><b class="mut">${escapeHtml(m.name.toUpperCase())}</b> ${escapeHtml(m.description)} <b>+${m.bonusPercent}%</b></li>`).join("")}
      <li><b>TURNO COMPLETO</b> tudo entregue antes do fim: <b>+$1</b> a cada 2 ticks que sobrarem</li>
    </ul>
    ${p.nextGoal ? `<p class="goal">🎯 Meta: ${escapeHtml(p.nextGoal.text)} <b>+${money(p.nextGoal.reward)}</b></p>` : ""}
    <ul class="brief-facts">
      <li><b>${s.robots}</b> ${s.robots > 1 ? "robôs" : "robô"}</li>
      <li><b>${s.orders}</b> pedidos</li>
      <li><b>${s.maxTicks}</b> ticks de turno</li>
      <li>saldo <b>${money(p.money)}</b></li>
    </ul>
    <div class="item-legend">
      <span class="hud-label">PRODUTOS</span>
      ${s.items.map((it) => `<span class="legend-item">${icon(it)} ${escapeHtml(it)} <small>${itemSymbol(it).name}</small></span>`).join("")}
    </div>
    ${p.history.length ? `<p class="best">Recorde: ${money(p.bestEarnings)} num turno${p.bestTicks
      ? ` · turno completo mais rápido: ${p.bestTicks} ticks` : ""}</p>` : ""}
    <div class="modal-actions">
      <button class="pbtn" data-action="manual">? Manual</button>
      <button class="pbtn primary" data-action="go">Assumir o turno ▶</button>
    </div>`, {
    go: () => {
      sfx.start();
      currentEditor().textarea.focus();
    },
    manual: () => $("manual").showModal(),
  }, "briefing");
}

function sample(code) {
  return `<pre class="sample">${code.split("\n").map(highlightLine).join("\n")}</pre>`;
}

function lessonHelp(c, expected = c.expectedOutput) {
  if (!c.chapter) return `<details class="hint-box"><summary>💡 Precisa de uma dica?</summary><p>${escapeHtml(c.hint)}</p></details>`;
  return `<details class="hint-box"><summary>1 · Pense antes de rodar</summary>
    <p>${escapeHtml(c.lesson[0])}</p>
    <details><summary>2 · Onde conferir?</summary>
      <p>${expected.length ? "Compare cada linha do console com o objetivo. Confira a carga no replay."
        : c.cases > 1 ? "O replay mostra o mapa que falhou. Avance um passo por vez e veja qual pergunta deu a resposta errada."
        : "Avance uma casa por vez no replay e conte os passos até cada parada."}</p>
      <details><summary>3 · Ver uma pista</summary><p>${escapeHtml(c.hint)}</p></details>
    </details></details>`;
}

function lessonFeedback(c, result, shift = {}) {
  const expected = shift.expectedOutput ?? c.expectedOutput;
  if (!expected.length) return escapeHtml(shift.caseFailure ?? result.message);
  const actual = result.logs.map(l => l.text);
  const i = expected.findIndex((text, index) => actual[index] !== text);
  if (i >= 0) return `Linha ${i + 1} do console · Esperado <code>${escapeHtml(expected[i])}</code>. Recebido <code>${escapeHtml(actual[i] ?? "sem saída")}</code>.`;
  if (actual.length > expected.length) return "Há linhas extras no console. Confira cada print().";
  if (result.delivered < result.totalOrders) return "A saída confere. Ainda há entregas pendentes.";
  if (shift.caseFailure) return escapeHtml(shift.caseFailure);
  return "Os valores estão certos. Confira se cada print() vem no momento indicado, depois da ação correspondente.";
}

/** A aula do contrato: objetivo, novidade, explicação, exemplo e dica. */
function contractBriefing() {
  const p = state.player;
  const c = p.contract;
  const r0 = editors.robots[0];
  const ch = c.chapter;
  const canStarter = c.starter && r0.value.trim() !== c.starter.trim();
  openModal(`
    <p class="kicker">CONTRATO ${pad(c.number, 2)} DE ${pad(p.contracts.length, 2)} · RECOMPENSA ${money(c.reward)}</p>
    ${ch ? `<p class="hud-label">Capítulo ${ch.number} · ${escapeHtml(ch.title)} · ${ch.position}/${ch.size}</p>` : ""}
    <h2 class="modal-title">${ch?.badge ? "🏆 Chefão · " : ""}${escapeHtml(c.title)}</h2>
    ${ch ? `<p class="brief-text"><strong>Antes de começar</strong> · ${escapeHtml(c.lesson[0])}</p>` : ""}
    ${p.contracts.some((o) => o.done && o.number > c.number) ? `<p class="brief-text">🆕 <strong>A trilha ganhou contratos novos</strong> · este entrou antes de aulas que você já concluiu. Seu progresso, seu código e os turnos livres continuam valendo.</p>` : ""}
    <p class="goal">🎯 ${escapeHtml(c.goal)}</p>
    ${c.cases > 1 ? `<p class="brief-text">🗺️ <strong>${c.cases} mapas</strong> · o mesmo código roda em todos e só passa se resolver cada um, sem batidas.</p>` : ""}
    ${c.broken ? `<p class="brief-text">🔧 <strong>Código com defeito</strong> · este contrato começa com um código que não funciona. Carregue-o, rode e indique onde o resultado real se afasta do esperado antes de editar.</p>` : ""}
    <div class="new-words"><span class="hud-label">NOVIDADE</span>${novelty(c.unlocks)}</div>
    ${c.lesson.slice(1).map((t) => `<p class="brief-text">${escapeHtml(t)}</p>`).join("")}
    ${sample(c.example)}
    ${!ch ? `<p class="brief-text"><strong>Experimente</strong> · ${escapeHtml(c.lesson[0])}</p>` : ""}
    ${lessonHelp(c)}
    <div class="modal-actions">
      <button class="pbtn" data-action="manual">? Manual</button>
      ${canStarter && !c.broken ? `<button class="pbtn" data-action="starter" title="Substitui o código (Ctrl+Z desfaz)">Usar código inicial</button>` : ""}
      ${canStarter && c.broken ? `<button class="pbtn" data-action="go">Manter meu código</button>
        <button class="pbtn primary" data-action="broken" title="Substitui o código (Ctrl+Z desfaz)">Carregar código com defeito ▶</button>`
        : `<button class="pbtn primary" data-action="go">Começar ▶</button>`}
    </div>`, {
    go: () => {
      sfx.start();
      currentEditor().textarea.focus();
    },
    starter: () => {
      selectTab(0);
      r0.textarea.select();
      r0.insert(c.starter);
    },
    broken: () => {
      selectTab(0);
      r0.textarea.select();
      r0.insert(c.starter);
      sfx.start();
      r0.textarea.focus();
    },
    manual: () => $("manual").showModal(),
  }, "briefing");
}

function showContractOutcome(r, shift, played, previous) {
  const p = state.player;
  const crashed = r.status === "RUNTIME_ERROR";
  if (shift.practice) {
    openModal(`<h2 class="modal-title">Treino · ${shift.completed ? "Objetivo atingido" : "Tente de novo"}</h2>
      <p class="brief-text">${crashed ? escapeHtml(r.message) : shift.completed ? "Use Executar para concluir o contrato." : lessonFeedback(played, r, shift)}</p>
      <p class="hint">Sem prêmio ou avanço na trilha.</p>
      <div class="modal-actions"><button class="pbtn" data-action="replay">Replay</button>
      <button class="pbtn primary" data-action="edit">Voltar ao editor</button></div>`, { replay, edit: () => currentEditor().textarea.focus() });
    return;
  }
  if (shift.completed) {
    sfx.win();
    const next = p.contract;
    const freeUnlocked = !previous.freeShifts && p.freeShifts;
    const newlyAvailable = p.upgrades.filter((u) => !u.owned && u.available
      && !previous.upgrades.find((o) => o.id === u.id)?.available);
    openModal(`
      <p class="kicker">CONTRATO ${pad(played.number, 2)} · ${escapeHtml(played.title)}</p>
      <h2 class="modal-title big win">CONTRATO CUMPRIDO!</h2>
      <div class="payout"><span>RECOMPENSA</span><b data-count="${shift.earnings}" data-prefix="+$">+$0</b></div>
      <p class="brief-text">${played.unlocks.length ? `Agora você sabe usar: ${novelty(played.unlocks)}`
        : "Você aplicou o que aprendeu."}</p>
      ${played.chapter?.badge ? `<p class="record">🏅 Medalha · ${escapeHtml(played.chapter.badge)}</p>` : ""}
      ${played.id === "c05" ? '<p class="brief-text">Treino liberado. Experimente seu código sem avançar no contrato.</p>' : ""}
      ${freeUnlocked ? `<p class="record">🏭 TURNOS LIVRES LIBERADOS: ganhe dinheiro e invista na árvore de melhorias!</p>` : ""}
      ${newlyAvailable.length ? `<p class="brief-text">Liberado na árvore: <b>${newlyAvailable.map((u) => escapeHtml(u.name)).join(", ")}</b></p>` : ""}
      ${next ? `<div class="next-contract"><span class="hud-label">PRÓXIMO</span>
          <b>Contrato ${pad(next.number, 2)}: ${escapeHtml(next.title)}</b>
          <span>novidade: ${novelty(next.unlocks)}</span></div>`
        : `<p class="record">TRILHA CONCLUÍDA! Você conhece toda a linguagem. Agora é otimizar o armazém.</p>`}
      <div class="modal-actions">
        <button class="pbtn" data-action="replay">⟲ Replay</button>
        ${p.freeShifts ? `<button class="pbtn" data-action="free">🏭 Turno livre</button>` : ""}
        ${next ? `<button class="pbtn primary" data-action="next">Próximo contrato ▶</button>` : ""}
      </div>`, {
      replay,
      free: () => setMode("FREE"),
      next: () => { loadPreview(); briefing(); },
    }, "win");
    animateCounts();
    return;
  }
  crashed ? sfx.error() : sfx.fail();
  openModal(`
    <p class="kicker">CONTRATO ${pad(played.number, 2)}${shift.caseCount > 1 ? ` · MAPA ${shift.caseNumber} DE ${shift.caseCount}` : ""} · ${r.totalOrders ? r.delivered + "/" + r.totalOrders + " entregues" : (shift.expectedOutput ?? played.expectedOutput).length ? "Console" : "Sem pedidos"}</p>
    <h2 class="modal-title big ${crashed ? "error" : "fail"}">${crashed ? "PANE NO ROBÔ" : "AINDA NÃO"}</h2>
    <p class="brief-text">${crashed ? `Linha ${r.error.line}: ${escapeHtml(r.error.message)}` : lessonFeedback(played, r, shift)}</p>
    <p class="goal">🎯 ${escapeHtml(played.goal)}</p>
    ${r.frames[0].robots.length > 1 ? trafficHtml(trafficReport(r.frames), r.frames[0].robots.length) : ""}
    ${lessonHelp(played, shift.expectedOutput ?? played.expectedOutput)}
    <p class="hint">${(shift.expectedOutput ?? played.expectedOutput).length ? "Compare o console, linha por linha, com o objetivo." : "Assista ao replay passo a passo (→) para ver onde o robô se perdeu."}</p>
    <div class="modal-actions">
      <button class="pbtn" data-action="replay">⟲ Replay</button>
      <button class="pbtn" data-action="lesson">📋 Rever a aula</button>
      <button class="pbtn primary" data-action="fix">${crashed ? `Corrigir linha ${r.error.line}` : "Tentar de novo"}</button>
    </div>`, {
    replay,
    lesson: () => contractBriefing(),
    fix: () => crashed ? showErrorAt(r.error.scope, r.error.robot, r.error.line) : currentEditor().textarea.focus(),
  }, crashed ? "error" : "fail");
  bindTrafficJumps();
}

function showOutcome() {
  state.outcomeShown = true;
  $("btn-skip").hidden = true;
  const r = state.result;
  const shift = state.shift;
  const previous = state.player;
  const before = previous.money;
  if (state.pendingPlayer) {
    applyPlayer(state.pendingPlayer);
    state.pendingPlayer = null;
  }
  if (shift.mode === "CONTRACT") {
    showContractOutcome(r, shift, state.playedContract, previous);
    return;
  }
  if (shift.mode === "DAILY") {
    dailyOutcome(r, shift);
    return;
  }
  const p = state.player;
  const newlyBuyable = p.upgrades.filter((u) => !u.owned && u.available && u.affordable && u.cost > before);
  const sum = (type) => r.frames.reduce((n, f) => n + f.events.filter((e) => e.type === type)
    .reduce((m, e) => m + (e.amount ?? 0), 0), 0);
  const parts = [["Entregas", sum("DELIVER")], ["Expressas", sum("EXPRESS")], ["Combo", sum("COMBO")],
    ["Turno completo", sum("BONUS")],
    [`Bônus +${bonusPercent(p.stats)}%`, shift.bonus], ["Meta", shift.goal?.achieved ? shift.goal.reward : 0]]
    .filter(([, v], i) => i === 0 || v > 0);
  const levelUp = shift.level > shift.levelBefore;
  const golden = r.frames.reduce((n, f) => n + f.events.filter((e) => e.type === "GOLDEN").length, 0);
  const traffic = trafficReport(r.frames);
  const fastest = r.delivered === r.totalOrders && !crashedRun(r) && previous.bestTicks != null && r.ticks < previous.bestTicks;
  renderGoal(shift.goal, shift.goal?.achieved);
  const crashed = r.status === "RUNTIME_ERROR";
  const late = r.delivered - r.onTime;
  if (crashed) sfx.error();
  else if (shift.earnings > 0) sfx.win();
  else sfx.fail();
  if (levelUp || shift.medals?.length) setTimeout(() => sfx.star(3), 600);

  openModal(`
    <p class="kicker">TURNO ${pad(shift.number, 2)} · ${escapeHtml(r.message)}</p>
    <h2 class="modal-title big ${crashed ? "error" : shift.earnings > 0 ? "win" : "fail"}">
      ${crashed ? "PANE NO ROBÔ" : shift.earnings > 0 ? "TURNO ENCERRADO" : "NENHUMA ENTREGA"}</h2>
    ${crashed ? `<p class="brief-text mono">Robô ${r.error.robot} · ${r.error.scope === "ROBOT" ? `aba R${r.error.robot}` : "aba Comum"}, linha ${r.error.line}: ${escapeHtml(r.error.message)}</p>` : ""}
    ${shift.grade ? `<div class="grade grade-${shift.grade}" title="${Math.round(shift.score * 100)}% dos pontos: no prazo, atrasadas e expressas">${shift.grade}</div>` : ""}
    <div class="payout"><span>FATURAMENTO</span><b data-count="${shift.earnings}" data-prefix="+$">+$0</b></div>
    ${recordLine(shift)}
    <p class="breakdown">${parts.map(([k, v]) => `${k} <b>${money(v)}</b>`).join(" · ")}</p>
    ${golden ? `<p class="golden-line">★ ${golden > 1 ? `${golden} PEDIDOS DOURADOS ENTREGUES` : "PEDIDO DOURADO ENTREGUE"} ★</p>` : ""}
    ${shift.goal ? `<p class="goal ${shift.goal.achieved ? "met" : "missed"}">${shift.goal.achieved ? "✓ META CUMPRIDA" : "✗ Meta"}:
      ${escapeHtml(shift.goal.text)} <b>+${money(shift.goal.reward)}</b></p>` : ""}
    ${fastest ? `<p class="record">NOVO RECORDE: turno completo em ${r.ticks} ticks!</p>` : ""}
    <p class="xp-gain">+${compact(shift.xp)} XP</p>
    ${levelUp ? `<p class="record">ARMAZÉM NÍVEL ${shift.level}! +${p.reputation.bonusPercent}% em pedidos e faturamento</p>` : ""}
    ${medalLines(shift.medals)}
    ${trafficHtml(traffic, r.frames[0].robots.length)}
    <div class="score-grid">
      <div class="${r.delivered === r.totalOrders ? "met" : ""}"><span>ENTREGAS</span><b>${r.delivered}/${r.totalOrders}</b><small>${r.onTime} no prazo${late ? ` · ${late} atrasada${late > 1 ? "s" : ""}` : ""}</small></div>
      <div><span>TICKS</span><b data-count="${r.ticks}">0</b><small>de ${shift.maxTicks}</small></div>
      <div><span>SALDO</span><b>${money(shift.balance)}</b><small>${plural(r.codeSize, "token", "tokens")} de código</small></div>
    </div>
    ${newlyBuyable.length ? `<p class="record">NOVA MELHORIA AO SEU ALCANCE: ${newlyBuyable.map((u) => escapeHtml(u.name)).join(" · ")}</p>` : ""}
    <div class="modal-actions">
      <button class="pbtn" data-action="replay">⟲ Replay</button>
      ${crashed ? `<button class="pbtn" data-action="fix">Corrigir linha ${r.error.line}</button>` : ""}
      <button class="pbtn ${newlyBuyable.length ? "primary" : ""}" data-action="shop">▲ Melhorias</button>
      <button class="pbtn ${newlyBuyable.length ? "" : "primary"}" data-action="next">Próximo turno ▶</button>
    </div>`, {
    replay,
    fix: () => showErrorAt(r.error.scope, r.error.robot, r.error.line),
    shop: () => { location.hash = "#melhorias"; },
    next: () => { loadPreview(); currentEditor().textarea.focus(); },
  }, crashed ? "error" : "win");
  bindTrafficJumps();
  animateCounts();
}

const crashedRun = (r) => r.status === "RUNTIME_ERROR";

/** Comparação do faturamento com o melhor turno anterior. */
function recordLine(shift) {
  if (!shift.previousBest) return "";
  const diff = shift.earnings - shift.previousBest;
  if (diff > 0) return `<p class="record">NOVO RECORDE! +${money(diff)} sobre o melhor turno</p>`;
  const pct = Math.round((100 * shift.earnings) / shift.previousBest);
  return `<p class="vs-best">${pct}% do melhor turno (${money(shift.previousBest)})</p>`;
}

function animateCounts() {
  $("modal-body").querySelectorAll("[data-count]").forEach((el) => {
    const target = Number(el.dataset.count);
    const prefix = el.dataset.prefix ?? "";
    const start = performance.now();
    const step = (now) => {
      const t = Math.min(1, (now - start) / 900);
      el.textContent = prefix + Math.round(target * (1 - (1 - t) ** 3)).toLocaleString("pt-BR");
      if (t < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  });
}

function connectionError(err) {
  openModal(`<h2 class="modal-title error">Sem conexão</h2><p class="brief-text">${escapeHtml(err.message)}</p>
    <div class="modal-actions"><button class="pbtn primary" data-action="ok">OK</button></div>`, {}, "error");
}

// ================================================================ execução

async function run(practice = false) {
  if (state.running || !state.player || state.screen !== "game") return;
  state.running = true;
  // cancela o replay/resultado da execução anterior
  clearTimeout(state.outcomeTimer);
  clearTimeout(saveTimer);
  state.playing = false;
  if (!state.outcomeShown && state.pendingPlayer) {
    applyPlayer(state.pendingPlayer);
    state.pendingPlayer = null;
  }
  state.outcomeShown = true;
  $("btn-skip").hidden = true;
  const btn = $("btn-run");
  btn.disabled = true;
  $("btn-practice").disabled = true;
  btn.classList.add("busy");
  sfx.click();
  try {
    clearErrors();
    const { ok, status, body } = await playerApi("/me/shifts", { method: "POST", body: { ...scripts(), practice } });
    if (!ok) {
      sfx.error();
      const tabsShown = !$("script-tabs").hidden;
      const where = !tabsShown ? "" : body.scope === "ROBOT" ? `ABA R${body.robot} · ` : "ABA COMUM · ";
      if (status === 422 && body.line) showErrorAt(body.scope, body.robot, body.line);
      openModal(`
        <p class="kicker">${status === 422 && body.line ? `${where}LINHA ${body.line} · COLUNA ${body.column}` : `HTTP ${status}`}</p>
        <h2 class="modal-title big error">${escapeHtml(body.title ?? "Erro")}</h2>
        <p class="brief-text mono">${escapeHtml(body.detail ?? "Falha na requisição.")}</p>
        <p class="hint">${state.mode === "FREE" ? "O turno não foi consumido." : "Corrija e tente de novo: não custa nada."}</p>
        <div class="modal-actions"><button class="pbtn primary" data-action="fix">Corrigir</button></div>`,
      { fix: () => currentEditor().textarea.focus() }, "error");
      return;
    }
    state.shift = { ...body, practice };
    state.playedContract = state.player.contract;
    state.result = body.result;
    state.level = levelFrom(body.floor, body.orders, body.maxTicks);
    let total = 0;
    state.cash = body.result.frames.map((f) => (total += f.events.reduce((sum, e) => sum + (e.amount ?? 0), 0)));
    // multiplicador do combo em cada quadro: sobe a cada entrega, zera numa batida
    let combo = 1;
    state.combo = body.result.frames.map((f) => {
      if (f.events.some((e) => e.type === "BUMP" || e.type === "BLOCKED")) combo = 1;
      const last = f.events.filter((e) => e.type === "COMBO").at(-1);
      if (last) combo = Number(last.detail);
      return combo;
    });
    scene.setLevel(state.level);
    scene.setFrames(body.result.frames);
    resetInspector(body.result.frames);
    $("btn-heat").disabled = !scene.collisions.length;
    $("hud-max").textContent = pad(body.maxTicks);

    const err = body.result.error;
    if (err) {
      state.errorTab = err.scope === "ROBOT" ? err.robot : "common";
      editorFor(state.errorTab).setError(err.line);
      renderTabs();
    }
    state.logs = body.result.logs;
    renderConsole(state.logs);
    state.outcomeShown = false;
    // Só o contrato concluído precisa esperar o próximo enunciado antes do replay.
    const waitForNext = body.mode === "CONTRACT" && body.completed && !practice;
    if (!waitForNext) replay();
    sfx.start();
    if (!practice) {
      const me = await playerApi("/me");
      if (me.ok) state.pendingPlayer = me.body;
    }
    if (waitForNext) replay();
  } catch (err) {
    connectionError(err);
  } finally {
    state.running = false;
    btn.disabled = false;
    $("btn-practice").disabled = false;
    btn.classList.remove("busy");
  }
}

function replay() {
  if (!state.result) return;
  state.playhead = 0;
  state.lastFrame = 0;
  state.playing = true;
  scene.particles = [];
  $("btn-skip").hidden = state.outcomeShown;
  updateTransport();
}

function renderConsole(logs) {
  const el = $("console");
  if (!logs) {
    el.innerHTML = `<span class="dim">// print() aparece aqui</span>`;
    return;
  }
  if (!logs.length) {
    el.innerHTML = `<span class="dim">// nenhum print() neste turno</span>`;
    return;
  }
  // cada linha na cor do robô; com a aba de um robô aberta, as dos outros ficam apagadas
  el.innerHTML = logs.map((l) => {
    const other = typeof state.tab === "number" && l.robot !== state.tab;
    return `<span class="log${other ? " other" : ""}" style="--robot:${robotColor(l.robot)}"><span class="dim">t${pad(l.tick)}</span> <b>r${l.robot}</b> ${escapeHtml(l.text)}</span>`;
  }).join("\n");
}

// ================================================================ HUD

function frames() {
  return state.result?.frames ?? null;
}

const MAX_TICKETS = 9;

function updateHud(force = false) {
  const f = frames();
  const index = f ? Math.min(Math.floor(state.playhead), f.length - 1) : 0;
  if (!force && index === state.hudFrame) return;
  state.hudFrame = index;
  updateInspector(index);
  const frame = f?.[index];
  const tick = frame?.tick ?? 0;
  $("hud-tick").textContent = pad(tick);
  $("hud-tick-bar").style.width = `${(tick / state.level.maxTicks) * 100}%`;
  $("scrub").value = index;

  const delivered = new Set(frame?.deliveredOrders ?? []);
  const orders = state.level.orders;
  const contract = state.mode === "CONTRACT" && (state.shift?.mode ?? "CONTRACT") === "CONTRACT" && state.player.contract;
  $("hud-cash").textContent = contract ? money((state.playedContract ?? state.player.contract).reward) : money(state.cash[index] ?? 0);
  const consoleTask = state.mode === "CONTRACT" && (state.shift?.expectedOutput ?? state.player?.contract?.expectedOutput ?? []).length;
  $("hud-delivered").textContent = orders.length ? `${delivered.size}/${orders.length} entregues` : consoleTask ? "Console" : "Sem pedidos";
  const combo = f && !contract ? state.combo?.[index] ?? 1 : 1;
  $("hud-combo").hidden = combo <= 1;
  $("hud-combo").textContent = `COMBO ×${combo.toLocaleString("pt-BR", { minimumFractionDigits: 1 })}`;

  // sem replay: prévia dos primeiros pedidos do turno; no replay: os que já chegaram e faltam entregar
  const visible = orders
    .map((o, i) => ({ ...o, i }))
    .filter((o) => (f ? o.arrival <= tick && !delivered.has(o.i) : true))
    .slice(0, MAX_TICKETS);
  const hidden = (f ? orders.filter((o, i) => o.arrival <= tick && !delivered.has(i)).length : orders.length) - visible.length;
  $("hud-orders").innerHTML = visible.map((o) => {
    const late = f && o.value && tick > o.deadline;
    const tip = o.golden ? 'title="Pedido dourado: vale 10 vezes mais"' : o.urgent ? 'title="Urgente: metade do prazo, valor em dobro"' : "";
    return `<li class="${late ? "late" : ""}${o.urgent ? " urgent" : ""}${o.golden ? " golden" : ""}" ${tip}>
      ${icon(o.item)}<span>${o.golden ? "★" : ""}${o.urgent ? "⚡" : ""}${escapeHtml(o.item)}${o.quantity > 1 ? ` ×${o.quantity}` : ""}</span>
      <small>${o.value ? `${f ? `≤${o.deadline}` : `t${o.arrival}`} · $${o.value}` : f ? "" : `chega t${o.arrival}`}</small></li>`;
  }).join("") + (hidden > 0 ? `<li class="more">+${hidden}</li>` : "")
    + (f && !visible.length ? `<li class="more">fila vazia</li>` : "");
}

function updateTransport() {
  const f = frames();
  const has = !!f && f.length > 1;
  for (const id of ["btn-restart", "btn-play-pause", "btn-step", "scrub"]) $(id).disabled = !has;
  $("scrub").max = has ? f.length - 1 : 0;
  $("btn-play-pause").textContent = state.playing ? "❚❚" : "▶";
  $("btn-speed").textContent = SPEEDS[state.speed].label;
}

// ================================================================ depurador do replay

/**
 * O servidor manda, em cada quadro, a linha da ação que cada robô pediu, a função em que estava e as
 * variáveis (globais: só as que mudaram). Aqui isso vira o estado completo do script por quadro.
 */
function resetInspector(f) {
  state.traceCache = [];
  state.hasTrace = !!f?.some((fr) => fr.robots.some((r) => r.trace));
  const robots = f?.[0]?.robots.length ?? 0;
  if (state.inspect >= robots) state.inspect = 0;
  $("tab-inspector").hidden = !state.hasTrace;
  if (!state.hasTrace) showPane("console");
  clearActiveLines();
  state.hudFrame = -1;
}

function robotTrace(robot) {
  if (state.traceCache[robot]) return state.traceCache[robot];
  const out = [];
  let globals = {};
  let last = null;
  for (const fr of frames() ?? []) {
    const t = fr.robots[robot]?.trace;
    if (t) {
      const changed = new Set(Object.keys(t.globals ?? {}));
      globals = { ...globals, ...(t.globals ?? {}) };
      const locals = t.locals ?? null;
      // local só "muda" se a função é a mesma do tick anterior (entrar numa função não conta)
      if (locals && last?.locals && last.fn === t.fn) {
        for (const [k, v] of Object.entries(locals)) if (last.locals[k] !== v) changed.add(k);
      }
      last = { tick: fr.tick, scope: t.scope, line: t.line, fn: t.fn ?? null, locals, globals, changed, done: t.line === 0 };
    } else if (last) {
      last = { ...last, tick: fr.tick, changed: new Set() };
    }
    out.push(last);
  }
  state.traceCache[robot] = out;
  return out;
}

function clearActiveLines() {
  for (const ed of [editors.common, ...editors.robots]) ed?.setActive(null);
}

function showPane(pane) {
  state.pane = pane === "inspector" && state.hasTrace ? "inspector" : "console";
  const insp = state.pane === "inspector";
  $("console").hidden = insp;
  $("inspector").hidden = !insp;
  $("console-box").classList.toggle("inspecting", insp);
  $("tab-console").classList.toggle("active", !insp);
  $("tab-inspector").classList.toggle("active", insp);
  $("tab-console").setAttribute("aria-selected", String(!insp));
  $("tab-inspector").setAttribute("aria-selected", String(insp));
  state.hudFrame = -1;
}

const scopeTab = (entry) => (entry.scope === "ROBOT" ? state.inspect : "common");

function updateInspector(index) {
  const f = frames();
  if (!state.hasTrace || !f) {
    clearActiveLines();
    return;
  }
  const entry = robotTrace(state.inspect)[index];
  // linha atual em amarelo no editor da aba certa (comum ou do robô)
  const target = entry && !entry.done ? editorFor(scopeTab(entry)) : null;
  for (const ed of [editors.common, ...editors.robots]) {
    if (ed && ed !== target) ed.setActive(null);
  }
  target?.setActive(entry.line, !state.playing);
  if (state.pane !== "inspector") return;

  const robots = f[0].robots.length;
  const options = Array.from({ length: robots }, (_, i) =>
    `<option value="${i}" ${i === state.inspect ? "selected" : ""}>Robô ${i}</option>`).join("");
  let where;
  if (!entry) where = "antes do primeiro tick";
  else if (entry.done) where = `tick ${pad(entry.tick)} · <b>programa terminou</b>`;
  else {
    const file = entry.scope === "ROBOT" ? `do robô ${state.inspect}` : "do comum";
    where = `tick ${pad(entry.tick)} · <button data-goto>linha ${entry.line} ${file}</button>`
      + (entry.fn ? ` · em <code>${escapeHtml(entry.fn)}()</code>` : "");
  }
  const row = (name, value, changed) => `<div class="insp-row ${changed ? "changed" : ""}">
      <button class="watch ${state.watch.has(name) ? "on" : ""}" data-watch="${escapeHtml(name)}"
        title="Pausar o replay quando ${escapeHtml(name)} mudar" aria-pressed="${state.watch.has(name)}">👁</button>
      <code>${escapeHtml(name)}</code><span>${escapeHtml(value)}</span></div>`;
  let vars = "";
  if (entry?.locals && !entry.done) {
    const names = Object.keys(entry.locals);
    vars += `<div class="insp-section">LOCAIS DE ${escapeHtml(entry.fn)}()</div>`
      + (names.length ? names.map((k) => row(k, entry.locals[k], entry.changed.has(k))).join("")
        : `<p class="insp-empty">nenhuma</p>`);
  }
  const globals = Object.keys(entry?.globals ?? {}).sort();
  vars += `<div class="insp-section">GLOBAIS</div>`
    + (globals.length ? globals.map((k) => row(k, entry.globals[k], entry.changed.has(k))).join("")
      : `<p class="insp-empty">nenhuma variável com let ainda</p>`);
  $("inspector").innerHTML = `<div class="insp-head"><select id="insp-robot" aria-label="Robô inspecionado">${options}</select>
      <span class="insp-where">${where}</span></div>${vars}
    <p class="insp-hint">👁 pausa quando a variável muda · clique no número de uma linha do editor para pausar
      quando um robô chegar nela · → avança um tick</p>`;
}

/** Ponto de parada ou variável vigiada no quadro: devolve o aviso, ou nulo para seguir. */
function debugStop(index) {
  if (!state.hasTrace) return null;
  const f = frames();
  const robots = f[index].robots.length;
  for (let r = 0; r < robots; r++) {
    const t = f[index].robots[r].trace;
    if (!t || !t.line) continue;
    const ed = t.scope === "ROBOT" ? editors.robots[r] : editors.common;
    if (ed?.breakpoints.has(t.line)) {
      if (r !== state.inspect) {
        state.inspect = r;
        state.watch.clear();
      }
      return `Robô ${r} chegou na linha ${t.line} ${t.scope === "ROBOT" ? `do robô ${r}` : "do comum"}`;
    }
  }
  if (state.watch.size) {
    const entry = robotTrace(state.inspect)[index];
    const hit = [...(entry?.changed ?? [])].find((k) => state.watch.has(k));
    if (hit) {
      const value = entry.locals?.[hit] ?? entry.globals[hit];
      return `Robô ${state.inspect}: ${hit} mudou para ${value}`;
    }
  }
  return null;
}

$("tab-console").onclick = () => { sfx.click(); showPane("console"); };
$("tab-inspector").onclick = () => { sfx.click(); showPane("inspector"); };
$("inspector").addEventListener("change", (e) => {
  if (e.target.id !== "insp-robot") return;
  state.inspect = Number(e.target.value);
  state.watch.clear();
  if (editors.robots[state.inspect]) selectTab(state.inspect, false);
  state.hudFrame = -1;
});
$("inspector").addEventListener("click", (e) => {
  const watch = e.target.closest("[data-watch]");
  if (watch) {
    const name = watch.dataset.watch;
    if (state.watch.has(name)) state.watch.delete(name);
    else state.watch.add(name);
    sfx.click();
    state.hudFrame = -1;
    return;
  }
  if (e.target.closest("[data-goto]")) {
    const entry = robotTrace(state.inspect)[Math.min(Math.floor(state.playhead), frames().length - 1)];
    if (!entry || entry.done) return;
    selectTab(scopeTab(entry));
    currentEditor().scrollToLine(entry.line);
  }
});

// ================================================================ loop principal

let last = 0;
function loop(now) {
  const t = now / 1000;
  const dt = Math.min(0.1, last ? t - last : 0);
  last = t;

  if (state.screen === "game" && state.level) {
    const f = frames();
    if (f && state.playing) {
      const end = f.length - 1;
      state.playhead = Math.min(end, state.playhead + dt * SPEEDS[state.speed].tps);
      while (state.lastFrame < Math.floor(state.playhead)) {
        state.lastFrame++;
        scene.fireEvents(f[state.lastFrame], f[state.lastFrame - 1]);
        frameSound(f[state.lastFrame], f[state.lastFrame - 1]);
        const stop = debugStop(state.lastFrame);
        if (stop) {
          state.playing = false;
          state.playhead = state.lastFrame;
          updateTransport();
          showPane("inspector");
          toast(stop);
          break;
        }
      }
      if (state.playhead >= end) {
        state.playing = false;
        updateTransport();
        if (!state.outcomeShown) {
          const result = state.result;
          clearTimeout(state.outcomeTimer);
          state.outcomeTimer = setTimeout(() => state.result === result && !state.outcomeShown && showOutcome(), 350);
        }
      }
    }
    scene.render(t, state.playhead);
    updateHud();
  } else if (state.screen === "title" && titleScene.level) {
    const tf = state.title.frames;
    if (tf) {
      const tt = state.title;
      tt.playhead += dt * 6;
      if (tt.playhead >= tf.length + 6) {
        tt.playhead = 0;
        tt.lastFrame = 0;
      }
      while (tt.lastFrame < Math.min(Math.floor(tt.playhead), tf.length - 1)) {
        tt.lastFrame++;
        titleScene.fireEvents(tf[tt.lastFrame], tf[tt.lastFrame - 1]);
      }
    }
    titleScene.render(t, Math.min(state.title.playhead, (tf?.length ?? 1) - 1));
  }
  requestAnimationFrame(loop);
}

function frameSound(frame, previous) {
  const types = new Set(frame.events.map((e) => e.type));
  const combo = frame.events.filter((e) => e.type === "COMBO").at(-1);
  if (types.has("GOLDEN")) sfx.golden();
  else if (combo) sfx.combo(Number(combo.detail));
  else if (types.has("DELIVER")) sfx.deliver();
  else if (types.has("BUMP") || types.has("BLOCKED")) sfx.bump();
  else if (types.has("PICK")) sfx.pick();
  else if (SPEEDS[state.speed].tps <= 10 && frame.robots.some((r, i) => r.x !== previous.robots[i].x || r.y !== previous.robots[i].y)) sfx.step();
}

// ================================================================ controles

$("btn-practice").onclick = () => run(true);
$("btn-run").onclick = () => run();
$("btn-heat").onclick = () => {
  scene.heatOn = !scene.heatOn;
  $("btn-heat").setAttribute("aria-pressed", String(scene.heatOn));
  $("btn-heat").classList.toggle("off", !scene.heatOn);
  sfx.click();
};
$("btn-reset").onclick = () => {
  const ed = currentEditor();
  ed.textarea.focus();
  ed.textarea.select();
  // via insert: o Ctrl+Z desfaz a restauração
  const p = state.player;
  ed.insert(state.tab === "common" ? ""
    : state.mode === "CONTRACT" && p.contract ? p.contract.starter : p.starterRobot);
  sfx.click();
};
$("btn-play-pause").onclick = () => togglePlay();
$("btn-restart").onclick = () => {
  state.playhead = 0;
  state.lastFrame = 0;
  state.playing = true;
  updateTransport();
};
$("btn-step").onclick = () => step();
$("btn-speed").onclick = () => {
  state.speed = (state.speed + 1) % SPEEDS.length;
  sfx.click();
  updateTransport();
};
$("btn-skip").onclick = () => {
  const f = frames();
  if (!f) return;
  state.playhead = f.length - 1;
  state.lastFrame = f.length - 1;
};
$("scrub").oninput = (e) => {
  state.playing = false;
  state.playhead = Number(e.target.value);
  state.lastFrame = state.playhead;
  updateTransport();
};
document.querySelectorAll("#mode-switch [data-mode]").forEach((b) => {
  b.onclick = () => { sfx.click(); setMode(b.dataset.mode); };
});
$("btn-shop").onclick = () => { sfx.click(); location.hash = "#melhorias"; };
$("btn-shift").onclick = () => { sfx.click(); location.hash = "#turno"; };
$("btn-go-shift").onclick = () => { sfx.start(); location.hash = "#turno"; };
$("go-title").onclick = () => { sfx.click(); location.hash = ""; };
$("btn-play").onclick = () => { sfx.start(); location.hash = "#turno"; };
$("btn-manual").onclick = () => { sfx.click(); $("manual").showModal(); };
$("btn-account").onclick = () => { sfx.click(); accountDialog(); };
$("btn-logout-title").onclick = () => { sfx.click(); logout(); };
$("btn-sound").onclick = () => updateSoundButton(toggleMute());
$("btn-contrast").onclick = () => {
  sfx.click();
  setContrast(localStorage.getItem("armazem:contrast") !== "1");
};

function setContrast(on) {
  localStorage.setItem("armazem:contrast", on ? "1" : "0");
  document.body.dataset.contrast = on ? "high" : "normal";
  $("btn-contrast").setAttribute("aria-pressed", String(on));
  $("btn-contrast").title = on ? "Alto contraste ligado" : "Alto contraste desligado";
  scene.setContrast(on);
  titleScene.setContrast(on);
}
document.querySelectorAll("[data-close]").forEach((b) => { b.onclick = () => b.closest("dialog").close(); });

function updateSoundButton(muted) {
  $("btn-sound").textContent = muted ? "✕" : "♪";
  $("btn-sound").setAttribute("aria-pressed", String(!muted));
  $("btn-sound").title = muted ? "Som desligado" : "Som ligado";
}

function togglePlay() {
  const f = frames();
  if (!f) return;
  if (!state.playing && state.playhead >= f.length - 1) {
    state.playhead = 0;
    state.lastFrame = 0;
  }
  state.playing = !state.playing;
  updateTransport();
}

function step() {
  const f = frames();
  if (!f) return;
  state.playing = false;
  const next = Math.min(Math.floor(state.playhead) + 1, f.length - 1);
  state.playhead = next;
  if (next > state.lastFrame) {
    scene.fireEvents(f[next], f[next - 1]);
    frameSound(f[next], f[next - 1]);
    state.lastFrame = next;
  }
  updateTransport();
}

document.addEventListener("keydown", (e) => {
  if (document.querySelector("dialog[open]")) return;
  const typing = e.target instanceof HTMLTextAreaElement || e.target instanceof HTMLInputElement;
  if (e.altKey && /^[0-9]$/.test(e.key) && state.screen === "game") {
    e.preventDefault();
    const n = Number(e.key);
    selectTab(n === 0 ? "common" : n - 1);
    return;
  }
  if (e.key === "F1") {
    e.preventDefault();
    $("manual").showModal();
  } else if (state.screen === "title" && e.key === "Enter" && isSignedIn()) {
    $("btn-play").click();
  } else if (state.screen === "game" && !typing) {
    if (e.key === " ") {
      e.preventDefault();
      togglePlay();
    } else if (e.key === "ArrowRight") {
      step();
    }
  }
});

// dica de coordenadas ao passar o mouse
const viewport = $("viewport");
viewport.addEventListener("mousemove", (e) => {
  if (!state.level) return;
  const tile = scene.tileAt(e.clientX, e.clientY);
  scene.hover = tile;
  const tip = $("tooltip");
  if (!tile) {
    tip.hidden = true;
    return;
  }
  const ch = state.level.tiles[tile.y][tile.x];
  const shelf = state.level.shelves.find((s) => s.x === tile.x && s.y === tile.y);
  const robot = scene.robotAt(tile.x, tile.y, state.playhead);
  let what = { "#": "Parede", ".": "Piso", D: "Doca de entrega", S: "Estante" }[ch];
  if (shelf) {
    what = `Estante · ${icon(shelf.item)} <b style="color:${itemPalette(shelf.item).css}">${escapeHtml(shelf.item)}</b>`;
    const frames = state.result?.frames;
    const stock = frames?.[Math.min(Math.floor(state.playhead), frames.length - 1)]?.stock;
    if (stock) what += ` · estoque ${stock[state.level.shelves.indexOf(shelf)]}`;
  }
  tip.innerHTML = `<code><span class="ax">x=${tile.x}</span> <span class="ay">y=${tile.y}</span></code><span>${what}</span>${robot >= 0 ? `<span style="color:${robotColor(robot)}">Robô ${robot} · clique para editar</span>` : ""}`;
  viewport.style.cursor = robot >= 0 ? "pointer" : "";
  const box = $("stage").getBoundingClientRect();
  tip.style.left = `${e.clientX - box.left + 16}px`;
  tip.style.top = `${e.clientY - box.top + 16}px`;
  tip.hidden = false;
});
// clicar num robô abre a aba dele
viewport.addEventListener("click", (e) => {
  if (!state.level) return;
  const tile = scene.tileAt(e.clientX, e.clientY);
  const robot = tile ? scene.robotAt(tile.x, tile.y, state.playhead) : -1;
  if (robot >= 0 && editors.robots[robot]) {
    sfx.click();
    selectTab(robot);
    if (state.hasTrace && frames()) showPane("inspector");
  }
});
viewport.addEventListener("mouseleave", () => {
  scene.hover = null;
  $("tooltip").hidden = true;
});

window.addEventListener("resize", () => {
  scene.resize();
  titleScene.resize();
});
window.addEventListener("hashchange", route);

// ================================================================ início

// aba que volta depois de um tempo escondida: os turnos que rodaram enquanto isso
let hiddenAt = 0;
document.addEventListener("visibilitychange", async () => {
  if (document.hidden) {
    hiddenAt = Date.now();
    return;
  }
  if (!hiddenAt || Date.now() - hiddenAt < 10 * 60_000 || state.screen === "title" || state.running) return;
  hiddenAt = 0;
  const away = await collectAway().catch(() => null);
  if (!away) return;
  if (state.screen === "shop") renderShop();
  if (!$("modal").open) awayDialog(away);
  else toast(`Enquanto você esteve fora: ${plural(away.shifts, "turno", "turnos")}, +${money(away.earnings)}`);
});

function init() {
  showFlash();
  updateSoundButton(isMuted());
  setContrast(localStorage.getItem("armazem:contrast") === "1");
  route();
  requestAnimationFrame(loop);
}

init();

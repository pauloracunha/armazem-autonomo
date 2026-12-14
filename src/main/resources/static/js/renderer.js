// Renderizador isométrico em pixel art.
// O mundo é desenhado num canvas pequeno (resolução "nativa" da arte) e ampliado por um fator
// inteiro no canvas visível, com imageSmoothingEnabled = false: pixels nítidos, sem borrão.

import {
  makeCanvas, diamondRows, fillDiamond, prism, bottomY, forEachDiamondPixel,
  bayer, seeded, hashString, itemPalette, assignItemColors, drawItemTag, drawText, textWidth,
} from "./pixel.js";

const TW = 32;           // largura do losango do piso
const HW = 16;           // meia largura
const HH = 8;            // meia altura
const WALL_H = 22;       // parede do fundo
const WALL_LOW = 5;      // mureta da frente (corte para não esconder robôs)
const SHELF_OFFSET = 26; // altura da estante acima do piso
const PAD = 10;

export const ROBOT_COLORS = ["#f2b33d", "#57c1e8", "#e8655a", "#8fd16a", "#c38cf0", "#f08cc3", "#5fd6c4", "#e8e8e8"];
const FLOOR_SHADES = ["#1d2025", "#24282e", "#2b3036", "#33383f", "#3d434b"];
const STRIPE_LIT = ["#6b5415", "#9a7a1d", "#c9a12a", "#e8bd3a", "#f5cf55"];
// cores das réguas: x (ciano) e y (rosa) — as mesmas da dica do mouse
const AXIS_X = "#57c1e8";
const AXIS_Y = "#f0a6cf";
const DIRS = { north: [0, -1], south: [0, 1], east: [1, 0], west: [-1, 0] };

const easeInOut = (t) => (t < 0.5 ? 2 * t * t : 1 - (-2 * t + 2) ** 2 / 2);

function shade(hex, amount) {
  const n = parseInt(hex.slice(1), 16);
  const f = (v) => Math.max(0, Math.min(255, Math.round(v * amount)));
  return `rgb(${f(n >> 16)}, ${f((n >> 8) & 255)}, ${f(n & 255)})`;
}

export class Scene {
  /** @param canvas canvas visível; null para gerar só a imagem de baixa resolução (miniaturas). */
  constructor(canvas) {
    this.canvas = canvas;
    this.ctx = canvas?.getContext("2d") ?? null;
    this.scale = 1;
    this.level = null;
    this.frames = null;
    this.particles = [];
    this.texts = [];
    this.shake = 0;
    this.hover = null;
    this.lastTime = 0;
    this.highContrast = false;
    /** Robô cuja aba está aberta no editor (marcado na cena) ou null. */
    this.selected = null;
    this.heatOn = true;
  }

  /** Alto contraste: piso liso com grade forte e réguas brancas. */
  setContrast(on) {
    this.highContrast = on;
    if (this.level) this.buildFloor();
  }

  // ---------------------------------------------------------------- montagem da fase

  setLevel(level) {
    this.level = level;
    this.collisions = [];
    const { width: w, height: h } = level;
    this.originX = h * HW + PAD;
    this.originY = WALL_H + 24 + PAD;
    this.W = (w + h) * HW + PAD * 2;
    this.H = this.originY + (w + h - 2) * HH + TW / 2 + PAD + 4;
    [this.low, this.g] = makeCanvas(this.W, this.H);

    this.walls = new Set();
    level.tiles.forEach((row, y) => [...row].forEach((t, x) => t === "#" && this.walls.add(`${x},${y}`)));
    this.shelfAt = new Map(level.shelves.map((s) => [`${s.x},${s.y}`, s.item]));
    assignItemColors(level.shelves.map((s) => s.item));

    this.buildSprites();
    this.buildFloor();
    this.buildStatics();
    this.frames = null;
    this.particles = [];
    this.texts = [];
    this.facing = level.robots.map(() => "south");
    this.resize();
  }

  /** Vértice superior do losango do piso na posição (x, y) do grid. */
  iso(x, y) {
    return [this.originX + (x - y) * HW, this.originY + (x + y) * HH];
  }

  isWall(x, y) {
    const { width, height } = this.level;
    return x < 0 || y < 0 || x >= width || y >= height || this.walls.has(`${x},${y}`);
  }

  buildSprites() {
    // parede alta com tijolos
    const wallColors = { top: "#5a616e", left: "#454b57", right: "#353a44", edge: "#24272d", ridge: "#4f5663", rim: "#6f7887" };
    const [wall, wg] = makeCanvas(TW, TW / 2 + WALL_H + 1);
    prism(wg, 0, 0, TW, WALL_H, wallColors);
    for (let i = 0; i < TW; i++) {
      const top = bottomY(TW, i) + 1;
      const left = i < TW / 2;
      for (let k = 6; k < WALL_H; k += 6) {
        wg.fillStyle = left ? "#3b4049" : "#2d3139";
        wg.fillRect(i, top + k, 1, 1);
        const row = k / 6;
        if ((i + row * 4) % 8 === 0) wg.fillRect(i, top + k - 5, 1, 5);
      }
    }
    this.wallSprite = wall;

    // mureta da frente com faixa de segurança
    const [low, lg] = makeCanvas(TW, TW / 2 + WALL_LOW + 1);
    prism(lg, 0, 0, TW, WALL_LOW, { top: "#4a505b", left: "#3a3f48", right: "#2d3139", edge: "#1b1d21", rim: "#5d6471" });
    // faixa vermelha na lateral da mureta (diferente da doca listrada de amarelo)
    for (let i = 0; i < TW; i++) {
      lg.fillStyle = i < TW / 2 ? "#b8483d" : "#8e352d";
      lg.fillRect(i, bottomY(TW, i) + 3, 1, 1);
    }
    this.lowWallSprite = low;

    // estantes: geradas sob demanda por item e quantidade de caixas (a cor das caixas identifica o produto)
    this.shelfSprites = new Map();
  }

  /**
   * Sprite da estante {@code index} no quadro atual: cada caixa é uma unidade em estoque, e a caixa some
   * quando um robô pega. Até 4 unidades, 2 prateleiras de 2 caixas; até 8, 2 de 4; até 12, 3 de 4; acima
   * disso, proporcional.
   */
  shelfSprite(item, index) {
    const cap = this.shelfCaps?.[index] ?? 0;
    const slots = cap > 8 ? 12 : cap > 4 ? 8 : 4;
    const n = this.currentStock && index >= 0 && cap ? this.currentStock[index] ?? 0 : slots;
    const boxes = cap > slots ? Math.ceil((n * slots) / cap) : Math.min(n, slots);
    const key = `${item}|${boxes}|${slots}`;
    let sprite = this.shelfSprites.get(key);
    if (!sprite) {
      sprite = this.makeShelf(item, boxes, slots);
      this.shelfSprites.set(key, sprite);
    }
    return sprite;
  }

  makeShelf(item, boxes = 4, slots = 4) {
    const tiers = slots === 12 ? [2, 14, 26] : [2, 14];
    // 3 prateleiras: a estante cresce para cima (o sprite guarda quanto, para ser desenhado mais alto)
    const extra = (tiers.length - 2) * 12;
    const base = SHELF_OFFSET + extra;
    const [c, g] = makeCanvas(TW, base + TW / 2 + 2);
    c.extra = extra;
    const wood = { top: "#c27a35", left: "#8e5424", right: "#6e3f1a", edge: "#3e2410" };
    const box = itemPalette(item);
    // poste do fundo
    g.fillStyle = "#24416a";
    g.fillRect(15, base + 1 - 24 - extra, 2, 24 + extra);
    const perLevel = slots / tiers.length;
    // a prateleira de baixo enche primeiro; as caixas de cima somem primeiro
    tiers.forEach((z, level) => {
      const y0 = base + 1 - z;
      prism(g, 2, y0, 28, 2, wood);
      for (let k = 0; k < perLevel; k++) {
        if (level * perLevel + k >= boxes) break;
        if (perLevel === 2) prism(g, 5 + k * 10, y0 - 3 + k * 2, 12, 6, box);
        else prism(g, 4 + k * 6, y0 - 2 + (k % 2), 8, 5, box);
      }
    });
    // postes laterais (frente aberta)
    for (const [x, y] of [[2, base + 8], [28, base + 8]]) {
      g.fillStyle = "#4f86c6";
      g.fillRect(x, y - 26 - extra, 1, 26 + extra);
      g.fillStyle = "#2b4f7a";
      g.fillRect(x + 1, y - 26 - extra, 1, 26 + extra);
    }
    // placa de identificação no topo da estante: cor + símbolo do item
    drawItemTag(g, 11, 0, item);
    return c;
  }

  /** Piso pré-renderizado: iluminação de lâmpadas com dithering, oclusão junto às paredes, doca e marcações. */
  buildFloor() {
    const { width: w, height: h } = this.level;
    const [floor, fg] = makeCanvas(this.W, this.H);
    const rnd = seeded(hashString(this.level.id));

    const lamps = [];
    for (let ly = 1.5; ly < h - 1; ly += 3) {
      for (let lx = 1.5; lx < w - 1; lx += 4) {
        const [sx, sy] = this.iso(lx, ly);
        lamps.push([sx, sy + HH]);
      }
    }

    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        if (this.isWall(x, y)) continue;
        const tile = this.level.tiles[y][x];
        const [sx, sy] = this.iso(x, y);
        const ox = sx - HW;
        const wallN = this.isWall(x, y - 1);
        const wallW = this.isWall(x - 1, y);
        const isShelf = tile === "S";
        const rows = diamondRows(TW);

        forEachDiamondPixel(TW, (px, py) => {
          const X = ox + px, Y = sy + py;
          let light = 0;
          for (const [lx, ly] of lamps) {
            const d = Math.hypot(X - lx, (Y - ly) * 2);
            light += Math.max(0, 1 - d / 62);
          }
          light = Math.min(1, light);
          let level = 0.7 + light * 3 + (rnd() - 0.5) * 0.35 + bayer(X, Y) - 0.5;
          if (this.highContrast) level = 3.2;

          // oclusão ambiente: escurece a borda que encosta numa parede
          const distN = px >= HW ? py - (px - HW) / 2 : Infinity;
          const distW = px < HW ? py - (HW - 1 - px) / 2 : Infinity;
          if (!this.highContrast) {
            if (wallN && distN < 4) level -= (4 - distN) * 0.45;
            if (wallW && distW < 4) level -= (4 - distW) * 0.45;
          }
          if (isShelf) level -= 0.8;

          const idx = Math.max(0, Math.min(4, Math.floor(level)));
          const [x0, len] = rows[py];
          const edge = px === x0 || px === x0 + len - 1;
          const seam = this.highContrast ? edge : py < 8 && edge;

          if (tile === "D") {
            const stripe = ((px + py * 2) >> 2) & 1;
            fg.fillStyle = stripe ? STRIPE_LIT[this.highContrast ? 4 : idx] : "#1a1c20";
          } else {
            fg.fillStyle = seam ? (this.highContrast ? "#08090b" : "#17191d") : FLOOR_SHADES[idx];
          }
          fg.fillRect(X, Y, 1, 1);
        });

        // sujeira/rachaduras discretas
        if (tile === "." && rnd() < 0.35 && !this.highContrast) {
          fg.fillStyle = "#1a1d21";
          const px = 8 + Math.floor(rnd() * 16), py = 4 + Math.floor(rnd() * 8);
          fg.fillRect(ox + px, sy + py, 2, 1);
          fg.fillRect(ox + px + 1, sy + py + 1, 1, 1);
        }
      }
    }

    // marca de partida dos robôs
    for (const r of this.level.robots) {
      const [sx, sy] = this.iso(r.x, r.y);
      diamondRows(16).forEach(([x0, len], y) => {
        fg.fillStyle = "#57c1e8";
        fg.globalAlpha = 0.35;
        fg.fillRect(sx - 8 + x0, sy + 4 + y, 1, 1);
        fg.fillRect(sx - 8 + x0 + len - 1, sy + 4 + y, 1, 1);
        fg.globalAlpha = 1;
      });
    }
    // réguas de coordenadas: x ao longo da borda inferior esquerda, y ao longo da inferior direita
    const colorX = this.highContrast ? "#ffffff" : AXIS_X;
    const colorY = this.highContrast ? "#ffffff" : AXIS_Y;
    for (let x = 0; x < w; x++) {
      const [sx, sy] = this.iso(x, h);
      const label = String(x);
      drawText(fg, label, Math.round(sx - textWidth(label) / 2), sy + 5, colorX, "#08090b");
    }
    for (let y = 0; y < h; y++) {
      const [sx, sy] = this.iso(w, y);
      const label = String(y);
      drawText(fg, label, Math.round(sx - textWidth(label) / 2), sy + 5, colorY, "#08090b");
    }
    this.floorLayer = floor;
  }

  /** Paredes e estantes, com profundidade (x + y) para ordenar junto com os robôs. */
  buildStatics() {
    const { width: w, height: h } = this.level;
    this.statics = [];
    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        const [sx, sy] = this.iso(x, y);
        if (this.isWall(x, y)) {
          const front = y === h - 1 || x === w - 1;
          const sprite = front ? this.lowWallSprite : this.wallSprite;
          const height = front ? WALL_LOW : WALL_H;
          this.statics.push({ depth: x + y, draw: (g) => g.drawImage(sprite, sx - HW, sy - height) });
        } else if (this.shelfAt.has(`${x},${y}`)) {
          const item = this.shelfAt.get(`${x},${y}`);
          // índice na lista de estantes (linha a linha): o mesmo do estoque em cada quadro do replay
          const index = this.level.shelves.findIndex((s) => s.x === x && s.y === y);
          this.statics.push({ depth: x + y + 0.1,
            draw: (g) => {
              const sprite = this.shelfSprite(item, index);
              g.drawImage(sprite, sx - HW, sy - SHELF_OFFSET - sprite.extra);
            } });
        }
      }
    }
  }

  // ---------------------------------------------------------------- replay

  setFrames(frames) {
    this.frames = frames;
    const { caps, perFrame } = this.computeShelfStock(frames);
    this.shelfCaps = caps;
    this.shelfStock = perFrame;
    this.facing = this.level.robots.map(() => "south");
    // onde cada batida/bloqueio aconteceu: a posição do robô no quadro anterior (ele não saiu do lugar)
    this.collisions = [];
    frames?.forEach((f, i) => {
      for (const ev of f.events) {
        if ((ev.type === "BUMP" || ev.type === "BLOCKED") && ev.robot >= 0) {
          const r = (frames[i - 1] ?? f).robots[ev.robot];
          this.collisions.push({ frame: i, x: r.x, y: r.y });
        }
      }
    });
  }

  /**
   * Estoque de cada estante em cada quadro. Com estoque compartilhado o servidor manda o total do produto
   * em todas as estantes dele; aqui o total é repartido entre elas: o pick tira a caixa da estante onde o
   * robô está e a reposição entra na estante mais vazia. O primeiro quadro tem tudo cheio: a capacidade.
   */
  computeShelfStock(frames) {
    const shelves = this.level.shelves;
    if (!frames?.[0]?.stock?.length) return { caps: null, perFrame: null };
    const byItem = new Map();
    shelves.forEach((s, i) => byItem.set(s.item, [...(byItem.get(s.item) ?? []), i]));
    // estoque compartilhado: as estantes do mesmo item formam um grupo; senão cada uma é o seu
    const groups = [];
    for (const idx of byItem.values()) {
      if (this.level.sharedStock && idx.length > 1) groups.push(idx);
      else idx.forEach((i) => groups.push([i]));
    }
    const first = frames[0].stock;
    const caps = new Array(shelves.length);
    const v = new Array(shelves.length);
    for (const g of groups) {
      const total = first[g[0]];
      g.forEach((i, j) => {
        caps[i] = Math.ceil(total / g.length);
        v[i] = Math.floor(total / g.length) + (j < total % g.length ? 1 : 0);
      });
    }
    const shelfAt = new Map(shelves.map((s, i) => [`${s.x},${s.y}`, i]));
    const perFrame = [v.slice()];
    for (let f = 1; f < frames.length; f++) {
      const { stock, events, robots } = frames[f];
      // pick (−1) e devolução (+1) na estante onde o robô está
      const moved = new Map();
      for (const ev of events) {
        if ((ev.type !== "PICK" && ev.type !== "RETURN") || ev.robot < 0) continue;
        const r = robots[ev.robot];
        const i = shelfAt.get(`${r.x},${r.y}`);
        if (i !== undefined) moved.set(i, (moved.get(i) ?? 0) + (ev.type === "PICK" ? -1 : 1));
      }
      for (const g of groups) {
        if (g.length === 1) {
          v[g[0]] = stock[g[0]];
          continue;
        }
        let delta = stock[g[0]] - frames[f - 1].stock[g[0]];
        for (const i of g) {
          const m = moved.get(i) ?? 0;
          const applied = m < 0 ? -Math.min(v[i], -m) : m;
          v[i] += applied;
          delta -= applied;
        }
        // o que sobrou é reposição (entra na mais vazia) ou ajuste (sai da mais cheia)
        while (delta > 0) {
          const i = g.reduce((a, b) => (v[b] / caps[b] < v[a] / caps[a] ? b : a));
          v[i]++;
          delta--;
        }
        while (delta < 0) {
          const i = g.reduce((a, b) => (v[b] > v[a] ? b : a));
          if (v[i] === 0) break;
          v[i]--;
          delta++;
        }
      }
      perFrame.push(v.slice());
    }
    return { caps, perFrame };
  }

  /** Mapa de calor das colisões até o quadro atual: quanto mais vermelho, mais batidas naquela casa. */
  drawHeat(playhead) {
    if (!this.heatOn || !this.collisions?.length) return;
    const counts = new Map();
    for (const c of this.collisions) {
      if (c.frame > playhead) break;
      const key = `${c.x},${c.y}`;
      counts.set(key, (counts.get(key) ?? 0) + 1);
    }
    const g = this.g;
    for (const [key, n] of counts) {
      const [x, y] = key.split(",").map(Number);
      const [sx, sy] = this.iso(x, y);
      g.fillStyle = `rgba(255, 70, 50, ${Math.min(0.75, 0.18 + n * 0.06)})`;
      diamondRows(TW).forEach(([x0, len], row) => g.fillRect(sx - HW + x0, sy + row, len, 1));
    }
  }

  robotStates(playhead, time) {
    if (!this.frames) {
      return this.level.robots.map((p, id) => this.robotState(id, p.x, p.y, null, false, 0, null, time));
    }
    const i = Math.min(Math.floor(playhead), this.frames.length - 1);
    const t = Math.min(playhead - i, 1);
    const a = this.frames[i];
    const b = this.frames[Math.min(i + 1, this.frames.length - 1)];
    const e = easeInOut(t);
    return a.robots.map((ra, k) => {
      const rb = b.robots[k];
      const moving = ra.x !== rb.x || ra.y !== rb.y;
      if (moving) {
        this.facing[k] = rb.x > ra.x ? "east" : rb.x < ra.x ? "west" : rb.y > ra.y ? "south" : "north";
      }
      const bump = b !== a ? b.events.find((ev) => ev.robot === k && (ev.type === "BUMP" || ev.type === "BLOCKED")) : null;
      if (bump) this.facing[k] = bump.detail;
      const x = ra.x + (rb.x - ra.x) * e;
      const y = ra.y + (rb.y - ra.y) * e;
      const holding = t < 0.5 ? ra.holding : rb.holding;
      const depth = Math.max(ra.x + ra.y, rb.x + rb.y) + 0.5;
      const state = this.robotState(k, x, y, holding, moving, t, bump ? bump.detail : null, time, depth);
      state.load = ((t < 0.5 ? ra : rb).cargo ?? []).length;
      return state;
    });
  }

  robotState(id, x, y, holding, moving, t, bumpDir, time, depth = x + y + 0.5) {
    let [sx, sy] = this.iso(x, y);
    if (bumpDir) {
      const [dx, dy] = DIRS[bumpDir];
      const push = Math.sin(t * Math.PI) * 4;
      sx += (dx - dy) * push * 0.9;
      sy += (dx + dy) * push * 0.45;
    }
    const bob = moving ? -Math.round(Math.abs(Math.sin(t * Math.PI * 2))) : (Math.floor(time * 1.6 + id) % 2 ? 0 : -1);
    return {
      id, holding, moving, depth, facing: this.facing[id] ?? "south",
      cx: Math.round(sx), by: Math.round(sy + 11) + bob, tread: moving ? Math.floor(t * 6) : 0,
    };
  }

  /** Efeitos de um quadro do replay: partículas, textos e tremor. */
  fireEvents(frame, previous) {
    if (!frame) return;
    const pos = (id) => {
      const r = frame.robots[id];
      const [sx, sy] = this.iso(r.x, r.y);
      return [sx, sy + 11];
    };
    if (previous) {
      frame.robots.forEach((r, id) => {
        const p = previous.robots[id];
        if (p && (p.x !== r.x || p.y !== r.y)) {
          const [sx, sy] = this.iso(p.x, p.y);
          this.burst(sx, sy + 11, 3, ["#6b707a", "#4c5059"], 14, 0.35, -6);
        }
      });
    }
    for (const ev of frame.events) {
      if (ev.type === "BONUS") {
        // turno completo: comemora no meio do armazém
        const [cx, cy] = this.iso((this.level.width - 1) / 2, (this.level.height - 1) / 2);
        this.burst(cx, cy, 40, ["#f5cf55", "#4cc38a", "#ffffff"], 80, 1.2, -70);
        this.float(`TURNO COMPLETO +$${ev.amount}`, cx, cy - 20, "#f5cf55");
        continue;
      }
      const [x, y] = pos(ev.robot);
      switch (ev.type) {
        case "EXPRESS":
          this.float(`EXPRESSA +$${ev.amount}`, x, y - 44, "#7fd4ff");
          break;
        case "COMBO":
          this.float(`COMBO ×${ev.detail.replace(".", ",")} +$${ev.amount}`, x, y - 56, "#ff8ad8");
          break;
        case "SLIP":
          this.float("~", x, y - 30, "#9aa0aa");
          break;
        case "BREAKDOWN":
          this.burst(x, y - 18, 16, ["#ff5a4e", "#f5a623", "#3b3f46"], 45, 0.8, -40);
          this.float("PANE!", x, y - 40, "#ff5a4e");
          this.shake = 0.2;
          break;
        case "BROKEN":
          this.float("×", x, y - 30, "#ff5a4e");
          break;
        case "REPAIR":
          this.burst(x, y - 18, 6, ["#f5cf55", "#ffffff"], 25, 0.4, -20);
          this.float(ev.detail === "0" ? "CONSERTADO" : "🔧", x, y - 36, "#4cc38a");
          break;
        case "PARTIAL":
          this.burst(x, y - 10, 8, ["#4cc38a", "#ffffff"], 30, 0.5, -30);
          this.float(`faltam ${ev.detail}`, x, y - 32, "#4cc38a");
          break;
        case "GOLDEN":
          this.burst(x, y - 10, 46, ["#f5cf55", "#fff3b0", "#ffffff", "#d99a1e"], 95, 1.4, -90);
          this.float("★ PEDIDO DOURADO ★", x, y - 70, "#f5cf55");
          this.shake = 0.15;
          break;
        case "BUMP":
        case "BLOCKED":
          this.shake = 0.22;
          this.float("!", x, y - 30, "#ff5a4e");
          this.burst(x, y - 6, 6, ["#ff5a4e", "#ffd2cc"], 40, 0.35, -20);
          break;
        case "PICK":
          this.burst(x, y - 22, 8, [itemPalette(ev.detail).css, "#ffffff"], 30, 0.45, -30);
          break;
        case "RETURN":
          this.burst(x, y - 22, 6, [itemPalette(ev.detail).css, "#6b707a"], 20, 0.4, 10);
          this.float("-1", x, y - 30, "#9aa0aa");
          break;
        case "DELIVER":
          this.burst(x, y - 10, 18, ["#4cc38a", "#f5cf55", "#ffffff"], 55, 0.9, -60);
          this.float(ev.amount ? `+$${ev.amount}` : "+1", x, y - 32, ev.amount >= 10 ? "#f5cf55" : "#4cc38a");
          break;
        case "PICK_FAILED":
          if (ev.detail === "estante vazia") {
            this.float("0", x, y - 30, "#ff5a4e");
            break;
          }
          this.float("?", x, y - 30, "#f5a623");
          break;
        case "DROP_FAILED":
          this.float("?", x, y - 30, "#f5a623");
          break;
        default:
      }
    }
  }

  burst(x, y, count, colors, speed, life, lift) {
    for (let i = 0; i < count; i++) {
      const angle = Math.random() * Math.PI * 2;
      const v = speed * (0.4 + Math.random() * 0.6);
      this.particles.push({
        x, y, vx: Math.cos(angle) * v, vy: Math.sin(angle) * v * 0.5 + lift,
        life, max: life, color: colors[i % colors.length],
      });
    }
  }

  float(text, x, y, color) {
    this.texts.push({ text, x, y, life: 0.9, max: 0.9, color });
  }

  // ---------------------------------------------------------------- desenho

  render(time, playhead) {
    const dt = Math.min(0.05, this.lastTime ? time - this.lastTime : 0);
    this.lastTime = time;
    this.draw(time, playhead, dt);
    if (this.ctx) this.blit(dt);
  }

  draw(time, playhead, dt = 0) {
    const g = this.g;
    g.fillStyle = "#101216";
    g.fillRect(0, 0, this.W, this.H);
    g.drawImage(this.floorLayer, 0, 0);

    this.drawHeat(playhead);
    if (this.hover) this.outlineTile(this.hover.x, this.hover.y);

    const frameIndex = Math.min(Math.floor(playhead), (this.frames?.length ?? 1) - 1);
    const frame = this.frames?.[frameIndex];
    this.currentStock = this.shelfStock?.[frameIndex] ?? null;
    this.blink = time % 0.8 < 0.4;
    const robots = this.robotStates(playhead, time);
    const drawables = [
      ...this.statics,
      ...robots.map((r) => ({ depth: r.depth, draw: (gg) => this.drawRobot(gg, r, time) })),
    ];
    drawables.sort((a, b) => a.depth - b.depth);
    for (const d of drawables) d.draw(g);

    this.particles = this.particles.filter((p) => (p.life -= dt) > 0);
    for (const p of this.particles) {
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.vy += 90 * dt;
      g.globalAlpha = Math.min(1, (p.life / p.max) * 1.5);
      g.fillStyle = p.color;
      g.fillRect(Math.round(p.x), Math.round(p.y), 1, 1);
    }
    g.globalAlpha = 1;

    this.texts = this.texts.filter((t) => (t.life -= dt) > 0);
    for (const t of this.texts) {
      const rise = (1 - t.life / t.max) * 12;
      const x = Math.round(t.x - textWidth(t.text) / 2);
      drawText(g, t.text, x, Math.round(t.y - rise), t.color, "#101216");
    }
  }

  drawRobot(g, r, time) {
    const { cx, by, id } = r;
    const color = ROBOT_COLORS[id % ROBOT_COLORS.length];
    const outline = "#121418";

    // sombra
    g.fillStyle = "rgba(0,0,0,0.4)";
    g.fillRect(cx - 5, by - 1, 10, 1);
    g.fillRect(cx - 7, by, 14, 1);
    g.fillRect(cx - 5, by + 1, 10, 1);

    // seleção: losango tracejado no chão, na cor do robô
    if (this.selected === id) {
      const on = Math.floor(time * 4) % 2 === 0;
      for (let i = -10; i <= 10; i++) {
        if ((i + (on ? 0 : 1)) % 3 === 0) continue;
        const dy = Math.round((10 - Math.abs(i)) / 2);
        g.fillStyle = color;
        g.fillRect(cx + i, by - dy, 1, 1);
        g.fillRect(cx + i, by + dy, 1, 1);
      }
    }

    // esteira
    g.fillStyle = outline;
    g.fillRect(cx - 7, by - 4, 14, 4);
    g.fillStyle = "#3b3f47";
    for (let i = 0; i < 12; i += 3) g.fillRect(cx - 6 + ((i + r.tread) % 12), by - 2, 1, 1);

    // corpo: lado esquerdo claro, direito escuro (luz vinda da esquerda)
    g.fillStyle = outline;
    g.fillRect(cx - 7, by - 13, 14, 10);
    g.fillStyle = color;
    g.fillRect(cx - 6, by - 12, 7, 8);
    g.fillStyle = shade(color, 0.72);
    g.fillRect(cx + 1, by - 12, 5, 8);
    g.fillStyle = shade(color, 1.18);
    g.fillRect(cx - 6, by - 12, 7, 1);
    drawText(g, String(id), cx - 4, by - 10, outline);

    // cabeça
    g.fillStyle = outline;
    g.fillRect(cx - 5, by - 19, 10, 7);
    g.fillStyle = "#2c3038";
    g.fillRect(cx - 4, by - 18, 8, 5);
    const eye = Math.floor(time * 0.7 + id * 0.37) % 6 === 0 && (time * 10) % 10 < 1.5 ? "#2c3038" : "#7ff0ff";
    if (r.facing === "south") {
      g.fillStyle = eye;
      g.fillRect(cx - 3, by - 16, 2, 2);
      g.fillRect(cx, by - 16, 2, 2);
    } else if (r.facing === "east") {
      g.fillStyle = eye;
      g.fillRect(cx - 1, by - 16, 2, 2);
      g.fillRect(cx + 2, by - 16, 2, 2);
    } else {
      g.fillStyle = "#40454f";
      g.fillRect(cx - 3, by - 17, 6, 1);
      g.fillRect(cx - 3, by - 15, 6, 1);
    }

    // antena com LED piscando
    g.fillStyle = outline;
    g.fillRect(cx, by - 22, 1, 3);
    g.fillStyle = (time * 2 + id * 0.5) % 1 < 0.5 ? "#ff5a4e" : "#5a2420";
    g.fillRect(cx, by - 23, 1, 1);

    if (r.holding) {
      prism(g, cx - 4, by - 29, 8, 4, itemPalette(r.holding));
      drawItemTag(g, cx - 4, by - 40, r.holding);
      if (r.load > 1) drawText(g, `x${r.load}`, cx + 6, by - 38, "#f5cf55", outline);
    }

    // seleção: seta quicando acima do robô
    if (this.selected === id) {
      const top = by - (r.holding ? 46 : 30) - Math.round(Math.abs(Math.sin(time * 4)) * 3);
      for (let row = 0; row < 4; row++) {
        g.fillStyle = outline;
        g.fillRect(cx - 4 + row - 1, top + row, 9 - row * 2 + 2, 1);
        g.fillStyle = color;
        g.fillRect(cx - 4 + row, top + row, 9 - row * 2, 1);
      }
    }
  }

  outlineTile(x, y) {
    const [sx, sy] = this.iso(x, y);
    const g = this.g;
    g.fillStyle = "rgba(255,255,255,0.7)";
    diamondRows(TW).forEach(([x0, len], row) => {
      g.fillRect(sx - HW + x0, sy + row, 2, 1);
      g.fillRect(sx - HW + x0 + len - 2, sy + row, 2, 1);
    });
  }

  blit(dt) {
    const ctx = this.ctx;
    ctx.imageSmoothingEnabled = false;
    ctx.clearRect(0, 0, this.canvas.width, this.canvas.height);
    let ox = 0, oy = 0;
    if (this.shake > 0) {
      this.shake -= dt;
      ox = Math.round((Math.random() * 2 - 1) * 1.5) * this.scale;
      oy = Math.round((Math.random() * 2 - 1) * 1) * this.scale;
    }
    ctx.drawImage(this.low, 0, 0, this.W, this.H, ox, oy, this.W * this.scale, this.H * this.scale);
  }

  /** Maior fator inteiro que cabe no espaço disponível; galpões gerados grandes encolhem para caber. */
  resize() {
    if (!this.canvas || !this.level) return;
    const box = this.canvas.parentElement;
    const dpr = window.devicePixelRatio || 1;
    const availW = box.clientWidth * dpr;
    const availH = box.clientHeight * dpr;
    const fit = Math.min(availW / this.W, availH / this.H);
    this.scale = fit >= 1 ? Math.floor(fit) : fit;
    this.canvas.width = Math.round(this.W * this.scale);
    this.canvas.height = Math.round(this.H * this.scale);
    this.canvas.style.width = `${(this.W * this.scale) / dpr}px`;
    this.canvas.style.height = `${(this.H * this.scale) / dpr}px`;
  }

  /** Converte a posição do mouse em coordenada do grid (inverso da projeção isométrica). */
  tileAt(clientX, clientY) {
    const rect = this.canvas.getBoundingClientRect();
    const lx = ((clientX - rect.left) / rect.width) * this.W;
    const ly = ((clientY - rect.top) / rect.height) * this.H;
    const a = (lx - this.originX) / HW;
    const b = (ly - this.originY - HH) / HH;
    const x = Math.round((a + b) / 2);
    const y = Math.round((b - a) / 2);
    const { width, height } = this.level;
    return x >= 0 && y >= 0 && x < width && y < height ? { x, y } : null;
  }

  robotAt(x, y, playhead) {
    if (!this.frames) return this.level.robots.findIndex((r) => r.x === x && r.y === y);
    const f = this.frames[Math.min(Math.round(playhead), this.frames.length - 1)];
    return f.robots.findIndex((r) => r.x === x && r.y === y);
  }

  /** Miniatura estática da fase (tela de seleção). */
  static thumbnail(level) {
    const scene = new Scene(null);
    scene.setLevel(level);
    scene.draw(0.3, 0);
    return scene.low;
  }

  /** Reaplica as cores de itens desta cena (após outra cena ter montado outra fase). */
  activate() {
    if (this.level) assignItemColors(this.level.shelves.map((s) => s.item));
  }
}

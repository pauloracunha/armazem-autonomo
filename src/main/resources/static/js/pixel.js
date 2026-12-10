// Primitivas de pixel art: tudo é desenhado com fillRect em coordenadas inteiras,
// sem anti-aliasing, num canvas de baixa resolução que depois é ampliado por fator inteiro.

export function makeCanvas(w, h) {
  const canvas = document.createElement("canvas");
  canvas.width = w;
  canvas.height = h;
  const g = canvas.getContext("2d");
  g.imageSmoothingEnabled = false;
  return [canvas, g];
}

/** Linhas de um losango isométrico 2:1 de largura w (par): [x inicial, comprimento] por linha. */
export function diamondRows(w) {
  const h = w / 2;
  const rows = [];
  for (let y = 0; y < h; y++) {
    const half = y < h / 2 ? 2 * (y + 1) : 2 * (h - y);
    rows.push([w / 2 - half, half * 2]);
  }
  return rows;
}

export function fillDiamond(g, ox, oy, w, color) {
  g.fillStyle = color;
  diamondRows(w).forEach(([x, len], y) => g.fillRect(ox + x, oy + y, len, 1));
}

/** Linha mais baixa do losango na coluna i (onde começam as faces laterais do bloco). */
export function bottomY(w, i) {
  const h = w / 2;
  const j = i < w / 2 ? i : w - 1 - i;
  return Math.floor(h - (w / 2 - j) / 2);
}

/**
 * Bloco isométrico: topo + face esquerda + face direita.
 * (ox, oy) = canto superior esquerdo do losango do topo. Altura total = w/2 + height + 1.
 */
export function prism(g, ox, oy, w, height, c) {
  for (let i = 0; i < w; i++) {
    const by = bottomY(w, i);
    const left = i < w / 2;
    g.fillStyle = left ? c.left : c.right;
    g.fillRect(ox + i, oy + by + 1, 1, height);
    if (c.edge) {
      g.fillStyle = c.edge;
      g.fillRect(ox + i, oy + by + height, 1, 1);
    }
  }
  if (c.ridge && height > 1) {
    g.fillStyle = c.ridge;
    g.fillRect(ox + w / 2 - 1, oy + w / 2, 1, height);
  }
  fillDiamond(g, ox, oy, w, c.top);
  if (c.rim) {
    g.fillStyle = c.rim;
    diamondRows(w).slice(0, w / 4).forEach(([x], y) => {
      g.fillRect(ox + x, oy + y, 2, 1);
    });
  }
}

/** Itera os pixels de um losango (para efeitos por pixel como iluminação). */
export function forEachDiamondPixel(w, fn) {
  diamondRows(w).forEach(([x0, len], y) => {
    for (let x = x0; x < x0 + len; x++) fn(x, y);
  });
}

// Matriz de Bayer 4x4 para dithering ordenado.
const BAYER = [
  [0, 8, 2, 10],
  [12, 4, 14, 6],
  [3, 11, 1, 9],
  [15, 7, 13, 5],
];
export function bayer(x, y) {
  return (BAYER[y & 3][x & 3] + 0.5) / 16;
}

/** Gerador pseudoaleatório com semente: o mesmo mapa sempre gera o mesmo piso. */
export function seeded(seed) {
  let s = seed >>> 0 || 1;
  return () => {
    s ^= s << 13;
    s ^= s >>> 17;
    s ^= s << 5;
    return (s >>> 0) / 4294967296;
  };
}

export function hashString(text) {
  let h = 2166136261;
  for (const c of text) h = Math.imul(h ^ c.charCodeAt(0), 16777619);
  return h >>> 0;
}

// Cada item da fase recebe um par (cor, símbolo) distinto: quem não distingue cores
// identifica o item pela forma. Matizes bem separados e silhuetas diferentes entre si.
const ITEM_HUES = [205, 130, 285, 12, 330, 175, 42, 95];
const ITEM_SYMBOLS = [
  { name: "círculo", bits: "0011100011111011111111111111111111101111100011100" },
  { name: "quadrado", bits: "1111111111111111000111100011110001111111111111111" },
  { name: "triângulo", bits: "0001000001110000111000111110011111011111111111111" },
  { name: "losango", bits: "0001000001110001111101111111011111000111000001000" },
  { name: "cruz", bits: "0011100001110011111111111111111111100111000011100" },
  { name: "xis", bits: "1100011111011101111100011100011111011101111100011" },
  { name: "coração", bits: "0110110111111111111111111111011111000111000001000" },
  { name: "listras", bits: "1111111111111100000001111111111111100000001111111" },
];
const assigned = new Map();

/** Define cor e símbolo dos itens da fase atual: ordem alfabética, determinística. */
export function assignItemColors(items) {
  assigned.clear();
  [...new Set(items)].sort().forEach((item, i) => assigned.set(item, i % ITEM_HUES.length));
}

function itemIndex(item) {
  return assigned.get(item) ?? hashString(item) % ITEM_HUES.length;
}

/** Cor do item (mesma no canvas e na interface): topo, esquerda, direita. */
export function itemPalette(item) {
  const hue = ITEM_HUES[itemIndex(item)];
  return {
    top: `hsl(${hue} 70% 64%)`,
    left: `hsl(${hue} 55% 48%)`,
    right: `hsl(${hue} 55% 36%)`,
    edge: `hsl(${hue} 50% 24%)`,
    css: `hsl(${hue} 70% 64%)`,
  };
}

export function itemSymbol(item) {
  return ITEM_SYMBOLS[itemIndex(item)];
}

/** Etiqueta 9x9: placa escura com o símbolo 7x7 na cor do item (forma + cor identificam o item). */
export function drawItemTag(g, x, y, item) {
  g.fillStyle = "#08090b";
  g.fillRect(x, y, 9, 9);
  g.fillStyle = "#23272e";
  g.fillRect(x + 1, y + 1, 7, 7);
  g.fillStyle = itemPalette(item).top;
  const bits = itemSymbol(item).bits;
  for (let i = 0; i < 49; i++) {
    if (bits[i] === "1") g.fillRect(x + 1 + (i % 7), y + 1 + Math.floor(i / 7), 1, 1);
  }
}

const iconCache = new Map();
/** A mesma etiqueta como imagem para a interface HTML (tickets, dicas, briefing). */
export function itemIconURL(item) {
  const key = `${item}|${itemIndex(item)}`;
  if (!iconCache.has(key)) {
    const [c, g] = makeCanvas(9, 9);
    drawItemTag(g, 0, 0, item);
    iconCache.set(key, c.toDataURL());
  }
  return iconCache.get(key);
}

// ---- fonte de pixel 3x5 (para números e sinais dentro do canvas) ----
const GLYPHS = {
  "0": "111101101101111", "1": "010110010010111", "2": "111001111100111", "3": "111001111001111",
  "4": "101101111001001", "5": "111100111001111", "6": "111100111101111", "7": "111001010010010",
  "8": "111101111101111", "9": "111101111001111", "+": "000010111010000", "$": "011110010011110", "!": "010010010000010",
  "?": "111001011000010", "x": "000101010101000", "-": "000000111000000",
  "y": "101101010010010",
};

export function drawText(g, text, x, y, color, shadow) {
  if (shadow) paintText(g, text, x, y + 1, shadow);
  paintText(g, text, x, y, color);
}

function paintText(g, text, x, y, color) {
  g.fillStyle = color;
  let cx = x;
  for (const ch of text) {
    const glyph = GLYPHS[ch];
    if (glyph) {
      for (let i = 0; i < 15; i++) {
        if (glyph[i] === "1") g.fillRect(cx + (i % 3), y + Math.floor(i / 3), 1, 1);
      }
    }
    cx += 4;
  }
}

export function textWidth(text) {
  return text.length * 4 - 1;
}

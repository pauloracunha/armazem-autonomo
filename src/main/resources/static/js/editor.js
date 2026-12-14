// Editor leve: textarea transparente por cima de um <pre> com destaque de sintaxe.

const KEYWORDS = new Set(["let", "fn", "return", "if", "then", "elif", "else", "end", "while", "do", "break", "and", "or", "not"]);
const LITERALS = new Set(["true", "false", "nil"]);
const ACTIONS = new Set(["move", "pick", "drop", "wait"]);
const SENSORS = new Set(["x", "y", "holding", "robot_id", "robot_count", "tick", "order_count", "order",
  "shelf_x", "shelf_y", "dock_x", "dock_y", "can_move", "print",
  "order_deadline", "order_value", "path_dir", "robot_x", "robot_y",
  "stock", "nearest_x", "nearest_y", "claim", "claimed", "cargo_count", "cargo", "cargo_cap",
  "repair", "broken", "order_qty"]);
const DIRECTIONS = new Set(["north", "south", "east", "west"]);

const TOKEN = /(\/\/.*$)|("[^"\n]*"?)|(\b\d+\b)|([A-Za-z_]\w*)|([^\sA-Za-z_\d"]+)|(\s+)/gm;

const escape = (s) => s.replace(/[&<>]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;" }[c]));

export function highlightLine(line) {
  let out = "";
  for (const m of line.matchAll(TOKEN)) {
    const [text, comment, string, number, word, op] = m;
    let cls = null;
    if (comment) cls = "com";
    else if (string) cls = "str";
    else if (number) cls = "num";
    else if (word) {
      if (KEYWORDS.has(word)) cls = "kw";
      else if (LITERALS.has(word)) cls = "lit";
      else if (ACTIONS.has(word)) cls = "act";
      else if (SENSORS.has(word)) cls = "sen";
      else if (DIRECTIONS.has(word)) cls = "dir";
    } else if (op) cls = "op";
    out += cls ? `<span class="${cls}">${escape(text)}</span>` : escape(text);
  }
  return out;
}

export class Editor {
  constructor({ textarea, highlight, gutter, onChange, onRun }) {
    this.textarea = textarea;
    this.highlight = highlight;
    this.gutter = gutter;
    this.errorLine = null;
    this.activeLine = null;

    textarea.addEventListener("input", () => {
      this.errorLine = null;
      this.refresh();
      onChange?.(textarea.value);
    });
    textarea.addEventListener("scroll", () => this.syncScroll());
    textarea.addEventListener("keydown", (e) => {
      if (e.key === "Tab") {
        e.preventDefault();
        this.insert("  ");
      } else if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) {
        e.preventDefault();
        onRun?.();
      } else if (e.key === "Enter") {
        // mantém a indentação da linha atual
        e.preventDefault();
        const { selectionStart: s, value } = textarea;
        const lineStart = value.lastIndexOf("\n", s - 1) + 1;
        const indent = value.slice(lineStart).match(/^ */)[0];
        const opens = /\b(do|then|else)\s*$|^\s*fn\b.*\)\s*$/.test(value.slice(lineStart, s));
        this.insert("\n" + indent + (opens ? "  " : ""));
      }
    });
  }

  get value() {
    return this.textarea.value;
  }

  set value(code) {
    this.textarea.value = code;
    this.errorLine = null;
    this.refresh();
    this.textarea.scrollTop = 0;
  }

  insert(text) {
    // execCommand preserva o histórico de desfazer (Ctrl+Z); o fallback não.
    this.textarea.focus();
    if (document.execCommand?.("insertText", false, text)) return;
    const { selectionStart: s, selectionEnd: e, value } = this.textarea;
    this.textarea.value = value.slice(0, s) + text + value.slice(e);
    this.textarea.selectionStart = this.textarea.selectionEnd = s + text.length;
    this.textarea.dispatchEvent(new Event("input"));
  }

  setError(line) {
    this.errorLine = line;
    this.refresh();
    if (line) this.scrollToLine(line);
  }

  scrollToLine(line) {
    const lineHeight = parseFloat(getComputedStyle(this.textarea).lineHeight);
    const target = (line - 1) * lineHeight - this.textarea.clientHeight / 3;
    this.textarea.scrollTop = Math.max(0, target);
  }

  refresh() {
    const lines = this.textarea.value.split("\n");
    this.highlight.innerHTML = lines.map((l, i) => {
      const cls = i + 1 === this.errorLine ? "ln err" : "ln";
      return `<span class="${cls}">${highlightLine(l) || " "}</span>`;
    }).join("\n") + "\n";
    this.gutter.innerHTML = lines.map((_, i) => (i + 1 === this.errorLine ? `<b>${i + 1}</b>` : String(i + 1))).join("\n");
    this.syncScroll();
  }

  syncScroll() {
    const { scrollTop, scrollLeft } = this.textarea;
    this.highlight.style.transform = `translate(${-scrollLeft}px, ${-scrollTop}px)`;
    this.gutter.style.transform = `translateY(${-scrollTop}px)`;
  }
}

package com.armazemautonomo.lang;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Máquina virtual de pilha que executa um {@link Program}.
 *
 * <p>A execução é retomável: ao chamar uma função de ação (ex.: {@code move}), a VM pausa e devolve
 * {@link Paused}. O simulador resolve a ação de todos os robôs no mesmo tick e chama {@link #resume(Object)}
 * com o resultado. Isso deixa a simulação determinística sem usar threads.
 *
 * <p>Valores: {@code Long} (número), {@code String} (texto), {@code Boolean}, {@link ScriptList} (lista)
 * e {@code null} (nil).
 *
 * <p>Memória: textos e listas têm tamanho máximo, e a VM confere de tempos em tempos quanto o robô guarda
 * (tudo que se alcança pelas variáveis e pela pilha), para um script não esgotar a memória do servidor.
 */
public final class Vm {

    /** Itens de uma lista. */
    public static final int MAX_LIST_SIZE = 10_000;
    /** Caracteres de um texto. */
    public static final int MAX_TEXT_LENGTH = 10_000;
    /** O que um robô pode guardar, em unidades: 1 por valor, mais 1 a cada 16 caracteres de texto. */
    public static final int MAX_MEMORY = 200_000;
    /** A cada tanto alocado, a VM mede o que o robô guarda de fato. */
    private static final int MEMORY_CHECK_EVERY = 50_000;
    private static final int MAX_REPR_LENGTH = 200;
    private static final int MAX_COMPARE_DEPTH = 64;

    /** Funções de lista, executadas pela própria VM (o jogo só as libera ou bloqueia). */
    public static final java.util.Set<String> BUILTINS = java.util.Set.of("len", "push", "pop", "remove");

    public sealed interface Status permits Paused, Halted { }

    /** Robô pediu uma ação que gasta tick. */
    public record Paused(String action, List<Object> args, int line) implements Status { }

    /** Programa terminou. */
    public record Halted() implements Status { }

    /** Implementado pelo jogo para responder às funções nativas que não gastam tick (sensores, print). */
    @FunctionalInterface
    public interface NativeHost {
        Object call(String name, List<Object> args, int line);
    }

    private static final Halted HALTED = new Halted();

    private final Program program;
    private final Map<String, NativeSpec> natives;
    private final NativeHost host;
    private final Map<String, Object> globals;
    private final int maxCallDepth;

    private final ArrayList<Object> stack = new ArrayList<>();
    private final ArrayList<CallFrame> frames = new ArrayList<>();
    private boolean awaitingResult;
    private boolean halted;
    private long totalOps;
    private int currentLine;
    /** Unidades alocadas desde a última medição de memória. */
    private long allocatedSinceCheck;

    public Vm(Program program, Map<String, NativeSpec> natives, NativeHost host,
              Map<String, Object> initialGlobals, int maxCallDepth) {
        this.program = program;
        this.natives = natives;
        this.host = host;
        this.globals = new HashMap<>(initialGlobals);
        this.maxCallDepth = maxCallDepth;
        frames.add(new CallFrame(program.main(), 0, null));
    }

    // ---- inspeção (depurador do replay) ----

    /** Função do usuário em execução agora; nulo no código principal. */
    public String currentFunction() {
        Program.Function fn = frames.getLast().function;
        return fn == null ? null : fn.name();
    }

    /** Variáveis globais (somente leitura). */
    public Map<String, Object> globals() {
        return java.util.Collections.unmodifiableMap(globals);
    }

    /** Variáveis locais da função em execução, por nome; vazio no código principal. */
    public Map<String, Object> locals() {
        CallFrame frame = frames.getLast();
        if (frame.function == null) {
            return Map.of();
        }
        Map<String, Object> locals = new java.util.LinkedHashMap<>();
        List<String> names = frame.function.localNames();
        for (int i = 0; i < names.size() && frame.base + i < stack.size(); i++) {
            locals.put(names.get(i), stack.get(frame.base + i));
        }
        return locals;
    }

    public long totalOps() {
        return totalOps;
    }

    public boolean isHalted() {
        return halted;
    }

    /** Entrega o resultado da ação pendente; a VM continua de onde parou na próxima chamada a {@link #run}. */
    public void resume(Object actionResult) {
        if (!awaitingResult) {
            throw new IllegalStateException("Nenhuma ação pendente");
        }
        awaitingResult = false;
        stack.add(actionResult);
    }

    /**
     * Executa até a próxima ação ou até o fim do programa.
     *
     * @param opBudget máximo de instruções antes de considerar loop infinito
     */
    public Status run(int opBudget) {
        if (halted) {
            return HALTED;
        }
        if (awaitingResult) {
            throw new IllegalStateException("Ação pendente sem resultado; chame resume() antes de run()");
        }
        int ops = 0;
        while (true) {
            CallFrame frame = frames.getLast();
            Instr instr = frame.chunk.at(frame.ip++);
            currentLine = instr.line();
            if (++ops > opBudget) {
                throw error(("O robô executou %d operações sem agir (move, pick, drop ou wait). "
                        + "Loop infinito?").formatted(opBudget));
            }
            totalOps++;

            switch (instr.op()) {
                case CONST -> push(frame.chunk.constant(instr.a()));
                case NIL -> push(null);
                case TRUE -> push(Boolean.TRUE);
                case FALSE -> push(Boolean.FALSE);
                case POP -> pop();

                case LOAD_LOCAL -> push(stack.get(frame.base + instr.a()));
                case STORE_LOCAL -> stack.set(frame.base + instr.a(), pop());
                case LOAD_GLOBAL -> {
                    String name = (String) frame.chunk.constant(instr.a());
                    if (!globals.containsKey(name)) {
                        throw error("Variável '" + name + "' não existe. Faltou declarar com 'let'?");
                    }
                    push(globals.get(name));
                }
                case STORE_GLOBAL -> {
                    String name = (String) frame.chunk.constant(instr.a());
                    if (!globals.containsKey(name)) {
                        throw error("Variável '" + name + "' não existe. Declare com 'let " + name + " = ...' antes.");
                    }
                    globals.put(name, pop());
                }
                case DEFINE_GLOBAL -> globals.put((String) frame.chunk.constant(instr.a()), pop());

                case ADD -> {
                    Object b = pop();
                    Object a = pop();
                    if (a instanceof String || b instanceof String) {
                        String sa = stringify(a);
                        String sb = stringify(b);
                        if ((long) sa.length() + sb.length() > MAX_TEXT_LENGTH) {
                            throw error("Texto grande demais (limite de " + MAX_TEXT_LENGTH + " caracteres).");
                        }
                        allocate(1 + (sa.length() + sb.length()) / 16);
                        push(sa + sb);
                    } else {
                        push(arithmetic(a, b, "+"));
                    }
                }
                case SUB -> binaryNumber("-");
                case MUL -> binaryNumber("*");
                case DIV -> binaryNumber("/");
                case MOD -> binaryNumber("%");
                case NEG -> push(Math.negateExact(number(pop(), "-")));

                case EQ -> {
                    Object b = pop();
                    push(valuesEqual(pop(), b, 0));
                }
                case NE -> {
                    Object b = pop();
                    push(!valuesEqual(pop(), b, 0));
                }
                case LT -> push(compare("<") < 0);
                case LE -> push(compare("<=") <= 0);
                case GT -> push(compare(">") > 0);
                case GE -> push(compare(">=") >= 0);
                case NOT -> push(!isTruthy(pop()));

                case JUMP -> frame.ip = instr.a();
                case JUMP_IF_FALSE -> {
                    if (!isTruthy(pop())) {
                        frame.ip = instr.a();
                    }
                }
                case JUMP_IF_FALSE_OR_POP -> {
                    if (!isTruthy(peek())) {
                        frame.ip = instr.a();
                    } else {
                        pop();
                    }
                }
                case JUMP_IF_TRUE_OR_POP -> {
                    if (isTruthy(peek())) {
                        frame.ip = instr.a();
                    } else {
                        pop();
                    }
                }

                case BUILD_LIST -> {
                    allocate(1 + instr.a());
                    push(new ScriptList(popArgs(instr.a())));
                }
                case INDEX -> {
                    Object index = pop();
                    ScriptList list = list(pop(), "[]");
                    push(list.items.get(indexIn(list, index, false)));
                }
                case SET_INDEX -> {
                    Object value = pop();
                    Object index = pop();
                    ScriptList list = list(pop(), "[]");
                    list.items.set(indexIn(list, index, false), value);
                }
                case FOR_LIST_PREP -> {
                    if (!(peek() instanceof ScriptList)) {
                        throw error("'for ... in' precisa de uma lista ou de um intervalo (0..n), mas recebeu "
                                + typeName(peek()) + ".");
                    }
                    push(0L);
                }
                case FOR_LIST_NEXT -> {
                    int top = stack.size() - 1;
                    ScriptList list = (ScriptList) stack.get(top - 1);
                    long i = (Long) stack.get(top);
                    if (i < list.size()) {
                        stack.set(top, i + 1);
                        push(list.get((int) i));
                    } else {
                        frame.ip = instr.a();
                    }
                }
                case FOR_RANGE_PREP -> {
                    int top = stack.size() - 1;
                    number(stack.get(top - 1), "..");
                    number(stack.get(top), "..");
                }
                case FOR_RANGE_NEXT -> {
                    int top = stack.size() - 1;
                    long i = (Long) stack.get(top - 1);
                    if (i < (Long) stack.get(top)) {
                        stack.set(top - 1, i + 1);
                        push(i);
                    } else {
                        frame.ip = instr.a();
                    }
                }

                case CALL -> {
                    String name = (String) frame.chunk.constant(instr.a());
                    int argc = instr.b();
                    Program.Function fn = program.functions().get(name);
                    if (fn != null) {
                        if (frames.size() >= maxCallDepth) {
                            throw error("Chamadas demais aninhadas (limite " + maxCallDepth + "). Recursão infinita?");
                        }
                        int base = stack.size() - argc;
                        for (int i = argc; i < fn.localCount(); i++) {
                            push(null);
                        }
                        frames.add(new CallFrame(fn.chunk(), base, fn));
                    } else {
                        NativeSpec spec = natives.get(name);
                        if (spec == null) {
                            throw error("Função desconhecida: '" + name + "'.");
                        }
                        List<Object> args = popArgs(argc);
                        if (spec.action()) {
                            awaitingResult = true;
                            return new Paused(name, args, instr.line());
                        }
                        if (BUILTINS.contains(name)) {
                            push(builtin(name, args));
                        } else {
                            Object result = host.call(name, args, instr.line());
                            if (result instanceof ScriptList list) {
                                allocate(1 + list.size());
                            }
                            push(result);
                        }
                    }
                }
                case RETURN -> {
                    Object result = pop();
                    CallFrame finished = frames.removeLast();
                    stack.subList(finished.base, stack.size()).clear();
                    push(result);
                }
                case HALT -> {
                    halted = true;
                    return HALTED;
                }
            }
        }
    }

    // ---- listas ----

    private Object builtin(String name, List<Object> args) {
        return switch (name) {
            case "len" -> {
                Object value = args.getFirst();
                if (value instanceof String s) {
                    yield (long) s.length();
                }
                yield (long) list(value, name).size();
            }
            case "push" -> {
                ScriptList list = list(args.get(0), name);
                if (list.size() >= MAX_LIST_SIZE) {
                    throw error("Lista grande demais (limite de " + MAX_LIST_SIZE + " itens).");
                }
                allocate(1);
                list.items.add(args.get(1));
                yield null;
            }
            case "pop" -> {
                ScriptList list = list(args.getFirst(), name);
                yield list.size() == 0 ? null : list.items.removeLast();
            }
            case "remove" -> {
                ScriptList list = list(args.get(0), name);
                yield list.items.remove(indexIn(list, args.get(1), true));
            }
            default -> throw new IllegalStateException("Função de lista sem implementação: " + name);
        };
    }

    private ScriptList list(Object value, String op) {
        if (value instanceof ScriptList list) {
            return list;
        }
        String where = op.equals("[]") ? "O índice [ ]" : "'" + op + "'";
        throw error("%s precisa de uma lista, mas recebeu %s.".formatted(where, typeName(value)));
    }

    private int indexIn(ScriptList list, Object index, boolean removing) {
        if (!(index instanceof Long i)) {
            throw error("O índice da lista precisa ser número, mas é " + typeName(index) + ".");
        }
        if (i < 0 || i >= list.size()) {
            throw error(list.size() == 0
                    ? "A lista está vazia: não existe o item " + i + "."
                    : "Índice %d fora da lista: ela tem %d itens (de 0 a %d)%s."
                            .formatted(i, list.size(), list.size() - 1, removing ? "" : ". Para crescer use push"));
        }
        return i.intValue();
    }

    /** Conta o que foi alocado e, de tempos em tempos, mede o que o robô guarda de fato. */
    private void allocate(long units) {
        allocatedSinceCheck += units;
        if (allocatedSinceCheck < MEMORY_CHECK_EVERY) {
            return;
        }
        long live = liveMemory();
        if (live > MAX_MEMORY) {
            throw error("Memória cheia: o robô guarda listas e textos demais (limite de %d itens)."
                    .formatted(MAX_MEMORY));
        }
        allocatedSinceCheck = 0;
    }

    /** Tudo que se alcança a partir das variáveis e da pilha (cada lista contada uma vez). */
    long liveMemory() {
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        java.util.ArrayDeque<Object> pending = new java.util.ArrayDeque<>();
        long total = 0;
        for (Object v : globals.values()) {
            if (v != null) pending.push(v);
        }
        for (Object v : stack) {
            if (v != null) pending.push(v);
        }
        while (!pending.isEmpty() && total <= MAX_MEMORY) {
            Object v = pending.pop();
            if (v instanceof ScriptList list) {
                if (!seen.add(list)) {
                    continue;
                }
                total += 1 + list.size();
                for (Object item : list.items) {
                    if (item instanceof ScriptList || item instanceof String) {
                        pending.push(item);
                    }
                }
            } else if (v instanceof String s) {
                total += 1 + s.length() / 16;
            } else {
                total++;
            }
        }
        return total;
    }

    private boolean valuesEqual(Object a, Object b, int depth) {
        if (a == b) {
            return true;
        }
        if (a instanceof ScriptList x && b instanceof ScriptList y) {
            if (depth > MAX_COMPARE_DEPTH) {
                throw error("Listas aninhadas demais para comparar com ==.");
            }
            if (x.size() != y.size()) {
                return false;
            }
            for (int i = 0; i < x.size(); i++) {
                if (!valuesEqual(x.get(i), y.get(i), depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        return Objects.equals(a, b);
    }

    // ---- operações ----

    private void binaryNumber(String op) {
        Object b = pop();
        Object a = pop();
        push(arithmetic(a, b, op));
    }

    private long arithmetic(Object a, Object b, String op) {
        long x = number(a, op);
        long y = number(b, op);
        try {
            return switch (op) {
                case "+" -> Math.addExact(x, y);
                case "-" -> Math.subtractExact(x, y);
                case "*" -> Math.multiplyExact(x, y);
                case "/" -> {
                    if (y == 0) {
                        throw error("Divisão por zero.");
                    }
                    yield x / y;
                }
                case "%" -> {
                    if (y == 0) {
                        throw error("Resto de divisão por zero.");
                    }
                    yield Math.floorMod(x, y);
                }
                default -> throw new IllegalStateException(op);
            };
        } catch (ArithmeticException e) {
            throw error("Número grande demais (estouro) em '" + op + "'.");
        }
    }

    private int compare(String op) {
        Object b = pop();
        Object a = pop();
        if (a instanceof Long x && b instanceof Long y) {
            return Long.compare(x, y);
        }
        if (a instanceof String x && b instanceof String y) {
            return x.compareTo(y);
        }
        throw error("Não dá para comparar %s %s %s.".formatted(typeName(a), op, typeName(b)));
    }

    private long number(Object value, String op) {
        if (value instanceof Long n) {
            return n;
        }
        throw error("Operador '%s' precisa de número, mas recebeu %s.".formatted(op, typeName(value)));
    }

    private List<Object> popArgs(int argc) {
        List<Object> view = stack.subList(stack.size() - argc, stack.size());
        List<Object> args = new ArrayList<>(view);
        view.clear();
        return args;
    }

    private void push(Object value) {
        stack.add(value);
    }

    private Object pop() {
        return stack.removeLast();
    }

    private Object peek() {
        return stack.getLast();
    }

    private ScriptRuntimeException error(String message) {
        return new ScriptRuntimeException(message, currentLine);
    }

    public static boolean isTruthy(Object value) {
        return value != null && !Boolean.FALSE.equals(value);
    }

    /** Valor como aparece no código: textos entre aspas. Listas longas são cortadas com "…". */
    public static String repr(Object value) {
        StringBuilder sb = new StringBuilder();
        appendRepr(sb, value, 0);
        return sb.toString();
    }

    private static void appendRepr(StringBuilder sb, Object value, int depth) {
        if (sb.length() > MAX_REPR_LENGTH) {
            return;
        }
        switch (value) {
            case String s -> {
                sb.append('"').append(s, 0, Math.min(s.length(), MAX_REPR_LENGTH))
                        .append(s.length() > MAX_REPR_LENGTH ? "…\"" : "\"");
            }
            case ScriptList list -> {
                if (depth > 8) {
                    sb.append("[…]");
                    return;
                }
                sb.append('[');
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    if (sb.length() > MAX_REPR_LENGTH) {
                        sb.append('…');
                        break;
                    }
                    appendRepr(sb, list.get(i), depth + 1);
                }
                sb.append(']');
            }
            case null -> sb.append("nil");
            default -> sb.append(value);
        }
    }

    public static String stringify(Object value) {
        if (value instanceof ScriptList) {
            return repr(value);
        }
        return value == null ? "nil" : value.toString();
    }

    public static String typeName(Object value) {
        return switch (value) {
            case null -> "nil";
            case Long ignored -> "número";
            case String ignored -> "texto";
            case Boolean ignored -> "booleano";
            case ScriptList ignored -> "lista";
            default -> value.getClass().getSimpleName();
        };
    }

    private static final class CallFrame {
        final Chunk chunk;
        final int base;
        /** Função do usuário deste quadro; nulo no código principal. */
        final Program.Function function;
        int ip;

        CallFrame(Chunk chunk, int base, Program.Function function) {
            this.chunk = chunk;
            this.base = base;
            this.function = function;
        }
    }
}

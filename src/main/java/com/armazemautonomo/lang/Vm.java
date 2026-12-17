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
 * <p>Valores: {@code Long} (número), {@code String} (texto), {@code Boolean} e {@code null} (nil).
 */
public final class Vm {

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
                throw error(("O robô executou mais de %d operações sem agir (move, pick, drop ou wait). "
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
                        push(stringify(a) + stringify(b));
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
                    push(Objects.equals(pop(), b));
                }
                case NE -> {
                    Object b = pop();
                    push(!Objects.equals(pop(), b));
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
                        push(host.call(name, args, instr.line()));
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

    /** Valor como aparece no código: textos entre aspas. */
    public static String repr(Object value) {
        return value instanceof String s ? '"' + s + '"' : stringify(value);
    }

    public static String stringify(Object value) {
        return value == null ? "nil" : value.toString();
    }

    public static String typeName(Object value) {
        return switch (value) {
            case null -> "nil";
            case Long ignored -> "número";
            case String ignored -> "texto";
            case Boolean ignored -> "booleano";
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

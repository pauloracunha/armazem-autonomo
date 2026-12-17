package com.armazemautonomo.lang;

import com.armazemautonomo.lang.Ast.Expr;
import com.armazemautonomo.lang.Ast.Stmt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compila a AST para bytecode da {@link Vm}.
 *
 * <p>Regras de escopo: {@code let} no nível principal cria variável global; dentro de função cria
 * variável local (visível na função inteira). Nomes não locais são procurados nas globais em tempo de execução.
 */
public final class Compiler {

    private final Map<String, NativeSpec> natives;
    private final Map<String, Ast.FnDecl> declarations = new LinkedHashMap<>();

    private Compiler(Map<String, NativeSpec> natives) {
        this.natives = natives;
    }

    public static Program compile(String source, Map<String, NativeSpec> natives) {
        return compile(source, natives, Vocabulary.ALL);
    }

    /** Compila recusando palavras que o jogador ainda não aprendeu. */
    public static Program compile(String source, Map<String, NativeSpec> natives, Vocabulary vocabulary) {
        List<Token> tokens = new Lexer(source).tokenize();
        Vocabulary.check(tokens, vocabulary);
        List<Stmt> statements = new Parser(tokens).parseProgram();
        return new Compiler(natives).compileProgram(statements, tokens.size() - 1);
    }

    private Program compileProgram(List<Stmt> statements, int tokenCount) {
        for (Stmt stmt : statements) {
            if (stmt instanceof Ast.FnDecl fn) {
                if (natives.containsKey(fn.name())) {
                    throw new CompileException("'" + fn.name() + "' já é uma função do robô; escolha outro nome.", fn.line(), 1);
                }
                if (declarations.putIfAbsent(fn.name(), fn) != null) {
                    throw new CompileException("Função '" + fn.name() + "' declarada duas vezes.", fn.line(), 1);
                }
            }
        }

        FunctionContext main = new FunctionContext(null);
        for (Stmt stmt : statements) {
            if (!(stmt instanceof Ast.FnDecl)) {
                statement(main, stmt);
            }
        }
        main.chunk.emit(OpCode.HALT, 0, 0, lastLine(statements));

        Map<String, Program.Function> functions = new HashMap<>();
        for (Ast.FnDecl fn : declarations.values()) {
            functions.put(fn.name(), function(fn));
        }
        return new Program(main.chunk, Map.copyOf(functions), tokenCount);
    }

    private Program.Function function(Ast.FnDecl fn) {
        FunctionContext ctx = new FunctionContext(new HashMap<>());
        for (String param : fn.params()) {
            ctx.locals.put(param, ctx.locals.size());
        }
        for (Stmt stmt : fn.body()) {
            statement(ctx, stmt);
        }
        int line = fn.body().isEmpty() ? fn.line() : lastLine(fn.body());
        ctx.chunk.emit(OpCode.NIL, 0, 0, line);
        ctx.chunk.emit(OpCode.RETURN, 0, 0, line);
        String[] names = new String[ctx.locals.size()];
        ctx.locals.forEach((name, slot) -> names[slot] = name);
        return new Program.Function(fn.name(), fn.params().size(), ctx.locals.size(), ctx.chunk, List.of(names));
    }

    // ---- comandos ----

    private void statement(FunctionContext ctx, Stmt stmt) {
        Chunk chunk = ctx.chunk;
        switch (stmt) {
            case Ast.Let let -> {
                expression(ctx, let.value());
                if (ctx.isMain()) {
                    chunk.emit(OpCode.DEFINE_GLOBAL, chunk.addConstant(let.name()), 0, let.line());
                } else {
                    if (ctx.locals.containsKey(let.name())) {
                        throw new CompileException("Variável '" + let.name() + "' já declarada nesta função.", let.line(), 1);
                    }
                    int slot = ctx.locals.size();
                    ctx.locals.put(let.name(), slot);
                    chunk.emit(OpCode.STORE_LOCAL, slot, 0, let.line());
                }
            }
            case Ast.Assign assign -> {
                expression(ctx, assign.value());
                Integer slot = ctx.local(assign.name());
                if (slot != null) {
                    chunk.emit(OpCode.STORE_LOCAL, slot, 0, assign.line());
                } else {
                    chunk.emit(OpCode.STORE_GLOBAL, chunk.addConstant(assign.name()), 0, assign.line());
                }
            }
            case Ast.SetIndex set -> {
                expression(ctx, set.target());
                expression(ctx, set.index());
                expression(ctx, set.value());
                chunk.emit(OpCode.SET_INDEX, 0, 0, set.line());
            }
            case Ast.For loop -> {
                expression(ctx, loop.iterable());
                boolean range = loop.rangeEnd() != null;
                if (range) {
                    expression(ctx, loop.rangeEnd());
                    chunk.emit(OpCode.FOR_RANGE_PREP, 0, 0, loop.line());
                } else {
                    chunk.emit(OpCode.FOR_LIST_PREP, 0, 0, loop.line());
                }
                int start = chunk.size();
                int next = chunk.emit(range ? OpCode.FOR_RANGE_NEXT : OpCode.FOR_LIST_NEXT, -1, 0, loop.line());
                if (ctx.isMain()) {
                    chunk.emit(OpCode.DEFINE_GLOBAL, chunk.addConstant(loop.name()), 0, loop.line());
                } else {
                    Integer slot = ctx.local(loop.name());
                    if (slot == null) {
                        slot = ctx.locals.size();
                        ctx.locals.put(loop.name(), slot);
                    }
                    chunk.emit(OpCode.STORE_LOCAL, slot, 0, loop.line());
                }
                ctx.breaks.push(new ArrayList<>());
                block(ctx, loop.body());
                chunk.emit(OpCode.JUMP, start, 0, loop.line());
                // fim do laço (esgotou ou break): tira da pilha o estado do for
                chunk.patchJump(next, chunk.size());
                ctx.breaks.pop().forEach(jump -> chunk.patchJump(jump, chunk.size()));
                chunk.emit(OpCode.POP, 0, 0, loop.line());
                chunk.emit(OpCode.POP, 0, 0, loop.line());
            }
            case Ast.ExprStmt exprStmt -> {
                expression(ctx, exprStmt.expr());
                chunk.emit(OpCode.POP, 0, 0, exprStmt.line());
            }
            case Ast.If ifStmt -> {
                List<Integer> exits = new ArrayList<>();
                for (Ast.Branch branch : ifStmt.branches()) {
                    expression(ctx, branch.condition());
                    int skip = chunk.emit(OpCode.JUMP_IF_FALSE, -1, 0, branch.condition().line());
                    block(ctx, branch.body());
                    exits.add(chunk.emit(OpCode.JUMP, -1, 0, ifStmt.line()));
                    chunk.patchJump(skip, chunk.size());
                }
                block(ctx, ifStmt.elseBody());
                exits.forEach(exit -> chunk.patchJump(exit, chunk.size()));
            }
            case Ast.While loop -> {
                int start = chunk.size();
                expression(ctx, loop.condition());
                int exit = chunk.emit(OpCode.JUMP_IF_FALSE, -1, 0, loop.line());
                ctx.breaks.push(new ArrayList<>());
                block(ctx, loop.body());
                chunk.emit(OpCode.JUMP, start, 0, loop.line());
                chunk.patchJump(exit, chunk.size());
                ctx.breaks.pop().forEach(jump -> chunk.patchJump(jump, chunk.size()));
            }
            case Ast.Break brk -> {
                if (ctx.breaks.isEmpty()) {
                    throw new CompileException("'break' fora de um 'while' ou 'for'.", brk.line(), 1);
                }
                ctx.breaks.peek().add(chunk.emit(OpCode.JUMP, -1, 0, brk.line()));
            }
            case Ast.Return ret -> {
                if (ret.value() == null) {
                    chunk.emit(OpCode.NIL, 0, 0, ret.line());
                } else {
                    expression(ctx, ret.value());
                }
                chunk.emit(OpCode.RETURN, 0, 0, ret.line());
            }
            case Ast.FnDecl fn -> throw new CompileException(
                    "Funções devem ser declaradas no nível principal, fora de 'if', 'while' e 'for'.", fn.line(), 1);
        }
    }

    private void block(FunctionContext ctx, List<Stmt> body) {
        for (Stmt stmt : body) {
            statement(ctx, stmt);
        }
    }

    // ---- expressões ----

    private void expression(FunctionContext ctx, Expr expr) {
        Chunk chunk = ctx.chunk;
        switch (expr) {
            case Ast.Literal(Object value, int line) -> {
                if (value == null) {
                    chunk.emit(OpCode.NIL, 0, 0, line);
                } else if (value instanceof Boolean b) {
                    chunk.emit(b ? OpCode.TRUE : OpCode.FALSE, 0, 0, line);
                } else {
                    chunk.emit(OpCode.CONST, chunk.addConstant(value), 0, line);
                }
            }
            case Ast.Var(String name, int line) -> {
                Integer slot = ctx.local(name);
                if (slot != null) {
                    chunk.emit(OpCode.LOAD_LOCAL, slot, 0, line);
                } else {
                    chunk.emit(OpCode.LOAD_GLOBAL, chunk.addConstant(name), 0, line);
                }
            }
            case Ast.Unary(TokenType op, Expr operand, int line) -> {
                expression(ctx, operand);
                chunk.emit(op == TokenType.MINUS ? OpCode.NEG : OpCode.NOT, 0, 0, line);
            }
            case Ast.Binary(TokenType op, Expr left, Expr right, int line) -> {
                expression(ctx, left);
                expression(ctx, right);
                chunk.emit(binaryOp(op), 0, 0, line);
            }
            case Ast.Logical(TokenType op, Expr left, Expr right, int line) -> {
                expression(ctx, left);
                OpCode jump = op == TokenType.AND ? OpCode.JUMP_IF_FALSE_OR_POP : OpCode.JUMP_IF_TRUE_OR_POP;
                int shortCircuit = chunk.emit(jump, -1, 0, line);
                expression(ctx, right);
                chunk.patchJump(shortCircuit, chunk.size());
            }
            case Ast.ListLiteral list -> {
                for (Expr item : list.items()) {
                    expression(ctx, item);
                }
                chunk.emit(OpCode.BUILD_LIST, list.items().size(), 0, list.line());
            }
            case Ast.Index index -> {
                expression(ctx, index.target());
                expression(ctx, index.index());
                chunk.emit(OpCode.INDEX, 0, 0, index.line());
            }
            case Ast.Call call -> {
                checkCall(call);
                for (Expr arg : call.args()) {
                    expression(ctx, arg);
                }
                chunk.emit(OpCode.CALL, chunk.addConstant(call.callee()), call.args().size(), call.line());
            }
        }
    }

    private void checkCall(Ast.Call call) {
        int expected;
        Ast.FnDecl user = declarations.get(call.callee());
        NativeSpec nativeSpec = natives.get(call.callee());
        if (user != null) {
            expected = user.params().size();
        } else if (nativeSpec != null) {
            if (nativeSpec.lockedMessage() != null) {
                throw new CompileException(nativeSpec.lockedMessage(), call.line(), call.column());
            }
            expected = nativeSpec.arity();
        } else {
            throw new CompileException("Função desconhecida: '" + call.callee() + "'.", call.line(), call.column());
        }
        if (call.args().size() != expected) {
            throw new CompileException("'%s' espera %d argumento(s), mas recebeu %d."
                    .formatted(call.callee(), expected, call.args().size()), call.line(), call.column());
        }
    }

    private static OpCode binaryOp(TokenType type) {
        return switch (type) {
            case PLUS -> OpCode.ADD;
            case MINUS -> OpCode.SUB;
            case STAR -> OpCode.MUL;
            case SLASH -> OpCode.DIV;
            case PERCENT -> OpCode.MOD;
            case EQ_EQ -> OpCode.EQ;
            case BANG_EQ -> OpCode.NE;
            case LT -> OpCode.LT;
            case LE -> OpCode.LE;
            case GT -> OpCode.GT;
            case GE -> OpCode.GE;
            default -> throw new IllegalStateException("Operador binário inesperado: " + type);
        };
    }

    private static int lastLine(List<Stmt> statements) {
        return statements.isEmpty() ? 1 : statements.getLast().line();
    }

    private static final class FunctionContext {
        final Chunk chunk = new Chunk();
        /** {@code null} no programa principal. */
        final Map<String, Integer> locals;
        final Deque<List<Integer>> breaks = new ArrayDeque<>();

        FunctionContext(Map<String, Integer> locals) {
            this.locals = locals;
        }

        boolean isMain() {
            return locals == null;
        }

        Integer local(String name) {
            return locals == null ? null : locals.get(name);
        }
    }
}

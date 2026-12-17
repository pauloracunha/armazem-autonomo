package com.armazemautonomo.lang;

import java.util.List;

/**
 * Árvore sintática da linguagem dos robôs.
 */
public final class Ast {

    private Ast() {
    }

    public sealed interface Stmt permits Let, Assign, SetIndex, ExprStmt, If, While, For, Return, Break, FnDecl {
        int line();
    }

    public record Let(String name, Expr value, int line) implements Stmt { }

    public record Assign(String name, Expr value, int line) implements Stmt { }

    /** {@code target[index] = value}. */
    public record SetIndex(Expr target, Expr index, Expr value, int line) implements Stmt { }

    public record ExprStmt(Expr expr, int line) implements Stmt { }

    public record Branch(Expr condition, List<Stmt> body) { }

    public record If(List<Branch> branches, List<Stmt> elseBody, int line) implements Stmt { }

    public record While(Expr condition, List<Stmt> body, int line) implements Stmt { }

    /**
     * {@code for name in iterable do ... end}; com {@code rangeEnd}, {@code for name in iterable..rangeEnd}
     * (intervalo de números, sem incluir o fim).
     */
    public record For(String name, Expr iterable, Expr rangeEnd, List<Stmt> body, int line) implements Stmt { }

    /** {@code value} é nulo em {@code return} sem valor. */
    public record Return(Expr value, int line) implements Stmt { }

    public record Break(int line) implements Stmt { }

    public record FnDecl(String name, List<String> params, List<Stmt> body, int line) implements Stmt { }

    public sealed interface Expr permits Literal, Var, Unary, Binary, Logical, Call, ListLiteral, Index {
        int line();
    }

    public record Literal(Object value, int line) implements Expr { }

    public record Var(String name, int line) implements Expr { }

    public record Unary(TokenType operator, Expr operand, int line) implements Expr { }

    public record Binary(TokenType operator, Expr left, Expr right, int line) implements Expr { }

    public record Logical(TokenType operator, Expr left, Expr right, int line) implements Expr { }

    public record ListLiteral(List<Expr> items, int line) implements Expr { }

    public record Index(Expr target, Expr index, int line) implements Expr { }

    public record Call(String callee, List<Expr> args, int line, int column) implements Expr { }
}

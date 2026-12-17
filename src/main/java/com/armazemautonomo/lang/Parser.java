package com.armazemautonomo.lang;

import com.armazemautonomo.lang.Ast.Expr;
import com.armazemautonomo.lang.Ast.Stmt;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Parser descendente recursivo. A gramática não depende de quebras de linha:
 * blocos terminam com {@code end}, como em Lua.
 */
public final class Parser {

    private static final Set<TokenType> EXPRESSION_START = EnumSet.of(
            TokenType.NUMBER, TokenType.STRING, TokenType.IDENT, TokenType.TRUE, TokenType.FALSE,
            TokenType.NIL, TokenType.LPAREN, TokenType.LBRACKET, TokenType.MINUS, TokenType.NOT);

    private final List<Token> tokens;
    private int current;
    private int functionDepth;

    public Parser(List<Token> tokens) {
        this.tokens = tokens;
    }

    public List<Stmt> parseProgram() {
        List<Stmt> statements = new ArrayList<>();
        while (!check(TokenType.EOF)) {
            statements.add(statement());
        }
        return statements;
    }

    private Stmt statement() {
        Token token = peek();
        return switch (token.type()) {
            case LET -> letStatement();
            case FN -> fnDeclaration();
            case IF -> ifStatement();
            case WHILE -> whileStatement();
            case FOR -> forStatement();
            case RETURN -> returnStatement();
            case BREAK -> {
                advance();
                yield new Ast.Break(token.line());
            }
            default -> expressionOrAssignment();
        };
    }

    private Stmt letStatement() {
        Token let = advance();
        Token name = consume(TokenType.IDENT, "Esperado nome da variável depois de 'let'.");
        consume(TokenType.ASSIGN, "Esperado '=' depois de 'let " + name.lexeme() + "'.");
        return new Ast.Let(name.lexeme(), expression(), let.line());
    }

    private Stmt fnDeclaration() {
        Token fn = advance();
        if (functionDepth > 0) {
            throw errorAt(fn, "Funções só podem ser declaradas fora de outras funções.");
        }
        Token name = consume(TokenType.IDENT, "Esperado nome da função depois de 'fn'.");
        consume(TokenType.LPAREN, "Esperado '(' depois do nome da função.");
        List<String> params = new ArrayList<>();
        if (!check(TokenType.RPAREN)) {
            do {
                Token param = consume(TokenType.IDENT, "Esperado nome do parâmetro.");
                if (params.contains(param.lexeme())) {
                    throw errorAt(param, "Parâmetro repetido: " + param.lexeme());
                }
                params.add(param.lexeme());
            } while (match(TokenType.COMMA));
        }
        consume(TokenType.RPAREN, "Esperado ')' depois dos parâmetros.");
        functionDepth++;
        List<Stmt> body = block("fn " + name.lexeme(), fn);
        functionDepth--;
        consume(TokenType.END, "Esperado 'end' para fechar 'fn " + name.lexeme() + "'.");
        return new Ast.FnDecl(name.lexeme(), List.copyOf(params), body, fn.line());
    }

    private Stmt ifStatement() {
        Token ifToken = advance();
        List<Ast.Branch> branches = new ArrayList<>();
        Expr condition = expression();
        consume(TokenType.THEN, "Esperado 'then' depois da condição do 'if'.");
        branches.add(new Ast.Branch(condition, block("if", ifToken)));
        List<Stmt> elseBody = List.of();
        while (true) {
            if (match(TokenType.ELIF)) {
                Expr elifCondition = expression();
                consume(TokenType.THEN, "Esperado 'then' depois da condição do 'elif'.");
                branches.add(new Ast.Branch(elifCondition, block("if", ifToken)));
            } else if (match(TokenType.ELSE)) {
                elseBody = block("if", ifToken);
                break;
            } else {
                break;
            }
        }
        consume(TokenType.END, "Esperado 'end' para fechar o 'if' da linha " + ifToken.line() + ".");
        return new Ast.If(List.copyOf(branches), elseBody, ifToken.line());
    }

    private Stmt whileStatement() {
        Token whileToken = advance();
        Expr condition = expression();
        consume(TokenType.DO, "Esperado 'do' depois da condição do 'while'.");
        List<Stmt> body = block("while", whileToken);
        consume(TokenType.END, "Esperado 'end' para fechar o 'while' da linha " + whileToken.line() + ".");
        return new Ast.While(condition, body, whileToken.line());
    }

    private Stmt forStatement() {
        Token forToken = advance();
        Token name = consume(TokenType.IDENT, "Esperado nome da variável depois de 'for'.");
        consume(TokenType.IN, "Esperado 'in' depois de 'for " + name.lexeme() + "'.");
        Expr iterable = expression();
        Expr rangeEnd = match(TokenType.DOT_DOT) ? expression() : null;
        consume(TokenType.DO, "Esperado 'do' depois de 'for " + name.lexeme() + " in ...'.");
        List<Stmt> body = block("for", forToken);
        consume(TokenType.END, "Esperado 'end' para fechar o 'for' da linha " + forToken.line() + ".");
        return new Ast.For(name.lexeme(), iterable, rangeEnd, body, forToken.line());
    }

    private Stmt returnStatement() {
        Token returnToken = advance();
        if (functionDepth == 0) {
            throw errorAt(returnToken, "'return' só pode ser usado dentro de uma função.");
        }
        Expr value = EXPRESSION_START.contains(peek().type()) ? expression() : null;
        return new Ast.Return(value, returnToken.line());
    }

    private Stmt expressionOrAssignment() {
        Token first = peek();
        Expr expr = expression();
        if (check(TokenType.ASSIGN)) {
            Token assign = advance();
            if (expr instanceof Ast.Index(Expr target, Expr index, int line)) {
                return new Ast.SetIndex(target, index, expression(), line);
            }
            if (!(expr instanceof Ast.Var(String name, int line))) {
                throw errorAt(assign, "Só é possível atribuir valor a uma variável ou a um item de lista.");
            }
            return new Ast.Assign(name, expression(), line);
        }
        if (!(expr instanceof Ast.Call)) {
            throw errorAt(first, "Expressão solta não faz nada. Faltou chamar uma função ou atribuir a uma variável?");
        }
        return new Ast.ExprStmt(expr, first.line());
    }

    private List<Stmt> block(String owner, Token opener) {
        List<Stmt> body = new ArrayList<>();
        while (!check(TokenType.END) && !check(TokenType.ELIF) && !check(TokenType.ELSE)) {
            if (check(TokenType.EOF)) {
                throw errorAt(opener, "Faltou 'end' para fechar '" + owner + "' aberto na linha " + opener.line() + ".");
            }
            body.add(statement());
        }
        return List.copyOf(body);
    }

    // ---- expressões, da menor para a maior precedência ----

    private Expr expression() {
        return or();
    }

    private Expr or() {
        Expr expr = and();
        while (check(TokenType.OR)) {
            Token op = advance();
            expr = new Ast.Logical(op.type(), expr, and(), op.line());
        }
        return expr;
    }

    private Expr and() {
        Expr expr = not();
        while (check(TokenType.AND)) {
            Token op = advance();
            expr = new Ast.Logical(op.type(), expr, not(), op.line());
        }
        return expr;
    }

    private Expr not() {
        if (check(TokenType.NOT)) {
            Token op = advance();
            return new Ast.Unary(op.type(), not(), op.line());
        }
        return comparison();
    }

    private Expr comparison() {
        Expr expr = additive();
        while (checkAny(TokenType.EQ_EQ, TokenType.BANG_EQ, TokenType.LT, TokenType.LE, TokenType.GT, TokenType.GE)) {
            Token op = advance();
            expr = new Ast.Binary(op.type(), expr, additive(), op.line());
        }
        return expr;
    }

    private Expr additive() {
        Expr expr = multiplicative();
        while (checkAny(TokenType.PLUS, TokenType.MINUS)) {
            Token op = advance();
            expr = new Ast.Binary(op.type(), expr, multiplicative(), op.line());
        }
        return expr;
    }

    private Expr multiplicative() {
        Expr expr = unary();
        while (checkAny(TokenType.STAR, TokenType.SLASH, TokenType.PERCENT)) {
            Token op = advance();
            expr = new Ast.Binary(op.type(), expr, unary(), op.line());
        }
        return expr;
    }

    private Expr unary() {
        if (check(TokenType.MINUS)) {
            Token op = advance();
            return new Ast.Unary(op.type(), unary(), op.line());
        }
        return postfix();
    }

    /** Índices depois de um valor: {@code lista[i]}, {@code grade[y][x]}, {@code orders()[0]}. */
    private Expr postfix() {
        Expr expr = primary();
        while (check(TokenType.LBRACKET)) {
            Token open = advance();
            Expr index = expression();
            consume(TokenType.RBRACKET, "Esperado ']' para fechar o índice.");
            expr = new Ast.Index(expr, index, open.line());
        }
        return expr;
    }

    private Expr primary() {
        Token token = advance();
        return switch (token.type()) {
            case NUMBER, STRING -> new Ast.Literal(token.literal(), token.line());
            case TRUE -> new Ast.Literal(Boolean.TRUE, token.line());
            case FALSE -> new Ast.Literal(Boolean.FALSE, token.line());
            case NIL -> new Ast.Literal(null, token.line());
            case LPAREN -> {
                Expr inner = expression();
                consume(TokenType.RPAREN, "Esperado ')' para fechar a expressão.");
                yield inner;
            }
            case LBRACKET -> {
                List<Expr> items = new ArrayList<>();
                if (!check(TokenType.RBRACKET)) {
                    do {
                        items.add(expression());
                    } while (match(TokenType.COMMA));
                }
                consume(TokenType.RBRACKET, "Esperado ']' para fechar a lista.");
                yield new Ast.ListLiteral(List.copyOf(items), token.line());
            }
            case IDENT -> check(TokenType.LPAREN) ? call(token) : new Ast.Var(token.lexeme(), token.line());
            case EOF -> throw errorAt(token, "O código terminou no meio de uma expressão.");
            default -> throw errorAt(token, "Esperado um valor, mas encontrei '" + token.lexeme() + "'.");
        };
    }

    private Expr call(Token name) {
        advance(); // '('
        List<Expr> args = new ArrayList<>();
        if (!check(TokenType.RPAREN)) {
            do {
                args.add(expression());
            } while (match(TokenType.COMMA));
        }
        consume(TokenType.RPAREN, "Esperado ')' para fechar a chamada de " + name.lexeme() + ".");
        return new Ast.Call(name.lexeme(), List.copyOf(args), name.line(), name.column());
    }

    // ---- utilitários ----

    private boolean match(TokenType type) {
        if (check(type)) {
            advance();
            return true;
        }
        return false;
    }

    private boolean check(TokenType type) {
        return peek().type() == type;
    }

    private boolean checkAny(TokenType... types) {
        for (TokenType type : types) {
            if (check(type)) {
                return true;
            }
        }
        return false;
    }

    private Token consume(TokenType type, String message) {
        if (check(type)) {
            return advance();
        }
        // se o token esperado faltou no fim de uma linha, aponta essa linha (e não a seguinte)
        Token previous = current > 0 ? tokens.get(current - 1) : peek();
        Token at = peek().line() > previous.line()
                ? new Token(previous.type(), previous.lexeme(), null, previous.line(),
                        previous.column() + previous.lexeme().length())
                : peek();
        throw errorAt(at, message);
    }

    private Token advance() {
        Token token = tokens.get(current);
        if (token.type() != TokenType.EOF) {
            current++;
        }
        return token;
    }

    private Token peek() {
        return tokens.get(current);
    }

    private static CompileException errorAt(Token token, String message) {
        return new CompileException(message, token.line(), token.column());
    }
}

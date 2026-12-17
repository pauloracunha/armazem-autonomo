package com.armazemautonomo.lang;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Converte o código-fonte em tokens. Comentários começam com {@code //} e vão até o fim da linha.
 */
public final class Lexer {

    private static final Map<String, TokenType> KEYWORDS = Map.ofEntries(
            Map.entry("let", TokenType.LET),
            Map.entry("fn", TokenType.FN),
            Map.entry("return", TokenType.RETURN),
            Map.entry("if", TokenType.IF),
            Map.entry("then", TokenType.THEN),
            Map.entry("elif", TokenType.ELIF),
            Map.entry("else", TokenType.ELSE),
            Map.entry("end", TokenType.END),
            Map.entry("while", TokenType.WHILE),
            Map.entry("do", TokenType.DO),
            Map.entry("break", TokenType.BREAK),
            Map.entry("for", TokenType.FOR),
            Map.entry("in", TokenType.IN),
            Map.entry("and", TokenType.AND),
            Map.entry("or", TokenType.OR),
            Map.entry("not", TokenType.NOT),
            Map.entry("true", TokenType.TRUE),
            Map.entry("false", TokenType.FALSE),
            Map.entry("nil", TokenType.NIL));

    private final String source;
    private final List<Token> tokens = new ArrayList<>();
    private int start;
    private int current;
    private int line = 1;
    private int lineStart;

    public Lexer(String source) {
        this.source = source;
    }

    public List<Token> tokenize() {
        while (!isAtEnd()) {
            start = current;
            scanToken();
        }
        tokens.add(new Token(TokenType.EOF, "", null, line, current - lineStart + 1));
        return tokens;
    }

    private void scanToken() {
        char c = advance();
        switch (c) {
            case ' ', '\t', '\r' -> { }
            case '\n' -> {
                line++;
                lineStart = current;
            }
            case '(' -> add(TokenType.LPAREN);
            case ')' -> add(TokenType.RPAREN);
            case ',' -> add(TokenType.COMMA);
            case '[' -> add(TokenType.LBRACKET);
            case ']' -> add(TokenType.RBRACKET);
            case '.' -> {
                if (!match('.')) {
                    throw error("Caractere inesperado '.'. Intervalos usam dois pontos: 0..n");
                }
                add(TokenType.DOT_DOT);
            }
            case '+' -> add(TokenType.PLUS);
            case '-' -> add(TokenType.MINUS);
            case '*' -> add(TokenType.STAR);
            case '%' -> add(TokenType.PERCENT);
            case '/' -> {
                if (match('/')) {
                    while (peek() != '\n' && !isAtEnd()) {
                        advance();
                    }
                } else {
                    add(TokenType.SLASH);
                }
            }
            case '=' -> add(match('=') ? TokenType.EQ_EQ : TokenType.ASSIGN);
            case '!' -> {
                if (!match('=')) {
                    throw error("Caractere inesperado '!'. Para negar use 'not'.");
                }
                add(TokenType.BANG_EQ);
            }
            case '<' -> add(match('=') ? TokenType.LE : TokenType.LT);
            case '>' -> add(match('=') ? TokenType.GE : TokenType.GT);
            case '"' -> string();
            default -> {
                if (isDigit(c)) {
                    number();
                } else if (isAlpha(c)) {
                    identifier();
                } else {
                    throw error("Caractere inesperado '" + c + "'.");
                }
            }
        }
    }

    private void string() {
        int startLine = line;
        int startColumn = start - lineStart + 1;
        while (peek() != '"' && !isAtEnd()) {
            if (peek() == '\n') {
                throw new CompileException("Texto não fechado: falta '\"'.", startLine, startColumn);
            }
            advance();
        }
        if (isAtEnd()) {
            throw new CompileException("Texto não fechado: falta '\"'.", startLine, startColumn);
        }
        advance();
        String value = source.substring(start + 1, current - 1);
        add(TokenType.STRING, value);
    }

    private void number() {
        while (isDigit(peek())) {
            advance();
        }
        String text = source.substring(start, current);
        try {
            add(TokenType.NUMBER, Long.parseLong(text));
        } catch (NumberFormatException e) {
            throw error("Número grande demais: " + text);
        }
    }

    private void identifier() {
        while (isAlphaNumeric(peek())) {
            advance();
        }
        String text = source.substring(start, current);
        add(KEYWORDS.getOrDefault(text, TokenType.IDENT));
    }

    private CompileException error(String message) {
        return new CompileException(message, line, start - lineStart + 1);
    }

    private boolean match(char expected) {
        if (isAtEnd() || source.charAt(current) != expected) {
            return false;
        }
        current++;
        return true;
    }

    private char peek() {
        return isAtEnd() ? '\0' : source.charAt(current);
    }

    private char advance() {
        return source.charAt(current++);
    }

    private boolean isAtEnd() {
        return current >= source.length();
    }

    private void add(TokenType type) {
        add(type, null);
    }

    private void add(TokenType type, Object literal) {
        tokens.add(new Token(type, source.substring(start, current), literal, line, start - lineStart + 1));
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAlpha(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    private static boolean isAlphaNumeric(char c) {
        return isAlpha(c) || isDigit(c);
    }
}

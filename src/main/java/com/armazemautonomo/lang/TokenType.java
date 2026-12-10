package com.armazemautonomo.lang;

public enum TokenType {
    NUMBER, STRING, IDENT,

    LET, FN, RETURN, IF, THEN, ELIF, ELSE, END, WHILE, DO, BREAK,
    AND, OR, NOT, TRUE, FALSE, NIL,

    PLUS, MINUS, STAR, SLASH, PERCENT,
    EQ_EQ, BANG_EQ, LT, LE, GT, GE,
    ASSIGN, LPAREN, RPAREN, COMMA,

    EOF
}

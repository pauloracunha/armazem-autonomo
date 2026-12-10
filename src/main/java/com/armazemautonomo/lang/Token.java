package com.armazemautonomo.lang;

public record Token(TokenType type, String lexeme, Object literal, int line, int column) {
}

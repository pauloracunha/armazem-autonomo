package com.armazemautonomo.lang;

import java.util.List;
import java.util.Set;

/**
 * Palavras da linguagem que o jogador já pode usar (palavras-chave e direções). As funções do robô
 * são controladas à parte, por {@link NativeSpec#lockedMessage()}.
 */
@FunctionalInterface
public interface Vocabulary {

    /** Palavras que podem ser bloqueadas: palavras-chave e as quatro direções. */
    Set<String> GATED = Set.of("let", "fn", "return", "if", "then", "elif", "else", "end", "while", "do",
            "break", "for", "in", "and", "or", "not", "true", "false", "nil", "north", "south", "east", "west", "[]");

    /** Palavra que libera os colchetes das listas. */
    String LIST = "[]";

    /** Tudo liberado. */
    Vocabulary ALL = word -> null;

    /** {@code null} se a palavra pode ser usada; senão, a mensagem explicando quando ela é ensinada. */
    String refusal(String word);

    /** Recusa o código na primeira palavra ainda não ensinada. */
    static void check(List<Token> tokens, Vocabulary vocabulary) {
        for (Token token : tokens) {
            boolean keyword = token.type().ordinal() >= TokenType.LET.ordinal()
                    && token.type().ordinal() <= TokenType.NIL.ordinal();
            boolean direction = token.type() == TokenType.IDENT && GATED.contains(token.lexeme());
            boolean list = token.type() == TokenType.LBRACKET;
            if (keyword || direction || list) {
                String refusal = vocabulary.refusal(list ? LIST : token.lexeme());
                if (refusal != null) {
                    throw new CompileException(refusal, token.line(), token.column());
                }
            }
        }
    }
}

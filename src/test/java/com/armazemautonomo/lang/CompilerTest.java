package com.armazemautonomo.lang;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompilerTest {

    private static final Map<String, NativeSpec> NATIVES = Map.of(
            "move", new NativeSpec("move", 1, true));

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "let x = 1\\nif x then\\n move(1)       | 2 | Faltou 'end'",
            "move(1, 2)                         | 1 | espera 1 argumento",
            "voar()                             | 1 | Função desconhecida",
            "let x = 1\\nlet y = \"abc       | 2 | Texto não fechado",
            "x + 1                              | 1 | Expressão solta",
            "break                              | 1 | 'break' fora",
            "return 1                           | 1 | só pode ser usado dentro de uma função",
            "fn move(d) end                     | 1 | já é uma função do robô",
            "fn a() end\\nfn a() end             | 2 | declarada duas vezes",
            "fn a()\\n fn b() end\\nend           | 2 | fora de outras funções",
            "if true then\\n fn b() end\\nend     | 2 | nível principal",
            "let x = 1 !x                       | 1 | use 'not'",
            "while true move(1) end             | 1 | Esperado 'do'",
            "while x < 5\\n  move(1)\\nend      | 1 | Esperado 'do'",
            "let xs = [1, 2                     | 1 | Esperado ']' para fechar a lista",
            "let xs = [1]\\nprint(xs[0)          | 2 | Esperado ']' para fechar o índice",
            "for i 0..3 do end                  | 1 | Esperado 'in'",
            "for i in 0..3\\n move(1)\\nend        | 1 | Esperado 'do'",
            "for i in [1] do\\n move(1)           | 1 | Faltou 'end'",
            "let r = 0.5                        | 1 | Intervalos usam dois pontos",
            "f() = 1                            | 1 | item de lista",
    })
    void errosDeCompilacaoTemMensagemELinha(String source, int line, String message) {
        String code = source.replace("\\n", "\n");
        assertThatThrownBy(() -> Compiler.compile(code, NATIVES))
                .isInstanceOfSatisfying(CompileException.class, e -> assertThat(e.line()).isEqualTo(line))
                .hasMessageContaining(message);
    }

    @Test
    void funcaoBloqueadaExplicaComoLiberar() {
        Map<String, NativeSpec> natives = Map.of("path_dir", new NativeSpec("path_dir", 2, false)
                .locked("'path_dir' requer o módulo Navegação GPS."));
        assertThatThrownBy(() -> Compiler.compile("let d = path_dir(1, 2)", natives))
                .isInstanceOf(CompileException.class)
                .hasMessageContaining("Navegação GPS");
    }

    @Test
    void contaTokensIgnorandoComentarios() {
        Program program = Compiler.compile("// comentário longo\nmove(1) // outro", NATIVES);
        assertThat(program.tokenCount()).isEqualTo(4);
    }

    @Test
    void geraBytecodeLegivel() {
        Program program = Compiler.compile("let x = 2 * 3", NATIVES);
        assertThat(program.main().disassemble())
                .contains("CONST", "MUL", "DEFINE_GLOBAL", "HALT");
    }

    @Test
    void colchetesEForSoDepoisDeEnsinados() {
        Vocabulary semListas = word -> word.equals(Vocabulary.LIST) || word.equals("for") || word.equals("in")
                ? "'" + word + "' ainda não foi ensinado" : null;
        assertThatThrownBy(() -> Compiler.compile("let xs = [1]", NATIVES, semListas))
                .hasMessageContaining("'[]' ainda não foi ensinado");
        assertThatThrownBy(() -> Compiler.compile("for i in 0..2 do move(1) end", NATIVES, semListas))
                .hasMessageContaining("'for' ainda não foi ensinado");
    }
}

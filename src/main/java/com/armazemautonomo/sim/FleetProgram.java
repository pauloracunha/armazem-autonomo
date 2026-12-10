package com.armazemautonomo.sim;

import com.armazemautonomo.lang.CompileException;
import com.armazemautonomo.lang.Compiler;
import com.armazemautonomo.lang.Lexer;
import com.armazemautonomo.lang.NativeSpec;
import com.armazemautonomo.lang.Parser;
import com.armazemautonomo.lang.Program;
import com.armazemautonomo.lang.Vocabulary;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Os programas da frota: cada robô roda o script <b>comum</b> seguido do seu script próprio.
 *
 * <p>Os dois são compilados juntos ({@code comum + "\n" + robô}), então o script do robô enxerga as
 * funções e variáveis do comum — e o comum pode chamar funções que cada robô define (ex.: um laço
 * comum que chama {@code tarefa()}, implementada de um jeito em cada robô). As linhas de erro são
 * convertidas de volta para a aba onde o problema está.
 *
 * @param commonLines linhas do script comum; linhas maiores pertencem ao script do robô
 */
public record FleetProgram(List<Program> programs, int codeSize, int commonLines) {

    public enum Scope { COMMON, ROBOT }

    /** Erro de compilação com a aba (comum ou robô) e a linha dentro dela. */
    public static final class ScriptCompileException extends CompileException {
        private final Scope scope;
        private final Integer robot;

        ScriptCompileException(CompileException cause, Scope scope, Integer robot, int line) {
            super(cause.getMessage(), line, cause.column());
            this.scope = scope;
            this.robot = robot;
        }

        public Scope scope() {
            return scope;
        }

        /** Robô cujo script tem o erro; nulo quando o erro é no comum. */
        public Integer robot() {
            return robot;
        }
    }

    /** O mesmo programa em todos os robôs (sem scripts próprios). */
    public static FleetProgram single(Program program, int robots) {
        return new FleetProgram(java.util.Collections.nCopies(robots, program), program.tokenCount(), Integer.MAX_VALUE);
    }

    public static FleetProgram compile(String common, List<String> robotScripts, int robots,
                                       Map<String, NativeSpec> natives) {
        return compile(common, robotScripts, robots, natives, Vocabulary.ALL);
    }

    public static FleetProgram compile(String common, List<String> robotScripts, int robots,
                                       Map<String, NativeSpec> natives, Vocabulary vocabulary) {
        String commonSource = common == null ? "" : common;
        int commonLines = (int) commonSource.chars().filter(c -> c == '\n').count() + 1;

        // erros de sintaxe do comum são reportados no comum, mesmo que apareçam só ao juntar com um robô
        try {
            List<com.armazemautonomo.lang.Token> tokens = new Lexer(commonSource).tokenize();
            Vocabulary.check(tokens, vocabulary);
            new Parser(tokens).parseProgram();
        } catch (CompileException e) {
            throw new ScriptCompileException(e, Scope.COMMON, null, e.line());
        }
        int codeSize = tokens(commonSource);

        List<Program> programs = new ArrayList<>();
        for (int id = 0; id < robots; id++) {
            String own = id < robotScripts.size() && robotScripts.get(id) != null ? robotScripts.get(id) : "";
            codeSize += tokens(own);
            try {
                programs.add(Compiler.compile(commonSource + "\n" + own, natives, vocabulary));
            } catch (CompileException e) {
                if (e.line() <= commonLines) {
                    throw new ScriptCompileException(e, Scope.COMMON, null, e.line());
                }
                throw new ScriptCompileException(e, Scope.ROBOT, id, e.line() - commonLines);
            }
        }
        return new FleetProgram(List.copyOf(programs), codeSize, commonLines);
    }

    private static int tokens(String source) {
        try {
            return new Lexer(source).tokenize().size() - 1; // sem o EOF
        } catch (CompileException e) {
            return 0;
        }
    }

    Scope scopeOf(int line) {
        return line <= commonLines ? Scope.COMMON : Scope.ROBOT;
    }

    int localLine(int line) {
        return line <= commonLines ? line : line - commonLines;
    }
}

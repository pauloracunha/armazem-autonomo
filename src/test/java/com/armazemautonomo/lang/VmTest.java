package com.armazemautonomo.lang;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VmTest {

    private static final Map<String, NativeSpec> NATIVES = Map.of(
            "print", new NativeSpec("print", 1, false),
            "step", new NativeSpec("step", 0, true));

    private final List<String> output = new ArrayList<>();

    private Vm vm(String source) {
        Program program = Compiler.compile(source, NATIVES);
        return new Vm(program, NATIVES, (name, args, line) -> {
            output.add(Vm.stringify(args.getFirst()));
            return null;
        }, Map.of(), 64);
    }

    private List<String> runToEnd(String source) {
        Vm vm = vm(source);
        Vm.Status status;
        while ((status = vm.run(10_000)) instanceof Vm.Paused) {
            vm.resume(true);
        }
        assertThat(status).isInstanceOf(Vm.Halted.class);
        return output;
    }

    @Test
    void aritmeticaRespeitaPrecedencia() {
        assertThat(runToEnd("print(1 + 2 * 3 - 4 / 2)")).containsExactly("5");
        assertThat(runToEnd("print((1 + 2) * 3)")).contains("9");
        assertThat(runToEnd("print(-7 % 3)")).contains("2");
    }

    @Test
    void concatenaTexto() {
        assertThat(runToEnd("let n = 3 print(\"itens: \" + n)")).containsExactly("itens: 3");
    }

    @Test
    void ifElifElse() {
        String code = """
                let x = 5
                if x < 3 then print("pequeno")
                elif x < 10 then print("medio")
                else print("grande") end
                """;
        assertThat(runToEnd(code)).containsExactly("medio");
    }

    @Test
    void whileComBreak() {
        String code = """
                let i = 0
                while true do
                  i = i + 1
                  if i == 4 then break end
                end
                print(i)
                """;
        assertThat(runToEnd(code)).containsExactly("4");
    }

    @Test
    void funcoesComRecursaoELocais() {
        String code = """
                fn fib(n)
                  if n < 2 then return n end
                  let a = fib(n - 1)
                  return a + fib(n - 2)
                end
                print(fib(10))
                """;
        assertThat(runToEnd(code)).containsExactly("55");
    }

    @Test
    void funcaoPodeSerChamadaAntesDeDeclarada() {
        assertThat(runToEnd("print(dobro(21)) fn dobro(x) return x * 2 end")).containsExactly("42");
    }

    @Test
    void andOrFazemCurtoCircuito() {
        String code = """
                fn boom() print("nao devia rodar") return true end
                print(false and boom())
                print(true or boom())
                print(nil or 7)
                """;
        assertThat(runToEnd(code)).containsExactly("false", "true", "7");
    }

    @Test
    void acaoPausaAVmEDevolveResultado() {
        Vm vm = vm("let ok = step() print(ok) step()");
        assertThat(vm.run(1000)).isInstanceOf(Vm.Paused.class);
        vm.resume(false);
        assertThat(vm.run(1000)).isEqualTo(new Vm.Paused("step", List.of(), 1));
        assertThat(output).containsExactly("false");
        vm.resume(true);
        assertThat(vm.run(1000)).isInstanceOf(Vm.Halted.class);
    }

    @Test
    void loopInfinitoSemAcaoEstouraOrcamento() {
        Vm vm = vm("let i = 0\nwhile true do\n  i = i + 1\nend");
        assertThatThrownBy(() -> vm.run(500))
                .isInstanceOf(ScriptRuntimeException.class)
                .hasMessageContaining("Loop infinito");
    }

    @Test
    void loopComAcaoNaoEstouraOrcamento() {
        Vm vm = vm("while true do step() end");
        for (int i = 0; i < 1000; i++) {
            assertThat(vm.run(50)).isInstanceOf(Vm.Paused.class);
            vm.resume(true);
        }
    }

    @Test
    void recursaoInfinitaGeraErro() {
        Vm vm = vm("fn f() return f() end\nf()");
        assertThatThrownBy(() -> vm.run(100_000))
                .isInstanceOf(ScriptRuntimeException.class)
                .hasMessageContaining("Recursão infinita");
    }

    @Test
    void erroDeTipoInformaLinha() {
        Vm vm = vm("let x = 1\nlet y = x + nil * 2");
        assertThatThrownBy(() -> vm.run(1000))
                .isInstanceOfSatisfying(ScriptRuntimeException.class, e -> assertThat(e.line()).isEqualTo(2))
                .hasMessageContaining("precisa de número");
    }

    @Test
    void variavelGlobalInexistente() {
        Vm vm = vm("x = 3");
        assertThatThrownBy(() -> vm.run(1000)).hasMessageContaining("'x' não existe");
    }

    @Test
    void divisaoPorZero() {
        Vm vm = vm("print(1 / 0)");
        assertThatThrownBy(() -> vm.run(1000)).hasMessageContaining("Divisão por zero");
    }
}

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
            "step", new NativeSpec("step", 0, true),
            "len", new NativeSpec("len", 1, false),
            "push", new NativeSpec("push", 2, false),
            "pop", new NativeSpec("pop", 1, false),
            "remove", new NativeSpec("remove", 2, false));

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

    // ---- listas e for ----

    @Test
    void listasComIndiceEAtribuicao() {
        String code = """
                let xs = [10, 20, 30]
                xs[1] = 25
                print(xs[0] + xs[1])
                print(len(xs))
                print(xs)
                let grade = [[1, 2], [3, 4]]
                grade[1][0] = 9
                print(grade)
                print(len("chip"))
                """;
        assertThat(runToEnd(code)).containsExactly("35", "3", "[10, 25, 30]", "[[1, 2], [9, 4]]", "4");
    }

    @Test
    void pushPopRemove() {
        String code = """
                let fila = []
                push(fila, "a")
                push(fila, "b")
                push(fila, "c")
                print(remove(fila, 0))
                print(pop(fila))
                print(fila)
                print(pop([]))
                """;
        assertThat(runToEnd(code)).containsExactly("a", "c", "[\"b\"]", "nil");
    }

    @Test
    void listasSaoPassadasPorReferencia() {
        String code = """
                fn encher(l)
                  push(l, 1)
                end
                let a = []
                let b = a
                encher(b)
                print(len(a))
                print([1, [2]] == [1, [2]])
                print([1] == [2])
                """;
        assertThat(runToEnd(code)).containsExactly("1", "true", "false");
    }

    @Test
    void forEmListaEIntervalo() {
        String code = """
                let soma = 0
                for v in [1, 2, 3] do soma = soma + v end
                print(soma)
                for i in 2..5 do print(i) end
                for i in 3..3 do print("nunca") end
                """;
        assertThat(runToEnd(code)).containsExactly("6", "2", "3", "4");
    }

    @Test
    void forComBreakReturnEListaQueCresce() {
        String code = """
                fn primeiro_par(xs)
                  for v in xs do
                    for w in [0] do
                      if v % 2 == 0 then return v end
                    end
                  end
                  return nil
                end
                print(primeiro_par([1, 3, 4, 5]))
                for i in 0..100 do
                  if i == 2 then break end
                  print(i)
                end
                let fila = [1]
                for v in fila do
                  if v < 4 then push(fila, v + 1) end
                end
                print(fila)
                fn conta(n)
                  let total = 0
                  for i in 0..n do total = total + i end
                  return total
                end
                print(conta(5))
                """;
        assertThat(runToEnd(code)).containsExactly("4", "0", "1", "[1, 2, 3, 4]", "10");
    }

    @Test
    void forPausaNaAcaoEContinuaDepois() {
        String code = """
                for i in 0..3 do
                  step()
                  print(i)
                end
                """;
        assertThat(runToEnd(code)).containsExactly("0", "1", "2");
    }

    @Test
    void errosDeListaTemMensagemClara() {
        assertThatThrownBy(() -> runToEnd("let xs = [1, 2]\nprint(xs[2])"))
                .isInstanceOf(ScriptRuntimeException.class)
                .hasMessageContaining("Índice 2 fora da lista: ela tem 2 itens");
        assertThatThrownBy(() -> runToEnd("let xs = []\nxs[0] = 1"))
                .hasMessageContaining("A lista está vazia");
        assertThatThrownBy(() -> runToEnd("let n = 3\nprint(n[0])"))
                .hasMessageContaining("precisa de uma lista, mas recebeu número");
        assertThatThrownBy(() -> runToEnd("for v in 5 do end"))
                .hasMessageContaining("'for ... in' precisa de uma lista ou de um intervalo");
        assertThatThrownBy(() -> runToEnd("for v in 0..\"a\" do end"))
                .hasMessageContaining("precisa de número");
        assertThatThrownBy(() -> runToEnd("print(remove([], 0))"))
                .hasMessageContaining("A lista está vazia");
    }

    @Test
    void listaTemTamanhoMaximo() {
        String code = """
                let xs = []
                while true do push(xs, 1) end
                """;
        assertThatThrownBy(() -> {
            Vm vm = vm(code);
            vm.run(1_000_000);
        }).hasMessageContaining("Lista grande demais");
    }

    @Test
    void memoriaDoRoboTemLimite() {
        String code = """
                let tudo = []
                while true do
                  let xs = []
                  for i in 0..5000 do push(xs, i) end
                  push(tudo, xs)
                  step()
                end
                """;
        Vm vm = vm(code);
        assertThatThrownBy(() -> {
            while (vm.run(100_000) instanceof Vm.Paused) {
                vm.resume(true);
            }
        }).hasMessageContaining("Memória cheia");
    }

    @Test
    void textoTemTamanhoMaximo() {
        String code = """
                let s = "ab"
                while true do s = s + s end
                """;
        assertThatThrownBy(() -> vm(code).run(1_000_000)).hasMessageContaining("Texto grande demais");
    }

    @Test
    void listaQueContemElaMesmaNaoTravaOPrint() {
        String code = """
                let xs = [1]
                push(xs, xs)
                print(xs)
                print(xs == xs)
                """;
        List<String> out = runToEnd(code);
        assertThat(out.get(0)).startsWith("[1, [1, [1,").contains("[…]");
        assertThat(out.get(1)).isEqualTo("true");
    }
}

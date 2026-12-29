package com.armazemautonomo.economy;

import com.armazemautonomo.lang.CompileException;
import com.armazemautonomo.sim.FleetProgram;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;
import com.armazemautonomo.sim.SimulationLimits;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class CurriculumTest {

    static String rep(String line, int n) {
        return (line + "\n").repeat(n);
    }

    static final String C07_BODY = """
            if order(0) == "caixa" then
              %s pick() %s drop() move(east)
            else
              %s pick() %s drop() move(east)
            end
            """.formatted(rep("move(east)", 2), rep("move(west)", 3), rep("move(east)", 4), rep("move(west)", 5));

    static final String IR_C11 = """
            fn ir(tx, ty)
              while y() > ty do move(north) end
              while x() < tx do move(east) end
              while x() > tx do move(west) end
              while y() < ty do move(south) end
            end
            """;

    static final String LOOP_C10 = """
            while true do
              if order_count() == 0 then
                wait()
              else
                let item = order(0)
                %s
              end
            end
            """;

    static final String VIAGEM_C21 = rep("move(east)", 2) + "pick()\n" + rep("move(west)", 3) + "drop()\nmove(east)\n";

    static final String PLANTAO = """
            while y() > shelf_y(item) do move(north) end
            while x() < shelf_x(item) do move(east) end
            while x() > shelf_x(item) do move(west) end
            pick()
            while x() < dock_x() do move(east) end
            while x() > dock_x() do move(west) end
            while y() < dock_y() do move(south) end
            drop()""";

    /** Contorna paredes subindo pela direita: serve num galpão com uma passagem, não num labirinto. */
    static final String DESVIO = """
                        fn ir(tx, ty)
                          while y() > ty do
                            if can_move(north) then move(north) else move(east) end
                          end
                          while y() < ty do
                            if can_move(south) then move(south) else move(east) end
                          end
                          while x() < tx do move(east) end
                          while x() > tx do move(west) end
                        end
                        """;

    static final String ANDAR = """
            fn andar(direcao)
              while can_move(direcao) do
                move(direcao)
              end
            end
            """;

    static final String DISTANCIA = """
            fn distancia(a, b)
              if a > b then return a - b end
              return b - a
            end
            """;

    /** c30: o primeiro %s declara o contador de passos dentro da função; o segundo, fora dela. */
    static final String ESCOPO = """
            let entregas = 0
            %2$s
            fn entregar(item)
              %1$s
              while x() < shelf_x(item) do
                move(east)
                passos = passos + 1
              end
              pick()
              while x() > dock_x() do
                move(west)
                passos = passos + 1
              end
              drop()
              entregas = entregas + 1
              print(passos)
            end
            while entregas < 3 do
              entregar(order(0))
            end
            print(entregas)
            """;

    static final String BUSCAR = """
            let estantes = [2, 4, 6]
            fn buscar(coluna)
              while x() < coluna do move(east) end
              pick()
              while x() > dock_x() do move(west) end
              move(south)
              drop()
              move(north)
            end
            """;

    static final String IR_X = """
            fn ir_x(tx)
              while x() < tx do move(east) end
              while x() > tx do move(west) end
            end
            """;

    static final String FILTRO = """
            let chips = []
            for item in orders() do
              if item == "chip" then
                push(chips, item)
              end
            end
            print(chips)
            """;

    /** c43: %d é o tamanho máximo do lote. */
    static final String CARGA_EXATA = """
            while order_count() > 0 do
              let lote = []
              for item in orders() do
                if len(lote) < %d then
                  push(lote, item)
                end
              end
              for item in lote do
                ir_x(shelf_x(item))
                pick()
              end
              ir_x(dock_x())
              drop()
            end
            """;

    /** c45: cada robô atende um produto, escolhido pelo número dele. */
    static final String EQUIPE = """
            print(robot_id())
            let meu = "chip"
            if robot_id() == 0 then meu = "caixa" end
            fn pedido_meu()
              for item in orders() do
                if item == meu then return true end
              end
              return false
            end
            while true do
              if pedido_meu() then
                ir(shelf_x(meu), shelf_y(meu))
                pick()
                ir(dock_x(), dock_y())
                drop()
              else
                wait()
              end
            end
            """;

    /** Reserva o primeiro pedido sem dono e devolve o item dele, ou nil. */
    static final String RESERVAR = """
            fn reservar()
              for i in 0..order_count() do
                if not claimed(i) and claim(i) then return order(i) end
              end
              return nil
            end
            """;

    static final String RESERVA = RESERVAR + """
            let casa_x = dock_x()
            let casa_y = dock_y()
            while true do
              let item = reservar()
              if item == nil then
                wait()
              else
                ir(shelf_x(item), shelf_y(item))
                pick()
                ir(casa_x, casa_y)
                drop()
              end
            end
            """;

    /** c49: reserva + desvio com can_move; o robô 0 só espera, o 1 desvia e o 2 espera antes de desviar. */
    static final String PICO = RESERVAR + """
            fn desviar(d)
              if d == east or d == west then
                if can_move(north) then move(north)
                elif can_move(south) then move(south)
                else wait() end
              else
                if can_move(east) then move(east)
                elif can_move(west) then move(west)
                else wait() end
              end
            end
            fn passo(d)
              if can_move(d) and move(d) then return true end
              // esperas diferentes: se dois desviarem juntos, continuam frente a frente
              if robot_id() != 1 then wait() end
              if robot_id() != 0 and not can_move(d) then desviar(d) end
              return false
            end
            fn ir(tx, ty)
              while x() != tx or y() != ty do
                if x() < tx then passo(east)
                elif x() > tx then passo(west)
                elif y() < ty then passo(south)
                else passo(north) end
              end
            end
            let casa_x = x()
            let casa_y = y()
            while true do
              let item = reservar()
              if item == nil then
                // sem pedido, volta para a partida: parado na doca, fecharia a entrega dos outros
                if x() == casa_x and y() == casa_y then wait() else ir(casa_x, casa_y) end
              else
                ir(shelf_x(item), shelf_y(item))
                pick()
                ir(dock_x(), dock_y())
                drop()
              end
            end
            """;

    /** Solução de referência de cada contrato: comum + scripts por robô. */
    static Stream<Arguments> solucoes() {
        return Stream.of(
                Arguments.of("c01", "", List.of(rep("move(east)", 4))),
                Arguments.of("c02", "", List.of(rep("move(east)", 2) + "pick()\n" + rep("move(east)", 4))),
                Arguments.of("c03", "", List.of(rep("move(east)", 3) + "pick()\n" + rep("move(east)", 4) + "drop()")),
                Arguments.of("c04", "", List.of(rep("move(east)", 3) + "pick()\n" + rep("move(west)", 6) + "drop()")),
                Arguments.of("c05", "", List.of(rep("move(east)", 2) + "pick()\n" + rep("move(west)", 4)
                        + "drop()\n" + rep("move(east)", 4) + "pick()\n" + rep("move(west)", 4) + "drop()")),
                Arguments.of("c06", "", List.of("let ida = east\nmove(ida)\nmove(ida)\npick()\nmove(ida)\nmove(ida)\ndrop()")),
                Arguments.of("c07", "", List.of("let rumo = north\n" + rep("move(rumo)", 2) + "pick()\nrumo = south\n"
                        + rep("move(rumo)", 4) + "drop()")),
                Arguments.of("c08", "", List.of("print(\"caixa\") print(2) print(2 + 1) print(\"2\" + \"1\")")),
                Arguments.of("c09", "", List.of("""
                        let carga = 0
                        print(carga)
                        move(east)
                        pick()
                        carga = carga + 1
                        print(carga)
                        move(east)
                        drop()
                        carga = carga - 1
                        print(carga)
                        """)),
                Arguments.of("c10", "", List.of("let total = 3 * 4 print(total) print(total / 2)")),
                Arguments.of("c11", "", List.of("""
                        let saldo = 0
                        move(east)
                        pick()
                        move(west)
                        move(west)
                        drop()
                        saldo = saldo + 5 - 2
                        print(saldo)
                        move(east)
                        move(east)
                        pick()
                        move(west)
                        move(west)
                        drop()
                        saldo = saldo + 5 - 2
                        print(saldo)
                        """)),
                Arguments.of("c12", "", List.of("print(can_move(east))")),
                Arguments.of("c13", "", List.of("""
                        if can_move(east) then
                          move(east)
                          move(east)
                          drop()
                        end
                        """)),
                Arguments.of("c14", "", List.of("""
                        let item = order(0)
                        if item == "caixa" then
                          move(east)
                          move(east)
                          pick()
                          move(west)
                          move(west)
                          move(west)
                        else
                          move(east)
                          move(east)
                          move(east)
                          move(east)
                          pick()
                          move(west)
                          move(west)
                          move(west)
                          move(west)
                          move(west)
                        end
                        drop()
                        """)),
                Arguments.of("c15", "", List.of("""
                        let item = order(0)
                        let passos = 2
                        if item == "caixa" then
                          move(east) move(east)
                        elif item == "chip" then
                          move(east) move(east) move(east) move(east)
                        else
                          move(east) move(east) move(east) move(east) move(east) move(east)
                        end
                        pick()
                        if item == "caixa" then
                          move(west) move(west)
                        elif item == "chip" then
                          move(west) move(west) move(west) move(west)
                        else
                          move(west) move(west) move(west) move(west) move(west) move(west)
                        end
                        move(west)
                        drop()
                        """)),
                Arguments.of("c16", "", List.of("""
                        if holding() == nil then
                          move(east)
                          move(east)
                          pick()
                          move(west)
                          move(west)
                        end
                        move(west)
                        drop()
                        """)),
                Arguments.of("c17", "", List.of("""
                        let carga = holding()
                        if can_move(east) and (carga == "caixa" or carga == "chip") then
                          move(east)
                          move(east)
                          drop()
                        end
                        """)),
                Arguments.of("c18", "", List.of("""
                        if holding() == nil then
                          if order(0) == "caixa" then
                            if can_move(north) then
                              move(north) move(north) pick() move(south) move(south)
                            else
                              move(east) move(north) move(north) move(west) pick()
                              move(east) move(south) move(south) move(west)
                            end
                          else
                            move(east) move(east) move(north) move(north) pick()
                            move(south) move(south) move(west) move(west)
                          end
                        end
                        move(west)
                        drop()
                        """)),
                Arguments.of("c19", "", List.of("""
                        let passos = 0
                        while passos < 4 do
                          move(east)
                          passos = passos + 1
                        end
                        drop()
                        print(passos)
                        """)),
                Arguments.of("c20", "", List.of("while true do\n" + rep("move(east)", 3) + "pick()\n"
                        + rep("move(west)", 4) + "drop()\nmove(east)\nend")),
                Arguments.of("c21", "", List.of("while true do\nif order_count() == 0 then\nwait()\nelse\n"
                        + VIAGEM_C21 + "end\nend")),
                Arguments.of("c22", "", List.of("""
                        let item = order(0)
                        let px = x()
                        let py = y()
                        while y() > shelf_y(item) do move(north) end
                        while x() < shelf_x(item) do move(east) end
                        pick()
                        while x() > px do move(west) end
                        while y() < py do move(south) end
                        move(west)
                        drop()
                        """)),
                Arguments.of("c23", "", List.of("""
                        let total = 0
                        let entregas = 0
                        let item = ""
                        while entregas < 2 do
                          item = order(0)
                          while x() < shelf_x(item) do move(east) end
                          pick()
                          while x() > dock_x() do
                            move(west)
                            total = total + 1
                          end
                          drop()
                          entregas = entregas + 1
                        end
                        print(total)
                        """)),
                Arguments.of("c24", "", List.of("""
                        while tick() < 10 do
                          if can_move(north) then
                            break
                          end
                          move(east)
                        end
                        if can_move(north) then
                          while y() > dock_y() do move(north) end
                          while x() > dock_x() do move(west) end
                          drop()
                        end
                        """)),
                Arguments.of("c25", "", List.of(LOOP_C10.formatted(PLANTAO))),
                Arguments.of("c26", "", List.of("""
                        fn entregar()
                          move(east) move(east) move(east)
                          pick()
                          move(west) move(west) move(west) move(west)
                          drop()
                          move(east)
                        end
                        entregar()
                        entregar()
                        """)),
                Arguments.of("c27", "", List.of(ANDAR + "andar(east)\npick()\nandar(west)\ndrop()\n")),
                Arguments.of("c28", "", List.of(IR_C11 + """
                        ir(shelf_x("caixa"), shelf_y("caixa"))
                        pick()
                        ir(dock_x(), dock_y())
                        drop()
                        """)),
                Arguments.of("c29", "", List.of(DISTANCIA + """
                        print(distancia(x(), shelf_x("caixa")))
                        print(distancia(shelf_x("caixa"), dock_x()))
                        """)),
                Arguments.of("c30", "", List.of(ESCOPO.formatted("let passos = 0", ""))),
                Arguments.of("c31", "", List.of(IR_C11 + LOOP_C10.formatted("""
                        ir(shelf_x(item), shelf_y(item))
                        pick()
                        ir(dock_x(), dock_y())
                        drop()"""))),
                Arguments.of("c32", "", List.of(starter("c32").replace("passos = passos + 1\n", "passos = passos + 1\nend\n"))),
                Arguments.of("c33", "", List.of(starter("c33").replace("<=", "<"))),
                Arguments.of("c34", "", List.of(starter("c34").replace("proximo = passos + 1", "passos = passos + 1"))),
                Arguments.of("c35", "", List.of(starter("c35").replace("while entregas < 3 do\n", "while entregas < 3 do\nitem = order(0)\n"))),
                Arguments.of("c36", "", List.of(starter("c36").replace("  let item = order(0)\n", "  while order_count() == 0 do wait() end\n  let item = order(0)\n"))),
                Arguments.of("c44", "", List.of(
                        rep("move(east)", 3) + "pick()\n" + rep("move(east)", 4) + "drop()",
                        rep("move(west)", 3) + "pick()\n" + rep("move(west)", 4) + "drop()")),
                Arguments.of("c45", IR_C11 + EQUIPE, List.of("", "")),
                Arguments.of("c48", IR_C11 + RESERVA, List.of("", "")),
                Arguments.of("c49", PICO, List.of("", "", "")),
                Arguments.of("c47", TRANSITO.formatted("""
                        if robot_id() == 0 then
                            wait()
                          elif not move(north) then
                            move(south)
                          end"""), List.of("", "")),
                Arguments.of("c37", "", List.of(BUSCAR + "buscar(estantes[0])\nbuscar(estantes[2])\n")),
                Arguments.of("c38", "", List.of(BUSCAR + """
                        estantes[1] = 5
                        print(estantes[0])
                        print(estantes[1])
                        print(estantes[2])
                        buscar(estantes[1])
                        """)),
                Arguments.of("c39", "", List.of(IR_C11 + """
                        let estantes = [2, 4, 6, 8]
                        let i = 0
                        while i < len(estantes) do
                          ir(estantes[i], 1)
                          pick()
                          ir(dock_x(), dock_y())
                          drop()
                          i = i + 1
                        end
                        """)),
                Arguments.of("c40", "", List.of(IR_X + """
                        for item in orders() do
                          print(item)
                        end
                        while order_count() > 0 do
                          let item = order(0)
                          ir_x(shelf_x(item))
                          pick()
                          ir_x(dock_x())
                          drop()
                        end
                        """)),
                Arguments.of("c41", "", List.of(IR_X + """
                        while order_count() > 0 do
                          let n = order_count()
                          if n > 3 then n = 3 end
                          ir_x(shelf_x("caixa"))
                          for i in 0..n do pick() end
                          ir_x(dock_x())
                          drop()
                        end
                        """)),
                Arguments.of("c42", "", List.of(FILTRO)),
                Arguments.of("c43", "", List.of(IR_X + CARGA_EXATA.formatted(3))),
                Arguments.of("c46", IR_C11 + """
                        let produtos = ["caixa", "chip", "tela", "bateria"]
                        let meus = []
                        let vez = 0
                        for p in produtos do
                          if vez == robot_id() then push(meus, p) end
                          vez = vez + 1
                          if vez == robot_count() then vez = 0 end
                        end
                        fn meu_pedido()
                          for item in orders() do
                            for m in meus do
                              if item == m then return item end
                            end
                          end
                          return nil
                        end
                        while true do
                          let item = meu_pedido()
                          if item == nil then
                            wait()
                          else
                            ir(shelf_x(item), shelf_y(item))
                            pick()
                            ir(dock_x(), dock_y())
                            drop()
                          end
                        end
                        """, List.of("", "", "")),
                Arguments.of("c50", "", List.of(PROCURAR)),
                Arguments.of("c51", "", List.of(MAIS_PERTO)),
                Arguments.of("c52", "", List.of(ORDENAR)),
                Arguments.of("c53", "", List.of(DESFAZER)),
                Arguments.of("c54", "", List.of(CHEGADA)),
                Arguments.of("c55", "", List.of(DESPACHOS)),
                Arguments.of("c56", "", List.of(PISO)),
                Arguments.of("c57", "", List.of(VIZINHAS + "print(vizinhas(x(), y()))\nprint(vizinhas(dock_x(), dock_y()))\n")),
                Arguments.of("c58", "", List.of(TINTA)),
                Arguments.of("c59", "", List.of(ONDAS + """
                        let dist = ondas(dock_x(), dock_y())
                        print(dist[dock_y()][dock_x()])
                        print(dist[y()][x()])
                        print(dist[shelf_y("caixa")][shelf_x("caixa")])
                        print(dist[shelf_y("chip")][shelf_x("chip")])
                        """)),
                Arguments.of("c60", "", List.of(LABIRINTO)));
    }

    static final String PROCURAR = """
            fn procurar(lista, alvo)
              for i in 0..len(lista) do
                if lista[i] == alvo then return i end
              end
              return nil
            end
            print(procurar(orders(), "chip"))
            """;

    static final String MAIS_PERTO = DISTANCIA + """
            let fila = orders()
            let melhor = 0
            let menor = distancia(x(), shelf_x(fila[0]))
            for i in 0..len(fila) do
              let d = distancia(x(), shelf_x(fila[i]))
              if d < menor then
                menor = d
                melhor = i
              end
            end
            print(melhor)
            print(menor)
            """;

    static final String ORDENAR = """
            let rota = []
            for item in orders() do push(rota, shelf_x(item)) end
            for i in 0..len(rota) do
              let menor = i
              for j in i..len(rota) do
                if rota[j] < rota[menor] then menor = j end
              end
              let guardado = rota[i]
              rota[i] = rota[menor]
              rota[menor] = guardado
            end
            print(rota)
            """;

    static final String DESFAZER = """
            let pilha = []
            while x() != shelf_x("caixa") or y() != shelf_y("caixa") do
              if can_move(north) then
                move(north)
                push(pilha, south)
              else
                move(east)
                push(pilha, west)
              end
            end
            pick()
            while len(pilha) > 0 do move(pop(pilha)) end
            move(west)
            drop()
            """;

    static final String CHEGADA = IR_X + """
            let fila = []
            while true do
              if len(fila) == 0 then
                for item in orders() do push(fila, item) end
              end
              if len(fila) == 0 then
                wait()
              else
                let item = remove(fila, 0)
                ir_x(shelf_x(item))
                pick()
                ir_x(dock_x())
                drop()
              end
            end
            """;

    static final String DESPACHOS = IR_X + DISTANCIA + """
            fn passos(rota)
              let aqui = dock_x()
              let total = 0
              for item in rota do
                total = total + distancia(aqui, shelf_x(item))
                aqui = shelf_x(item)
              end
              return total + distancia(aqui, dock_x())
            end
            fn mais_perto(lista, aqui)
              let melhor = 0
              for i in 0..len(lista) do
                if distancia(aqui, shelf_x(lista[i])) < distancia(aqui, shelf_x(lista[melhor])) then
                  melhor = i
                end
              end
              return melhor
            end
            fn proxima()
              let resta = orders()
              let rota = []
              let aqui = dock_x()
              while len(resta) > 0 do
                let item = remove(resta, mais_perto(resta, aqui))
                push(rota, item)
                aqui = shelf_x(item)
              end
              return rota
            end
            let rota = proxima()
            print(orders())
            print(passos(orders()))
            print(rota)
            print(passos(rota))
            for item in rota do
              ir_x(shelf_x(item))
              pick()
            end
            ir_x(dock_x())
            drop()
            """;

    /** c16: busca até %d pedidos por viagem com a caçamba. */
    static final String LOTE_C16 = """
            while true do
              if order_count() == 0 then
                wait()
              else
                let n = 0
                for item in orders() do
                  if n == %d then break end
                  ir(shelf_x(item), shelf_y(item))
                  pick()
                  n = n + 1
                end
                ir(dock_x(), dock_y())
                drop()
              end
            end
            """;

    static final String PISO = """
            let mapa = []
            for cy in 0..height() do
              let linha = []
              for cx in 0..width() do
                if wall(cx, cy) then push(linha, 1) else push(linha, 0) end
              end
              push(mapa, linha)
            end
            for linha in mapa do print(linha) end
            print(mapa[0][0])
            print(mapa[y()][x()])
            print(mapa[1][3])
            """;

    static final String VIZINHAS = """
            fn vizinhas(cx, cy)
              let livres = []
              for d in [[0, -1], [0, 1], [-1, 0], [1, 0]] do
                let nx = cx + d[0]
                let ny = cy + d[1]
                if not wall(nx, ny) then push(livres, [nx, ny]) end
              end
              return livres
            end
            fn matriz(valor)
              let linhas = []
              for cy in 0..height() do
                let linha = []
                for cx in 0..width() do push(linha, valor) end
                push(linhas, linha)
              end
              return linhas
            end
            """;

    static final String TINTA = VIZINHAS + """
            let visto = matriz(false)
            let fila = [[dock_x(), dock_y()]]
            visto[dock_y()][dock_x()] = true
            let total = 0
            while len(fila) > 0 do
              let casa = remove(fila, 0)
              total = total + 1
              for v in vizinhas(casa[0], casa[1]) do
                if not visto[v[1]][v[0]] then
                  visto[v[1]][v[0]] = true
                  push(fila, v)
                end
              end
            end
            print(total)
            """;

    /** c59: busca em largura a partir do alvo. */
    static final String ONDAS = VIZINHAS + """
            fn ondas(tx, ty)
              let dist = matriz(-1)
              dist[ty][tx] = 0
              let fila = [[tx, ty]]
              while len(fila) > 0 do
                let casa = remove(fila, 0)
                for v in vizinhas(casa[0], casa[1]) do
                  if dist[v[1]][v[0]] == -1 then
                    dist[v[1]][v[0]] = dist[casa[1]][casa[0]] + 1
                    push(fila, v)
                  end
                end
              end
              return dist
            end
            """;

    /** c60: o robô anda sempre para uma vizinha um passo mais perto do alvo. */
    static final String LABIRINTO = ONDAS + """
            fn perto(dist, nx, ny)
              return not wall(nx, ny) and dist[ny][nx] == dist[y()][x()] - 1
            end
            fn ir(tx, ty)
              let dist = ondas(tx, ty)
              while x() != tx or y() != ty do
                if perto(dist, x() + 1, y()) then move(east)
                elif perto(dist, x() - 1, y()) then move(west)
                elif perto(dist, x(), y() + 1) then move(south)
                else move(north) end
              end
            end
            """ + LOOP_C10.formatted("""
            ir(shelf_x(item), shelf_y(item))
            pick()
            ir(dock_x(), dock_y())
            drop()""");

    @Test
    void listasSaoNecessariasQuandoCadaEstanteTemUmaCaixa() {
        RunResult result = play("c39", "", List.of(IR_C11 + LOOP_C10.formatted("""
                ir(shelf_x(item), shelf_y(item))
                pick()
                ir(dock_x(), dock_y())
                drop()""")));
        assertThat(result.delivered()).isLessThan(result.totalOrders());
    }

    @Test
    void tresRobosAtrasDoMesmoPedidoSeAtrapalham() {
        String todos = IR_C11 + LOOP_C10.formatted("""
                ir(shelf_x(item), shelf_y(item))
                pick()
                ir(dock_x(), dock_y())
                drop()""");
        RunResult result = play("c46", todos, List.of("", "", ""));
        assertThat(result.delivered()).isLessThan(result.totalOrders());
    }

    @Test
    void andarNaDirecaoDoAlvoPrendeORoboNoLabirinto() {
        String reto = DESVIO + LOOP_C10.formatted("ir(shelf_x(item), shelf_y(item)) pick() ir(dock_x(), dock_y()) drop()");
        for (int i = 0; i < Curriculum.find("c60").orElseThrow().caseCount(); i++) {
            RunResult result = play("c60", "", List.of(reto), i);
            assertThat(result.delivered()).as("caso %d", i + 1).isLessThan(result.totalOrders());
        }
    }

    @Test
    void matrizEVizinhosExigemLinhaAntesDaColuna() {
        assertThat(firstFailure("c56", "", List.of(PISO.replace("mapa[y()][x()]", "mapa[x()][y()]")))).startsWith("caso 1");
        assertThat(firstFailure("c56", "", List.of(PISO.replace("mapa[1][3]", "mapa[3][1]")))).startsWith("caso 1");
        // a mesma lista em todas as linhas
        String mesmaLista = PISO.replace("  let linha = []\n", "").replace("let mapa = []", "let mapa = []\nlet linha = []");
        assertThat(firstFailure("c56", "", List.of(mesmaLista))).startsWith("caso 1");
        String respostaFixa = "for l in 0..5 do print(0) end";
        assertThat(firstFailure("c56", "", List.of(respostaFixa))).startsWith("caso 1");

        String vizinhas = solution("c57").get(1);
        assertThat(firstFailure("c57", "", List.of(vizinhas.replace("if not wall(nx, ny) then push(livres, [nx, ny]) end",
                "push(livres, [nx, ny])")))).startsWith("caso 1");
        // trocar o sentido de y inverte cima e baixo
        assertThat(firstFailure("c57", "", List.of(vizinhas.replace("[[0, -1], [0, 1]", "[[0, 1], [0, -1]")))).startsWith("caso 1");
        // uma matriz própria, sem conferir os limites, quebra na borda do segundo galpão
        String semLimites = PISO.substring(0, PISO.indexOf("for linha in mapa")) + vizinhas.replace("not wall(nx, ny)", "mapa[ny][nx] == 0");
        assertThat(firstFailure("c57", "", List.of(semLimites))).startsWith("caso 2");
    }

    @Test
    void tintaContaCadaCasaAlcancavelUmaVez() {
        // contar todas as casas livres inclui as isoladas
        String todas = """
                let total = 0
                for cy in 0..height() do
                  for cx in 0..width() do
                    if not wall(cx, cy) then total = total + 1 end
                  end
                end
                print(total)
                """;
        assertThat(firstFailure("c58", "", List.of(todas))).startsWith("caso 1");
        // marcar só ao sair da fila conta duas vezes a casa que fecha o círculo
        String marcaTarde = TINTA.replace("      visto[v[1]][v[0]] = true\n", "")
                .replace("total = total + 1", "total = total + 1\n  visto[casa[1]][casa[0]] = true");
        assertThat(marcaTarde).isNotEqualTo(TINTA);
        assertThat(firstFailure("c58", "", List.of(marcaTarde))).startsWith("caso 1");
        assertThat(firstFailure("c58", "", List.of("print(10)"))).startsWith("caso 2");
    }

    @Test
    void ondasPrecisamDaFilaEDoContorno() {
        String ondas = solution("c59").get(1);
        String linhaReta = DISTANCIA + """
                print(0)
                print(distancia(dock_x(), x()) + distancia(dock_y(), y()))
                print(distancia(dock_x(), shelf_x("caixa")) + distancia(dock_y(), shelf_y("caixa")))
                print(-1)
                """;
        assertThat(firstFailure("c59", "", List.of(linhaReta))).startsWith("caso 1");
        // com pilha no lugar da fila, a primeira distância não é a menor
        assertThat(firstFailure("c59", "", List.of(ondas.replace("remove(fila, 0)", "pop(fila)")))).isNotNull();
        assertThat(firstFailure("c59", "", List.of("print(0) print(1) print(6) print(-1)"))).startsWith("caso 2");
    }

    @Test
    void labirintoComUmPedidoExigeOMenorCaminho() {
        Contract c = Curriculum.find("c60").orElseThrow();
        assertThat(Contract.shortestDelivery(c.scenario(2))).isEqualTo(19);
        // a busca em profundidade entrega tudo, mas dá voltas
        String comPilha = LABIRINTO.replace("remove(fila, 0)", "pop(fila)");
        assertThat(firstFailure("c60", "", List.of(comPilha))).startsWith("caso 3").contains("passos", "19");
        // esperar não conta como passo; andar à toa conta
        assertThat(firstFailure("c60", "", List.of("wait() wait()\n" + LABIRINTO))).isNull();
        assertThat(firstFailure("c60", "", List.of("if order_count() == 1 then move(east) move(west) end\n" + LABIRINTO))).startsWith("caso 3").contains("21");
        // refazer a busca a cada passo é desperdício, mas cabe no limite de operações
        String refaz = LABIRINTO.replace("while x() != tx or y() != ty do", "while x() != tx or y() != ty do\n    dist = ondas(tx, ty)");
        assertThat(firstFailure("c60", "", List.of(refaz))).isNull();
        // desafio extra: guardar o mapa de distâncias da doca
        String reaproveita = LABIRINTO.replace("fn ir(tx, ty)\n  let dist = ondas(tx, ty)", "let da_doca = ondas(dock_x(), dock_y())\nfn ir(tx, ty, dist)")
                .replace("ir(shelf_x(item), shelf_y(item))", "ir(shelf_x(item), shelf_y(item), ondas(shelf_x(item), shelf_y(item)))")
                .replace("ir(dock_x(), dock_y())\n", "ir(dock_x(), dock_y(), da_doca)\n");
        assertThat(firstFailure("c60", "", List.of(reaproveita))).isNull();
    }

    /** O que a V20 faz com quem concluiu Caminho mais curto: as aulas contam, o chefão não. */
    @Test
    void quemConcluiuOProvisorioSoTemOChefaoPendente() {
        Set<String> done = before("c60");
        assertThat(Curriculum.current(done)).map(Contract::id).contains("c60");
        assertThat(Curriculum.learned(done)).contains("wall", "width", "height");
    }

    /** c14: anda na horizontal primeiro; %s decide o que fazer quando move() é bloqueado. */
    static final String TRANSITO = """
            fn passo(d)
              if move(d) then return true end
              %s
              return false
            end
            fn ir(tx, ty)
              while x() != tx or y() != ty do
                if x() < tx then passo(east)
                elif x() > tx then passo(west)
                elif y() < ty then passo(south)
                else passo(north) end
              end
            end
            while true do
              if order_count() == 0 then
                wait()
              else
                ir(shelf_x("caixa"), shelf_y("caixa"))
                pick()
                ir(dock_x(), dock_y())
                drop()
              end
            end
            """;

    @Test
    void semPrioridadeOsRobosTravam() {
        RunResult result = play("c47", TRANSITO.formatted("wait()"), List.of("", ""));
        assertThat(result.delivered()).isLessThan(result.totalOrders());
    }

    static String starter(String id) {
        return Curriculum.find(id).orElseThrow().starter();
    }

    /** Solução de referência de um contrato: [comum, robô 0, robô 1...]. */
    public static List<String> solution(String id) {
        Arguments args = solucoes().filter(a -> a.get()[0].equals(id)).findFirst().orElseThrow();
        List<String> all = new java.util.ArrayList<>();
        all.add((String) args.get()[1]);
        @SuppressWarnings("unchecked") List<String> robots = (List<String>) args.get()[2];
        all.addAll(robots);
        return all;
    }

    /** Contratos concluídos antes deste: o jogador sabe exatamente o que foi ensinado até aqui. */
    static Set<String> before(String id) {
        Set<String> done = new HashSet<>();
        for (Contract c : Curriculum.all()) {
            if (c.id().equals(id)) {
                break;
            }
            done.add(c.id());
        }
        return done;
    }

    static RunResult play(String id, String common, List<String> robots) {
        return play(id, common, robots, 0);
    }

    static RunResult play(String id, String common, List<String> robots, int caseIndex) {
        Contract contract = Curriculum.find(id).orElseThrow();
        Set<String> done = before(id);
        Scenario scenario = contract.scenario(caseIndex);
        FleetProgram fleet = FleetProgram.compile(common, robots, scenario.floor().robotStarts().size(),
                Simulation.natives(contract.modules(), Curriculum.refusal(done)), Curriculum.vocabulary(done));
        return Simulation.run(scenario, fleet, SimulationLimits.DEFAULT, contract.modules());
    }

    /** O primeiro caso que o código não resolve (índice e motivo), ou nulo se resolve todos. */
    static String firstFailure(String id, String common, List<String> robots) {
        Contract contract = Curriculum.find(id).orElseThrow();
        for (int i = 0; i < contract.caseCount(); i++) {
            String failure = contract.failure(play(id, common, robots, i), i);
            if (failure != null) {
                return "caso " + (i + 1) + ": " + failure;
            }
        }
        return null;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("solucoes")
    void todoContratoTemSolucaoSoComOQueFoiEnsinado(String id, String common, List<String> robots) {
        RunResult result = play(id, common, robots);
        assertThat(result.status()).as(result.message()).isEqualTo(RunResult.Status.FINISHED);
        assertThat(firstFailure(id, common, robots)).as("%s: %s", id, result.logs()).isNull();
    }

    @Test
    void decisoesPrecisamFuncionarEmTodosOsMapas() {
        // sem if, o mesmo caminho serve para um mapa e falha no outro
        assertThat(firstFailure("c12", "", List.of("print(true)"))).startsWith("caso 2");
        assertThat(firstFailure("c13", "", List.of("move(east) move(east) drop()"))).startsWith("caso 2");
        String soCaixa = "move(east) move(east) pick() move(west) move(west) move(west) drop()";
        assertThat(firstFailure("c14", "", List.of(soCaixa))).startsWith("caso 2");
        String soCaixaEChip = """
                let item = order(0)
                if item == "caixa" then
                  move(east) move(east) pick() move(west) move(west) move(west)
                else
                  move(east) move(east) move(east) move(east) pick()
                  move(west) move(west) move(west) move(west) move(west)
                end
                drop()
                """;
        assertThat(firstFailure("c15", "", List.of(soCaixaEChip))).startsWith("caso 3");
        String sempreBusca = "move(east) move(east) pick() move(west) move(west) move(west) drop()";
        assertThat(firstFailure("c16", "", List.of(sempreBusca))).startsWith("caso 2");
        String qualquerCarga = "if can_move(east) and holding() != nil then move(east) move(east) drop() end";
        assertThat(firstFailure("c17", "", List.of(qualquerCarga))).startsWith("caso 4");
        String semDesvio = """
                if holding() == nil then
                  if order(0) == "caixa" then
                    move(north) move(north) pick() move(south) move(south)
                  else
                    move(east) move(east) move(north) move(north) pick()
                    move(south) move(south) move(west) move(west)
                  end
                end
                move(west)
                drop()
                """;
        assertThat(firstFailure("c18", "", List.of(semDesvio))).startsWith("caso 2");
    }

    @Test
    void automacaoPrecisaFuncionarEmTodosOsMapas() {
        // sem esperar, a segunda viagem chega antes do pedido
        assertThat(firstFailure("c21", "", List.of("while true do\n" + VIAGEM_C21 + "end"))).startsWith("caso 1");
        // contar casas só serve para o primeiro mapa
        String casasContadas = "move(north) move(north) move(east) move(east) pick() "
                + "move(west) move(west) move(south) move(south) move(west) drop()";
        assertThat(firstFailure("c22", "", List.of(casasContadas))).startsWith("caso 2");
        // uma resposta fixa não acompanha o outro mapa
        String somaFixa = solution("c23").get(1).replace("print(total)", "print(8)");
        assertThat(firstFailure("c23", "", List.of(somaFixa))).startsWith("caso 2");
        // sem limite, a busca passa do fim do turno
        String semLimite = solution("c24").get(1).replace("tick() < 10", "can_move(east)");
        assertThat(firstFailure("c24", "", List.of(semLimite))).startsWith("caso 2").contains("terminar");
        String semOlhar = solution("c24").get(1).replace("tick() < 10", "true");
        assertThat(firstFailure("c24", "", List.of(semOlhar))).startsWith("caso 2");
        // só andar para leste não alcança a estante à esquerda
        String soLeste = LOOP_C10.formatted(PLANTAO.replace("while x() > shelf_x(item) do move(west) end", ""));
        assertThat(firstFailure("c25", "", List.of(soLeste))).startsWith("caso 2");
    }

    @Test
    void funcoesPrecisamFuncionarEmTodosOsMapas() {
        // passos contados só servem para o corredor curto
        String contado = "fn ida() move(east) move(east) move(east) move(east) end\n"
                + "fn volta() move(west) move(west) move(west) move(west) move(west) end\nida() pick() volta() drop()";
        assertThat(firstFailure("c27", "", List.of(contado))).startsWith("caso 2");
        String fixo = "move(north) move(north) move(east) move(east) pick() move(west) move(west) "
                + "move(south) move(south) move(south) drop()";
        assertThat(firstFailure("c28", "", List.of(fixo))).startsWith("caso 2");
        // sem o if, a distância fica negativa quando a estante está à esquerda
        String semSinal = "fn distancia(a, b)\n  return b - a\nend\n"
                + "print(distancia(x(), shelf_x(\"caixa\")))\nprint(distancia(shelf_x(\"caixa\"), dock_x()))";
        assertThat(firstFailure("c29", "", List.of(semSinal))).startsWith("caso 2");
        assertThat(firstFailure("c29", "", List.of("print(3) print(2)"))).startsWith("caso 2");
        // um contador global não recomeça a cada viagem
        assertThat(firstFailure("c30", "", List.of(ESCOPO.formatted("", "let passos = 0")))).startsWith("caso 1");
        // sem andar para oeste, o robô não volta à doca
        String soLeste = IR_C11.replace("while x() > tx do move(west) end", "") + LOOP_C10.formatted("""
                ir(shelf_x(item), shelf_y(item))
                pick()
                ir(dock_x(), dock_y())
                drop()""");
        assertThat(firstFailure("c31", "", List.of(soLeste))).isNotNull();
    }

    @Test
    void contratosDeErroComecamComCodigoQueFalha() {
        for (Contract c : Curriculum.all()) {
            if (!Curriculum.startsBroken(c)) continue;
            // a solução de referência é o código inicial com uma correção pequena
            assertThat(solution(c.id()).get(1)).as(c.id()).isNotEqualTo(c.starter());
            String failure;
            try {
                failure = firstFailure(c.id(), "", List.of(c.starter()));
            } catch (CompileException e) {
                failure = "não compila: " + e.getMessage();
            }
            assertThat(failure).as(c.id()).isNotNull();
        }
        assertThatThrownBy(() -> play("c32", "", List.of(starter("c32")))).isInstanceOf(CompileException.class);
        assertThat(firstFailure("c33", "", List.of(starter("c33")))).startsWith("caso 1").contains("pick()");
        // o código sugerido funciona quando todos os pedidos chegam logo e falha com chegada tardia
        assertThat(firstFailure("c36", "", List.of(starter("c36")))).startsWith("caso 2");
    }

    @Test
    void dadosPrecisamFuncionarEmTodosOsMapas() {
        // shelf_x sempre aponta a primeira estante de caixa, que esvazia na primeira viagem
        String semLista = BUSCAR + "buscar(shelf_x(\"caixa\"))\nbuscar(shelf_x(\"caixa\"))\n";
        assertThat(firstFailure("c37", "", List.of(semLista))).isNotNull();
        // sem a atualização o robô vai à coluna antiga
        String semTroca = BUSCAR + "print(2) print(5) print(6)\nbuscar(estantes[1])\n";
        assertThat(firstFailure("c38", "", List.of(semTroca))).isNotNull();
        // uma fila escrita à mão só vale para o primeiro mapa
        String filaFixa = solution("c40").get(1).replace("for item in orders() do\n  print(item)\nend",
                "print(\"caixa\") print(\"chip\") print(\"caixa\")");
        assertThat(firstFailure("c40", "", List.of(filaFixa))).startsWith("caso 2");
        // pegar sempre 3 deixa sobra na última viagem
        String sempreTres = solution("c41").get(1).replace("for i in 0..n do", "for i in 0..3 do");
        assertThat(firstFailure("c41", "", List.of(sempreTres))).startsWith("caso 1").contains("Sobrou");
        // sem o if, a lista leva todos os pedidos
        assertThat(firstFailure("c42", "", List.of(FILTRO.replace("item == \"chip\"", "true")))).startsWith("caso 1");
        // lote maior que a caçamba: o pick extra falha
        assertThat(firstFailure("c43", "", List.of(IR_X + CARGA_EXATA.formatted(4)))).isNotNull();
    }

    @Test
    void exemplosRodamComOVocabularioDaAula() {
        for (Contract c : Curriculum.all()) {
            RunResult result = play(c.id(), c.example(), List.of(""));
            assertThat(result.status()).as("%s: %s", c.id(), result.message())
                    .isEqualTo(RunResult.Status.FINISHED);
        }
    }

    @Test
    void atividadesDeConsoleExigemValoresNaHoraCerta() {
        for (String id : List.of("c08", "c10")) {
            assertThat(Curriculum.find(id).orElseThrow().completed(play(id, "", List.of("print(0)")))).isFalse();
        }
        var carga = Curriculum.find("c09").orElseThrow();
        var cedo = play(carga.id(), "", List.of("print(0) print(1) print(0) move(east) pick() move(east) drop()"));
        assertThat(cedo.delivered()).isOne();
        assertThat(carga.completed(cedo)).isFalse();
        var chefe = Curriculum.find("c11").orElseThrow();
        var atrasado = solution(chefe.id()).get(1).replace("print(saldo)", "") + "print(3) print(6)";
        assertThat(chefe.completed(play(chefe.id(), "", List.of(atrasado)))).isFalse();
    }

    @Test
    void primeiroContratoSoConheceMoveEEast() {
        assertThatThrownBy(() -> play("c01", "", List.of("move(north)")))
                .isInstanceOf(CompileException.class)
                .hasMessageContaining("'north' ainda não foi ensinado")
                .hasMessageContaining("contrato 7");
        assertThatThrownBy(() -> play("c01", "", List.of("pick()")))
                .hasMessageContaining("'pick' ainda não foi ensinado");
        assertThatThrownBy(() -> play("c01", "", List.of("while true do move(east) end")))
                .hasMessageContaining("'while' ainda não foi ensinado")
                .hasMessageContaining("Até a marca");
    }

    @Test
    void codigoDoContratoAnteriorNaoBastaParaEsperarPedidos() {
        assertThat(firstFailure("c21", "", List.of("while true do\n" + VIAGEM_C21 + "end"))).isNotNull();
    }

    @Test
    void coordenarRobosExigeAEquipeInteira() {
        // R1 sem código: metade do serviço fica por fazer
        assertThat(firstFailure("c44", "", List.of(solution("c44").get(1), ""))).isNotNull();
        // um robô só atende a fila toda
        String soUm = "if robot_id() == 0 then\n%s\nend\n";
        String filaToda = LOOP_C10.formatted("""
                ir(shelf_x(item), shelf_y(item))
                pick()
                ir(dock_x(), dock_y())
                drop()""");
        assertThat(firstFailure("c45", IR_C11 + "print(robot_id())\n" + soUm.formatted(filaToda), List.of("", "")))
                .isNotNull();
        String semNumero = EQUIPE.replace("print(robot_id())", "");
        assertThat(firstFailure("c45", IR_C11 + semNumero, List.of("", ""))).contains("imprimir");
    }

    @Test
    void pedidoDisputadoPrecisaDeReserva() {
        String tarefa = """
                ir(shelf_x("caixa"), shelf_y("caixa"))
                pick()
                ir(casa_x, casa_y)
                drop()""";
        String casa = IR_C11 + "let casa_x = dock_x()\nlet casa_y = dock_y()\n";
        // sem reserva os dois buscam a mesma caixa
        String semReserva = casa + LOOP_C10.formatted(tarefa);
        assertThat(firstFailure("c48", semReserva, List.of("", ""))).startsWith("caso 1").contains("claim");
        // só o robô 0 trabalha: serve para um pedido, mas não vence a fila do segundo mapa
        String soUm = casa + "if robot_id() == 0 then\n" + LOOP_C10.formatted(tarefa) + "end\n";
        assertThat(firstFailure("c48", soUm, List.of("", ""))).startsWith("caso 2");
        // cada robô olha uma posição fixa da fila: as posições andam quando um pedido sai
        String porPosicao = casa + """
                while true do
                  if order_count() > robot_id() then
                    %s
                  else
                    wait()
                  end
                end
                """.formatted(tarefa);
        assertThat(firstFailure("c48", porPosicao, List.of("", ""))).startsWith("caso 2");
    }

    @Test
    void horaDoPicoPedeReservaTodosOsRobosEAsDuasDocas() {
        String semReserva = PICO.replace("if not claimed(i) and claim(i) then return order(i) end", "return order(i)");
        assertThat(firstFailure("c49", semReserva, List.of("", "", ""))).isNotNull();
        String soUm = PICO.replace("let item = reservar()", "let item = nil\nif robot_id() == 0 then item = reservar() end");
        assertThat(firstFailure("c49", soUm, List.of("", "", ""))).isNotNull();
        String umaDoca = PICO.replace("ir(dock_x(), dock_y())", "ir(1, dock_y())");
        assertThat(firstFailure("c49", umaDoca, List.of("", "", ""))).startsWith("caso 1").contains("docas");
    }

    @Test
    void algoritmosPrecisamFuncionarEmTodosOsMapas() {
        // sem parar no primeiro achado, fica o último
        String ultimo = """
                let achado = nil
                let fila = orders()
                for i in 0..len(fila) do
                  if fila[i] == "chip" then achado = i end
                end
                print(achado)
                """;
        assertThat(firstFailure("c50", "", List.of(ultimo))).startsWith("caso 1");
        // return nil dentro do laço desiste no primeiro item diferente
        String desiste = PROCURAR.replace("then return i end", "then return i end\nreturn nil");
        assertThat(firstFailure("c50", "", List.of(desiste))).startsWith("caso 1");
        assertThat(firstFailure("c50", "", List.of("print(1)"))).startsWith("caso 2");
        // com <=, o empate fica com o último
        assertThat(firstFailure("c51", "", List.of(MAIS_PERTO.replace("d < menor", "d <= menor")))).startsWith("caso 1");
        assertThat(firstFailure("c51", "", List.of("print(1) print(3)"))).startsWith("caso 2");
        // uma passada só deixa o resto fora de ordem; sem a variável extra, um valor some
        assertThat(firstFailure("c52", "", List.of(ORDENAR.replace("for i in 0..len(rota)", "for i in 0..1")))).startsWith("caso 1");
        assertThat(firstFailure("c52", "", List.of(ORDENAR.replace("rota[menor] = guardado", "rota[menor] = rota[i]")))).startsWith("caso 1");
        assertThat(firstFailure("c52", "", List.of("print([2, 4, 6, 6])"))).startsWith("caso 2");
    }

    @Test
    void pilhaEFilaExigemAOrdemCerta() {
        // um passo a mais na volta entrega, mas não desfaz a ida
        String comDesvio = DESFAZER.replace("while len(pilha) > 0 do move(pop(pilha)) end",
                "move(south) move(east) move(west) move(west) move(west)");
        assertThat(firstFailure("c53", "", List.of(comDesvio))).startsWith("caso 1").contains("inversa");
        // descer sempre que der cai num desvio do segundo mapa
        String outroCaminho = DESFAZER.replace("while len(pilha) > 0 do move(pop(pilha)) end",
                "while y() < dock_y() do move(south) end while x() > dock_x() + 1 do move(west) end");
        assertThat(firstFailure("c53", "", List.of(outroCaminho))).startsWith("caso 2");
        // tirar do início da lista repete a ida na ordem errada
        String comoFila = DESFAZER.replace("move(pop(pilha))", "let d = pilha[0] for i in 1..len(pilha) do pilha[i - 1] = pilha[i] end pop(pilha) move(d)");
        assertThat(firstFailure("c53", "", List.of(comoFila))).startsWith("caso 1");
        // pop atende quem chegou por último
        assertThat(firstFailure("c54", "", List.of(CHEGADA.replace("remove(fila, 0)", "pop(fila)"))))
                .startsWith("caso 1").contains("ordem de chegada");
        // a solução com order(0) também respeita a chegada
        assertThat(firstFailure("c54", "", List.of(IR_X + LOOP_C10.formatted(
                "ir_x(shelf_x(item)) pick() ir_x(dock_x()) drop()")))).isNull();
    }

    @Test
    void doisDespachosComparaAsRotasEntregando() {
        // sem somar a volta à doca
        assertThat(firstFailure("c55", "", List.of(DESPACHOS.replace("return total + distancia(aqui, dock_x())", "return total"))))
                .startsWith("caso 1");
        // mais perto da doca, e não de onde o robô estaria
        assertThat(firstFailure("c55", "", List.of(DESPACHOS.replace("aqui = shelf_x(item)\n  end\n  return rota", "end\n  return rota"))))
                .isNotNull();
        // só calcular não basta
        String soConsole = DESPACHOS.substring(0, DESPACHOS.lastIndexOf("for item in rota do"));
        assertThat(firstFailure("c55", "", List.of(soConsole))).isNotNull();
    }

    @Test
    void palavraQueMudouDeContratoContinuaComQuemJaUsava() {
        // a V19 guarda pop para quem concluiu o c46, que o ensinava antes do c53
        Set<String> done = before("c47");
        assertThat(Curriculum.learned(done)).doesNotContain("pop");
        assertThat(Curriculum.refusal(done).apply("pop")).contains("contrato 53");
        assertThat(Curriculum.learned(done, Set.of("pop"))).contains("pop", "push").doesNotContain("remove");
        assertThat(Curriculum.refusal(done, Set.of("pop")).apply("pop")).isNull();
        assertThat(Curriculum.vocabulary(done, Set.of("pop")).refusal("pop")).isNull();
    }

    @Test
    void reservaSoEhEmprestadaNoCapituloQueAEnsina() {
        for (Contract c : Curriculum.all()) {
            boolean emprestado = c.id().equals("c48") || c.id().equals("c49");
            assertThat(c.modules()).as(c.id()).isEqualTo(emprestado ? Set.of("despacho") : Set.of());
        }
        assertThatThrownBy(() -> play("c56", "", List.of("print(claimed(0))")))
                .isInstanceOf(CompileException.class).hasMessageContaining("Central de despacho");
    }

    @Test
    void quemConcluiuDoisRobosContinuaUsandoRobotCount() {
        // a V18 concede c44 e c45 a quem fez a aula antiga, que ensinava robot_id e robot_count
        Set<String> done = before("c44");
        done.addAll(List.of("c44", "c45"));
        var natives = Simulation.natives(Set.of(), Curriculum.refusal(done));
        FleetProgram.compile("print(robot_id()) print(robot_count())", List.of(""), 1, natives, Curriculum.vocabulary(done));
        assertThat(Curriculum.learned(Set.of("c44", "c45"))).contains("robot_id", "robot_count");
    }

    @Test
    void cadaPalavraEhEnsinadaUmaVez() {
        assertThat(Curriculum.syllabus()).doesNotHaveDuplicates()
                .contains("move", "while", "if", "let", "fn", "robot_id");
        assertThat(Curriculum.learned(Set.of())).containsExactlyInAnyOrder("move", "east");
    }

    @Test
    void arvoreSoExigeContratosQueExistem() {
        for (Upgrade u : UpgradeCatalog.all()) {
            for (String r : u.requires()) {
                assertThat(UpgradeCatalog.find(r).isPresent() || Curriculum.find(r).isPresent()).as(r).isTrue();
            }
        }
    }

    @Test
    void contratoSoComPlantaValida() {
        for (Contract c : Curriculum.all()) {
            Scenario s = c.scenario();
            if (s.orders().isEmpty()) assertThat(c.expectedOutput()).isNotEmpty();
            int robots = switch (c.id()) {
                case "c44", "c45", "c47", "c48" -> 2;
                case "c46", "c49" -> 3;
                default -> 1;
            };
            assertThat(s.floor().robotStarts()).as(c.id()).hasSize(robots);
        }
    }

    @Test
    void contratosComVariosRobosTemCorredoresLargos() {
        for (Contract c : Curriculum.all()) {
            var floor = c.scenario().floor();
            if (floor.robotStarts().size() > 1) {
                assertThat(WarehouseBuilderTest.narrowPassages(floor)).as("contrato %d", c.number()).isEmpty();
            }
        }
    }
}

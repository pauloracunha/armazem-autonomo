package com.armazemautonomo.api;

import com.armazemautonomo.GameProperties;
import com.armazemautonomo.api.GameDtos.FloorView;
import com.armazemautonomo.api.GameDtos.OrderView;
import com.armazemautonomo.api.GameDtos.ShiftResponse;
import com.armazemautonomo.economy.WarehouseBuilder;
import com.armazemautonomo.lang.Compiler;
import com.armazemautonomo.player.PlayerService;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/** Turno de demonstração da tela inicial: um armazém já evoluído, rodando um script de exemplo. */
@RestController
public class DemoController {

    private static final Set<String> OWNED = Set.of(
            "robo-2", "galpao-2", "doca-2", "linha-chip", "linha-tela", "gps", "turno-longo");

    private static final String CODE = """
            fn sidestep(d)
              if d == north or d == south then
                if can_move(east) then return move(east) end
                return move(west)
              end
              if can_move(north) then return move(north) end
              return move(south)
            end
            fn go_to(tx, ty)
              while x() != tx or y() != ty do
                let d = path_dir(tx, ty)
                if not move(d) then
                  if robot_id() == 1 then sidestep(d) else wait() end
                end
              end
            end
            while true do
              let mine = robot_id()
              if order_count() <= mine then
                wait()
              else
                let item = order(mine)
                go_to(shelf_x(item), shelf_y(item))
                pick()
                go_to(dock_x(), dock_y())
                if not drop() then wait() end
              end
            end
            """;

    private final ShiftResponse demo;

    public DemoController(GameProperties properties) {
        Scenario scenario = WarehouseBuilder.scenario(OWNED, 1, 1);
        RunResult result = Simulation.run(scenario,
                Compiler.compile(CODE, Simulation.natives(Set.of("gps"))), properties.limits(), Set.of("gps"));
        demo = new ShiftResponse(PlayerService.Mode.FREE, 0, null, false, result.earnings(), 0,
                FloorView.of(scenario), OrderView.of(scenario), scenario.maxTicks(), result, null, 0, 0, 1, 1, null, 0, 0,
                java.util.List.of(), null, 1, 1, null, java.util.List.of());
    }

    @GetMapping("/api/demo")
    public ShiftResponse demo() {
        return demo;
    }
}

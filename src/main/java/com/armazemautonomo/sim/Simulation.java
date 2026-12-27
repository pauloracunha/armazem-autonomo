package com.armazemautonomo.sim;

import com.armazemautonomo.lang.NativeSpec;
import com.armazemautonomo.lang.ScriptList;
import com.armazemautonomo.lang.Program;
import com.armazemautonomo.lang.ScriptRuntimeException;
import com.armazemautonomo.lang.Vm;
import com.armazemautonomo.sim.RunResult.Event;
import com.armazemautonomo.sim.RunResult.EventType;
import com.armazemautonomo.sim.RunResult.Frame;
import com.armazemautonomo.sim.RunResult.LogLine;
import com.armazemautonomo.sim.RunResult.RobotSnapshot;
import com.armazemautonomo.sim.RunResult.ScriptError;
import com.armazemautonomo.sim.RunResult.Status;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Simulação determinística de um turno no armazém, tick a tick.
 *
 * <p>A cada tick: (1) cada robô, em ordem de id, roda seu script até pedir uma ação; os sensores leem o
 * estado do início do tick. (2) As ações são resolvidas na mesma ordem de id; um robô não entra numa
 * célula ocupada por outro robô naquele momento. Mesma entrada, mesmo resultado — por isso o servidor
 * pode confiar no valor que credita ao jogador.
 */
public final class Simulation {

    private static final List<NativeSpec> BASE_NATIVES = List.of(
            // ações: gastam 1 tick
            new NativeSpec("move", 1, true),
            new NativeSpec("pick", 0, true),
            new NativeSpec("drop", 0, true),
            new NativeSpec("wait", 0, true),
            // sensores: instantâneos
            new NativeSpec("x", 0, false),
            new NativeSpec("y", 0, false),
            new NativeSpec("holding", 0, false),
            new NativeSpec("robot_id", 0, false),
            new NativeSpec("robot_count", 0, false),
            new NativeSpec("tick", 0, false),
            new NativeSpec("order_count", 0, false),
            new NativeSpec("order", 1, false),
            new NativeSpec("shelf_x", 1, false),
            new NativeSpec("shelf_y", 1, false),
            new NativeSpec("dock_x", 0, false),
            new NativeSpec("dock_y", 0, false),
            new NativeSpec("can_move", 1, false),
            new NativeSpec("print", 1, false),
            // listas (executadas pela VM)
            new NativeSpec("len", 1, false),
            new NativeSpec("push", 2, false),
            new NativeSpec("pop", 1, false),
            new NativeSpec("remove", 2, false),
            new NativeSpec("orders", 0, false),
            // mapa do galpão
            new NativeSpec("wall", 2, false),
            new NativeSpec("width", 0, false),
            new NativeSpec("height", 0, false));

    /** Ids dos "módulos" que os mutadores liberam (não estão na árvore). */
    public static final String MAINTENANCE = "manutencao";
    public static final String COMPOSITE_ORDERS = "composto";

    /**
     * Módulos dos mutadores. Sem o mutador, as funções deles respondem o neutro: {@code broken()} é falso,
     * {@code repair()} só espera e {@code order_qty(i)} é 1.
     */
    public static final Set<String> MUTATOR_MODULES = Set.of(MAINTENANCE, COMPOSITE_ORDERS);

    /** Módulo de hardware: sensores extras liberados pela árvore de melhorias. */
    public record Module(String id, String name, List<NativeSpec> natives) { }

    public static final Map<String, Module> MODULES = modules(
            new Module("scanner", "Scanner de pedidos", List.of(
                    new NativeSpec("order_deadline", 1, false),
                    new NativeSpec("order_value", 1, false))),
            new Module("gps", "Navegação GPS", List.of(
                    new NativeSpec("path_dir", 2, false))),
            new Module("radar", "Radar de frota", List.of(
                    new NativeSpec("robot_x", 1, false),
                    new NativeSpec("robot_y", 1, false))),
            new Module("inventario", "Mapa de estoque", List.of(
                    new NativeSpec("stock", 2, false),
                    new NativeSpec("nearest_x", 1, false),
                    new NativeSpec("nearest_y", 1, false))),
            new Module("despacho", "Central de despacho", List.of(
                    new NativeSpec("claim", 1, false),
                    new NativeSpec("claimed", 1, false))),
            new Module("garra-2", "Caçamba dupla", List.of(
                    new NativeSpec("cargo_count", 0, false),
                    new NativeSpec("cargo", 1, false),
                    new NativeSpec("cargo_cap", 0, false))),
            // liberados pelos mutadores da filial
            new Module(MAINTENANCE, "Mutador Quebra", List.of(
                    new NativeSpec("repair", 0, true),
                    new NativeSpec("broken", 0, false))),
            new Module(COMPOSITE_ORDERS, "Mutador Pedido composto", List.of(
                    new NativeSpec("order_qty", 1, false))));

    /** Chance de pane por ação e de escorregão por movimento; consertos para sair da pane. */
    static final double BREAKDOWN_CHANCE = 1.0 / 120;
    static final double SLIP_CHANCE = 0.1;
    static final int REPAIRS = 3;

    private static final Map<String, Object> GLOBALS = Arrays.stream(Direction.values())
            .collect(Collectors.toUnmodifiableMap(Direction::scriptName, Direction::scriptName));

    private static final int MAX_PRINT_LENGTH = 200;

    private final Scenario scenario;
    private final Scenario.Rules rules;
    private final Floor floor;
    private final FleetProgram fleet;
    private final SimulationLimits limits;
    /** Gravar linha e variáveis de cada robô a cada tick (depurador do replay). */
    private final boolean trace;
    private final List<Robot> robots = new ArrayList<>();
    private final List<OrderState> orders = new ArrayList<>();
    private final List<Frame> frames = new ArrayList<>();
    private final List<LogLine> logs = new ArrayList<>();
    /** Estantes na ordem da planta (linha a linha) e o estoque de cada uma (só com estoque limitado). */
    private final List<Position> shelfOrder;
    private final Map<Position, Integer> stock = new HashMap<>();
    /**
     * Estante que guarda o estoque de cada estante: ela mesma, ou a primeira do produto com estoque
     * compartilhado. Capacidade e reposição por tick de cada estoque.
     */
    private final Map<Position, Position> stockKey = new HashMap<>();
    private final Map<Position, Integer> stockCap = new HashMap<>();
    private final Map<Position, Integer> restockAmount = new HashMap<>();
    private final java.util.Random breakdowns;
    private final java.util.Random slips;
    private List<Event> tickEvents = new ArrayList<>();
    private int tick;
    private long earnings;
    /** Entregas seguidas sem nenhuma batida da frota (combo). */
    private int streak;
    /**
     * Caminhos não dependem dos robôs, só da planta: as buscas ficam guardadas (as mais recentes), para que
     * sensores chamados em laço não refaçam a busca no galpão inteiro a cada chamada.
     */
    private final Map<Position, Map<Position, Integer>> distances = lru(64);
    private final Map<List<Position>, java.util.Optional<Direction>> firstSteps = lru(4096);

    private Simulation(Scenario scenario, FleetProgram fleet, SimulationLimits limits, Set<String> modules,
                       boolean trace) {
        this.trace = trace;
        this.scenario = scenario;
        this.rules = scenario.rules();
        this.floor = scenario.floor();
        this.shelfOrder = floor.shelves().keySet().stream()
                .sorted(java.util.Comparator.comparingInt(Position::y).thenComparingInt(Position::x))
                .toList();
        boolean shared = rules.has(Mutator.SHARED_STOCK);
        for (Position p : shelfOrder) {
            String item = floor.shelves().get(p);
            Position key = shared ? shelfOrder.stream().filter(q -> item.equals(floor.shelves().get(q))).findFirst()
                    .orElseThrow() : p;
            stockKey.put(p, key);
            if (rules.limitedStock() && !stock.containsKey(key)) {
                int count = shared ? (int) shelfOrder.stream().filter(q -> item.equals(floor.shelves().get(q))).count() : 1;
                int capacity = Math.max(rules.stockCapacity(), rules.stockCapacity() * count / 2);
                stockCap.put(key, capacity);
                restockAmount.put(key, Math.max(1, count / 2));
                stock.put(key, capacity);
            }
        }
        this.breakdowns = new java.util.Random(rules.seed() * 7 + 1);
        this.slips = new java.util.Random(rules.seed() * 11 + 2);
        this.fleet = fleet;
        if (fleet.programs().size() != scenario.floor().robotStarts().size()) {
            throw new IllegalArgumentException("Um programa por robô: esperado %d, recebido %d"
                    .formatted(scenario.floor().robotStarts().size(), fleet.programs().size()));
        }
        this.limits = limits;
        Map<String, NativeSpec> natives = natives(modules);
        for (int i = 0; i < scenario.orders().size(); i++) {
            orders.add(new OrderState(i, scenario.orders().get(i)));
        }
        for (int id = 0; id < floor.robotStarts().size(); id++) {
            Robot robot = new Robot(id, floor.robotStarts().get(id));
            robot.opCredit = limits.maxOpsBurst() - limits.maxOpsPerTick();
            if (rules.startHolding() != null) {
                robot.cargo.add(rules.startHolding());
            }
            robot.vm = new Vm(fleet.programs().get(id), natives, (name, args, line) -> sensor(robot, name, args, line),
                    GLOBALS, limits.maxCallDepth());
            robots.add(robot);
        }
    }

    /**
     * Funções disponíveis para quem tem os módulos informados. As dos outros módulos continuam
     * listadas, mas bloqueadas: o compilador explica qual módulo liberar.
     */
    public static Map<String, NativeSpec> natives(Set<String> ownedModules) {
        return natives(ownedModules, name -> null);
    }

    /**
     * Como {@link #natives(Set)}, mas as funções base também podem estar bloqueadas: {@code refusal}
     * devolve a mensagem para uma função ainda não ensinada (ou nulo se ela já pode ser usada).
     */
    public static Map<String, NativeSpec> natives(Set<String> ownedModules, Function<String, String> refusal) {
        Map<String, NativeSpec> map = new HashMap<>();
        for (NativeSpec n : BASE_NATIVES) {
            String message = refusal.apply(n.name());
            map.put(n.name(), message == null ? n : n.locked(message));
        }
        for (Module module : MODULES.values()) {
            for (NativeSpec n : module.natives()) {
                map.put(n.name(), ownedModules.contains(module.id()) ? n
                        : n.locked("'%s' requer o módulo %s (árvore de melhorias).".formatted(n.name(), module.name())));
            }
        }
        return Map.copyOf(map);
    }

    /** Todos os robôs rodam o mesmo programa. */
    public static RunResult run(Scenario scenario, Program program, SimulationLimits limits, Set<String> modules) {
        return run(scenario, FleetProgram.single(program, scenario.floor().robotStarts().size()), limits, modules);
    }

    /** Cada robô roda o seu programa (comum + script próprio). */
    public static RunResult run(Scenario scenario, FleetProgram fleet, SimulationLimits limits, Set<String> modules) {
        return run(scenario, fleet, limits, modules, false);
    }

    /**
     * Como {@link #run(Scenario, FleetProgram, SimulationLimits, Set)}; com {@code trace}, cada quadro do replay
     * leva a linha e as variáveis de cada robô (depurador). Custa mais memória: só para turnos jogados à mão.
     */
    public static RunResult run(Scenario scenario, FleetProgram fleet, SimulationLimits limits, Set<String> modules,
                                boolean trace) {
        return new Simulation(scenario, fleet, limits, modules, trace).execute();
    }

    private RunResult execute() {
        frames.add(snapshot());
        try {
            for (tick = 1; tick <= scenario.maxTicks(); tick++) {
                tickEvents = new ArrayList<>();
                for (Robot robot : robots) {
                    if (!robot.vm.isHalted()) {
                        Vm.Status status = runRobot(robot);
                        if (status instanceof Vm.Paused paused) {
                            robot.pending = paused;
                        }
                        if (trace) {
                            robot.trace = trace(robot, status instanceof Vm.Paused p ? p.line() : 0);
                        }
                    }
                }
                if (robots.stream().allMatch(r -> r.pending == null)) {
                    if (scenario.runToEnd()) {
                        frames.add(snapshot());
                        return finish(Status.FINISHED, "Programa encerrado. Confira as linhas do console.", null);
                    }
                    tick--;
                    return finish(Status.FINISHED, ("Os robôs encerraram o programa no tick %d. Dica: use um loop "
                            + "que continua com wait() enquanto não há pedidos.").formatted(Math.max(tick, 0)), null);
                }
                for (Robot robot : robots) {
                    if (robot.pending != null) {
                        Object result = perform(robot, robot.pending);
                        robot.pending = null;
                        robot.vm.resume(result);
                    }
                }
                restock();
                boolean allDelivered = orders.stream().allMatch(o -> o.deliveredAt != null);
                if (allDelivered && scenario.rules().earlyBonus() && tick < scenario.maxTicks()) {
                    int bonus = (scenario.maxTicks() - tick) / Scenario.EARLY_BONUS_TICKS;
                    earnings += bonus;
                    tickEvents.add(new Event(-1, EventType.BONUS, String.valueOf(scenario.maxTicks() - tick), bonus));
                }
                frames.add(snapshot());
                if (allDelivered && !scenario.runToEnd()) {
                    return finish(Status.FINISHED, "Todos os pedidos do turno entregues no tick %d!".formatted(tick), null);
                }
            }
            tick = scenario.maxTicks();
            return finish(Status.FINISHED, "Fim do turno.", null);
        } catch (RobotFailure failure) {
            int raw = failure.error.line();
            FleetProgram.Scope scope = fleet.scopeOf(raw);
            int line = fleet.localLine(raw);
            ScriptError error = new ScriptError(failure.robot, scope, line, failure.error.getMessage());
            return finish(Status.RUNTIME_ERROR, "Robô %d, linha %d do script %s: %s"
                    .formatted(failure.robot, line, scope == FleetProgram.Scope.COMMON ? "comum" : "do robô",
                            failure.error.getMessage()), error);
        }
    }

    /** Reposição: a cada {@code restockTicks}, cada estante abaixo da capacidade ganha 1 unidade. */
    private void restock() {
        if (rules.limitedStock() && tick % rules.restockTicks() == 0) {
            stock.replaceAll((p, n) -> Math.min(stockCap.get(p), n + restockAmount.get(p)));
        }
    }

    private Vm.Status runRobot(Robot robot) {
        try {
            robot.opCredit = Math.min(limits.maxOpsBurst(), robot.opCredit + limits.maxOpsPerTick());
            long before = robot.vm.totalOps();
            Vm.Status status = robot.vm.run((int) robot.opCredit);
            robot.opCredit -= robot.vm.totalOps() - before;
            return status;
        } catch (ScriptRuntimeException e) {
            throw new RobotFailure(robot.id, e);
        }
    }

    // ---- ações (gastam tick) ----

    private Object perform(Robot robot, Vm.Paused action) {
        String name = action.action();
        if (rules.has(Mutator.BREAKDOWN) && !name.equals("wait") && !name.equals("repair")) {
            if (robot.broken > 0) {
                event(robot, EventType.BROKEN, name, 0);
                return false;
            }
            if (breakdowns.nextDouble() < BREAKDOWN_CHANCE) {
                robot.broken = REPAIRS;
                event(robot, EventType.BREAKDOWN, name, 0);
                return false;
            }
        }
        return switch (name) {
            case "move" -> {
                Direction direction = direction(robot, action.args().getFirst(), action.line());
                Position target = robot.position.step(direction);
                if (!floor.tileAt(target).walkable()) {
                    streak = 0;
                    event(robot, EventType.BUMP, direction.scriptName(), 0);
                    yield false;
                }
                if (!oneWayAllows(robot.position, direction)) {
                    streak = 0;
                    event(robot, EventType.BUMP, "contramão", 0);
                    yield false;
                }
                if (robotAt(target) != null) {
                    streak = 0;
                    event(robot, EventType.BLOCKED, direction.scriptName(), 0);
                    yield false;
                }
                if (rules.has(Mutator.NOISE) && slips.nextDouble() < SLIP_CHANCE) {
                    event(robot, EventType.SLIP, direction.scriptName(), 0);
                    yield false;
                }
                robot.position = target;
                if (rules.autoDeliver()) {
                    deliver(robot);
                }
                yield true;
            }
            case "pick" -> {
                String item = floor.shelfItemAt(robot.position).orElse(null);
                String failure = robot.cargo.size() >= rules.carryCapacity()
                        ? (rules.carryCapacity() == 1 ? "mãos ocupadas" : "caçamba cheia")
                        : item == null ? "não está numa estante"
                        : rules.limitedStock() && stockAt(robot.position) == 0 ? "estante vazia" : null;
                if (failure != null) {
                    event(robot, EventType.PICK_FAILED, failure, 0);
                    yield false;
                }
                if (rules.limitedStock()) {
                    stock.merge(stockKey.get(robot.position), -1, Integer::sum);
                }
                robot.cargo.add(item);
                event(robot, EventType.PICK, item, 0);
                yield true;
            }
            case "drop" -> {
                if (!robot.cargo.isEmpty() && floor.tileAt(robot.position) == Tile.SHELF) {
                    yield giveBack(robot);
                }
                if (robot.cargo.isEmpty() || floor.tileAt(robot.position) != Tile.DOCK) {
                    event(robot, EventType.DROP_FAILED, robot.cargo.isEmpty() ? "mãos vazias" : "não está na doca", 0);
                    yield false;
                }
                if (!deliver(robot)) {
                    event(robot, EventType.DROP_FAILED, "nenhum pedido de " + String.join(", ", robot.cargo), 0);
                    yield false;
                }
                yield true;
            }
            case "wait" -> true;
            case "repair" -> {
                if (robot.broken > 0) {
                    robot.broken--;
                    event(robot, EventType.REPAIR, String.valueOf(robot.broken), 0);
                }
                yield true;
            }
            default -> throw new IllegalStateException("Ação sem implementação: " + action.action());
        };
    }

    /**
     * Entrega, numa doca, todo item carregado que tem pedido esperando. Devolve se entregou algo.
     */
    private boolean deliver(Robot robot) {
        if (robot.cargo.isEmpty() || floor.tileAt(robot.position) != Tile.DOCK) {
            return false;
        }
        boolean delivered = false;
        for (var it = robot.cargo.iterator(); it.hasNext(); ) {
            String item = it.next();
            OrderState order = orderFor(robot, item);
            if (order == null) {
                continue;
            }
            it.remove();
            delivered = true;
            if (--order.remaining > 0) {
                event(robot, EventType.PARTIAL, String.valueOf(order.remaining), 0);
                continue;
            }
            order.deliveredAt = tick;
            int paid = order.order.payment(tick, rules.latePercent());
            earnings += paid;
            event(robot, EventType.DELIVER, item, paid);
            if (order.order.golden()) {
                event(robot, EventType.GOLDEN, item, 0);
            }
            if (rules.combo()) {
                double multiplier = Scenario.comboMultiplier(++streak);
                int combo = (int) Math.round(paid * (multiplier - 1));
                if (combo > 0) {
                    earnings += combo;
                    event(robot, EventType.COMBO, String.format(java.util.Locale.ROOT, "%.1f", multiplier), combo);
                }
            }
            int express = order.order.expressBonus(tick, rules.expressPercent());
            if (express > 0) {
                earnings += express;
                event(robot, EventType.EXPRESS, item, express);
            }
        }
        return delivered;
    }

    /** Pedido para o item: um reservado por este robô, senão um sem reserva. Reserva de outro robô não serve. */
    private OrderState orderFor(Robot robot, String item) {
        List<OrderState> matching = visiblePending().stream().filter(o -> o.order.item().equals(item)).toList();
        return matching.stream().filter(o -> o.claimedBy != null && o.claimedBy == robot.id).findFirst()
                .or(() -> matching.stream().filter(o -> o.claimedBy == null).findFirst())
                .orElse(null);
    }

    /** drop() numa estante devolve uma unidade do item dela (se o robô carrega um). */
    private boolean giveBack(Robot robot) {
        String item = floor.shelfItemAt(robot.position).orElseThrow();
        if (!robot.cargo.remove(item)) {
            event(robot, EventType.DROP_FAILED, "estante de " + item, 0);
            return false;
        }
        if (rules.limitedStock()) {
            Position key = stockKey.get(robot.position);
            stock.merge(key, 1, (a, b) -> Math.min(stockCap.get(key), a + b));
        }
        event(robot, EventType.RETURN, item, 0);
        return true;
    }

    // ---- sensores (instantâneos) ----

    private Object sensor(Robot robot, String name, List<Object> args, int line) {
        return switch (name) {
            case "x" -> (long) robot.position.x();
            case "y" -> (long) robot.position.y();
            case "holding" -> robot.holding();
            case "cargo_count" -> (long) robot.cargo.size();
            case "cargo_cap" -> (long) rules.carryCapacity();
            case "cargo" -> {
                long i = number(robot, args.getFirst(), name, line);
                yield i >= 0 && i < robot.cargo.size() ? robot.cargo.get((int) i) : null;
            }
            case "stock" -> {
                Position p = new Position((int) number(robot, args.get(0), name, line),
                        (int) number(robot, args.get(1), name, line));
                yield rules.limitedStock() && stockKey.containsKey(p) ? (Object) (long) stockAt(p) : null;
            }
            case "nearest_x", "nearest_y" -> {
                Position p = nearestShelf(robot.position, text(robot, args.getFirst(), name, line));
                yield p == null ? null : (Object) (long) (name.equals("nearest_x") ? p.x() : p.y());
            }
            case "claim" -> {
                OrderState order = pendingAt(robot, args.getFirst(), name, line, o -> o) instanceof OrderState found ? found : null;
                if (order == null || order.claimedBy != null) {
                    yield false;
                }
                order.claimedBy = robot.id;
                yield true;
            }
            case "claimed" -> pendingAt(robot, args.getFirst(), name, line, o -> o.claimedBy != null);
            case "order_qty" -> pendingAt(robot, args.getFirst(), name, line, o -> (long) o.remaining);
            case "broken" -> robot.broken > 0;
            case "robot_id" -> (long) robot.id;
            case "robot_count" -> (long) robots.size();
            case "tick" -> (long) tick;
            case "order_count" -> (long) visiblePending().size();
            case "orders" -> new ScriptList(visiblePending().stream().map(o -> o.order.item()).toList());
            case "wall" -> {
                Position p = new Position((int) number(robot, args.get(0), name, line),
                        (int) number(robot, args.get(1), name, line));
                yield !floor.tileAt(p).walkable();
            }
            case "width" -> (long) floor.width();
            case "height" -> (long) floor.height();
            case "order" -> pendingAt(robot, args.getFirst(), name, line, o -> o.order.item());
            case "order_deadline" -> pendingAt(robot, args.getFirst(), name, line, o -> (long) o.order.deadline());
            case "order_value" -> pendingAt(robot, args.getFirst(), name, line, o -> (long) o.order.value());
            case "shelf_x", "shelf_y" -> {
                String item = text(robot, args.getFirst(), name, line);
                yield floor.findShelf(item)
                        .map(p -> (Object) (long) (name.equals("shelf_x") ? p.x() : p.y()))
                        .orElse(null);
            }
            case "dock_x" -> (long) nearestDock(robot).x();
            case "dock_y" -> (long) nearestDock(robot).y();
            case "can_move" -> {
                Position target = robot.position.step(direction(robot, args.getFirst(), line));
                yield canStep(robot.position, direction(robot, args.getFirst(), line)) && robotAt(target) == null;
            }
            case "path_dir" -> {
                Position target = new Position((int) number(robot, args.get(0), name, line),
                        (int) number(robot, args.get(1), name, line));
                Direction first = firstStep(robot.position, target);
                yield first == null ? null : first.scriptName();
            }
            case "robot_x", "robot_y" -> {
                long index = number(robot, args.getFirst(), name, line);
                if (index < 0 || index >= robots.size()) {
                    yield null;
                }
                Position p = robots.get((int) index).position;
                yield (long) (name.equals("robot_x") ? p.x() : p.y());
            }
            case "print" -> {
                if (logs.size() < limits.maxLogLines()) {
                    String text = Vm.stringify(args.getFirst());
                    if (text.length() > MAX_PRINT_LENGTH) {
                        text = text.substring(0, MAX_PRINT_LENGTH) + "…";
                    }
                    logs.add(new LogLine(tick, robot.id, text));
                }
                yield null;
            }
            default -> throw new IllegalStateException("Sensor sem implementação: " + name);
        };
    }

    /**
     * Estante do item mais perto a pé (busca em largura, ignora robôs), preferindo as que têm estoque.
     * Empate fica com a primeira na ordem da planta. Nulo se nenhuma estante tem o item.
     */
    private Position nearestShelf(Position from, String item) {
        Map<Position, Integer> distance = distances.computeIfAbsent(from, this::distancesFrom);
        Position best = null;
        long bestScore = Long.MAX_VALUE;
        for (Position p : shelfOrder) {
            if (!item.equals(floor.shelves().get(p))) {
                continue;
            }
            boolean empty = rules.limitedStock() && stockAt(p) == 0;
            long score = (empty ? 1_000_000L : 0) + distance.getOrDefault(p, 100_000);
            if (score < bestScore) {
                best = p;
                bestScore = score;
            }
        }
        return best;
    }

    /** Distância a pé de {@code from} até cada casa alcançável (ignora robôs). */
    private Map<Position, Integer> distancesFrom(Position from) {
        Map<Position, Integer> distance = new HashMap<>();
        ArrayDeque<Position> queue = new ArrayDeque<>();
        distance.put(from, 0);
        queue.add(from);
        while (!queue.isEmpty()) {
            Position current = queue.poll();
            for (Direction d : Direction.values()) {
                Position next = current.step(d);
                if (!distance.containsKey(next) && canStep(current, d)) {
                    distance.put(next, distance.get(current) + 1);
                    queue.add(next);
                }
            }
        }
        return distance;
    }

    /** Busca em largura até o alvo (ignora robôs); devolve a direção do primeiro passo ou nulo. */
    private Direction firstStep(Position from, Position target) {
        return firstSteps.computeIfAbsent(List.of(from, target),
                k -> java.util.Optional.ofNullable(searchFirstStep(from, target))).orElse(null);
    }

    private Direction searchFirstStep(Position from, Position target) {
        if (from.equals(target) || !floor.tileAt(target).walkable()) {
            return null;
        }
        Map<Position, Direction> firstMove = new HashMap<>();
        ArrayDeque<Position> queue = new ArrayDeque<>();
        queue.add(from);
        firstMove.put(from, null);
        while (!queue.isEmpty()) {
            Position current = queue.poll();
            for (Direction d : Direction.values()) {
                Position next = current.step(d);
                if (firstMove.containsKey(next) || !canStep(current, d)) {
                    continue;
                }
                Direction first = current.equals(from) ? d : firstMove.get(current);
                if (next.equals(target)) {
                    return first;
                }
                firstMove.put(next, first);
                queue.add(next);
            }
        }
        return null;
    }

    // ---- utilitários ----

    /** Mão única: linhas pares só andam para leste, ímpares só para oeste. */
    private boolean oneWayAllows(Position from, Direction d) {
        if (!rules.has(Mutator.ONE_WAY)) {
            return true;
        }
        return switch (d) {
            case EAST -> from.y() % 2 == 0;
            case WEST -> from.y() % 2 == 1;
            default -> true;
        };
    }

    /** Dá para andar de {@code from} na direção {@code d} (parede e mão única; ignora robôs)? */
    private boolean canStep(Position from, Direction d) {
        return floor.tileAt(from.step(d)).walkable() && oneWayAllows(from, d);
    }

    private int stockAt(Position shelf) {
        return stock.get(stockKey.get(shelf));
    }

    /** Mapa que guarda só as {@code size} entradas usadas mais recentemente. */
    private static <K, V> Map<K, V> lru(int size) {
        return new java.util.LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > size;
            }
        };
    }

    private List<OrderState> visiblePending() {
        return orders.stream().filter(o -> o.deliveredAt == null && o.order.arrival() <= tick).toList();
    }

    private Object pendingAt(Robot robot, Object index, String fn, int line, Function<OrderState, Object> field) {
        long i = number(robot, index, fn, line);
        List<OrderState> pending = visiblePending();
        return i >= 0 && i < pending.size() ? field.apply(pending.get((int) i)) : null;
    }

    private void event(Robot robot, EventType type, String detail, int amount) {
        tickEvents.add(new Event(robot.id, type, detail, amount));
    }

    private Direction direction(Robot robot, Object value, int line) {
        return Direction.fromScript(value).orElseThrow(() -> new RobotFailure(robot.id, new ScriptRuntimeException(
                "Direção inválida: " + Vm.stringify(value) + ". Use north, south, east ou west.", line)));
    }

    private long number(Robot robot, Object value, String fn, int line) {
        if (value instanceof Long n) {
            return n;
        }
        throw new RobotFailure(robot.id, new ScriptRuntimeException(
                fn + "() espera número, recebeu " + Vm.typeName(value) + ".", line));
    }

    private String text(Robot robot, Object value, String fn, int line) {
        if (value instanceof String s) {
            return s;
        }
        throw new RobotFailure(robot.id, new ScriptRuntimeException(
                fn + "() espera o nome de um item, recebeu " + Vm.typeName(value) + ".", line));
    }

    /** Doca mais próxima (distância Manhattan); empate fica com a primeira da lista. */
    private Position nearestDock(Robot robot) {
        Position best = floor.docks().getFirst();
        for (Position dock : floor.docks()) {
            if (manhattan(robot.position, dock) < manhattan(robot.position, best)) {
                best = dock;
            }
        }
        return best;
    }

    private static int manhattan(Position a, Position b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y());
    }

    private Robot robotAt(Position p) {
        for (Robot robot : robots) {
            if (robot.position.equals(p)) {
                return robot;
            }
        }
        return null;
    }

    /** Linha, função e variáveis do robô agora (globais: só as que mudaram desde o último tick dele). */
    private RunResult.Trace trace(Robot robot, int rawLine) {
        Map<String, String> changed = null;
        for (Map.Entry<String, Object> e : robot.vm.globals().entrySet()) {
            if (GLOBALS.containsKey(e.getKey())) continue;
            String value = Vm.repr(e.getValue());
            if (!value.equals(robot.seenGlobals.put(e.getKey(), value))) {
                if (changed == null) changed = new java.util.TreeMap<>();
                changed.put(e.getKey(), value);
            }
        }
        Map<String, String> locals = null;
        String fn = robot.vm.currentFunction();
        if (fn != null) {
            locals = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : robot.vm.locals().entrySet()) {
                locals.put(e.getKey(), Vm.repr(e.getValue()));
            }
        }
        if (rawLine == 0) {
            return new RunResult.Trace(null, 0, null, changed, null);
        }
        return new RunResult.Trace(fleet.scopeOf(rawLine), fleet.localLine(rawLine), fn, changed, locals);
    }

    private Frame snapshot() {
        List<RobotSnapshot> robotStates = robots.stream()
                .map(r -> {
                    RobotSnapshot s = new RobotSnapshot(r.id, r.position.x(), r.position.y(), r.holding(),
                            List.copyOf(r.cargo), r.trace);
                    r.trace = null;
                    return s;
                })
                .toList();
        List<Integer> delivered = orders.stream().filter(o -> o.deliveredAt != null).map(o -> o.index).toList();
        List<Integer> stockNow = rules.limitedStock() ? shelfOrder.stream().map(this::stockAt).toList() : null;
        return new Frame(tick, robotStates, delivered, List.copyOf(tickEvents), stockNow);
    }

    private RunResult finish(Status status, String message, ScriptError error) {
        long ops = robots.stream().mapToLong(r -> r.vm.totalOps()).sum();
        int delivered = (int) orders.stream().filter(o -> o.deliveredAt != null).count();
        int onTime = (int) orders.stream()
                .filter(o -> o.deliveredAt != null && o.deliveredAt <= o.order.deadline()).count();
        return new RunResult(status, message, error, Math.max(tick, 0), ops, fleet.codeSize(),
                delivered, onTime, orders.size(), earnings, List.copyOf(frames), List.copyOf(logs));
    }

    private static Map<String, Module> modules(Module... modules) {
        Map<String, Module> map = new LinkedHashMap<>();
        for (Module m : modules) {
            map.put(m.id(), m);
        }
        return Collections.unmodifiableMap(map);
    }

    // ---- estado mutável interno ----

    private static final class Robot {
        final int id;
        Position position;
        /** Itens carregados, na ordem em que foram pegos. */
        final List<String> cargo = new ArrayList<>();
        Vm vm;
        Vm.Paused pending;
        /** Depurador: o que o script fez neste tick (vai no próximo quadro) e as globais já enviadas. */
        RunResult.Trace trace;
        final Map<String, String> seenGlobals = new HashMap<>();
        /** Instruções que o robô ainda pode rodar sem agir (acumulam até {@link SimulationLimits#maxOpsBurst()}). */
        long opCredit;
        /** Consertos que faltam para sair da pane (mutador Quebra); 0 = funcionando. */
        int broken;

        Robot(int id, Position start) {
            this.id = id;
            this.position = start;
        }

        String holding() {
            return cargo.isEmpty() ? null : cargo.getFirst();
        }
    }

    private static final class OrderState {
        final int index;
        final Scenario.Order order;
        Integer deliveredAt;
        /** Robô que reservou o pedido com claim(i), ou nulo. */
        Integer claimedBy;
        /** Unidades que ainda faltam entregar (pedido composto). */
        int remaining;

        OrderState(int index, Scenario.Order order) {
            this.index = index;
            this.order = order;
            this.remaining = order.quantity();
        }
    }

    /** Envolve o erro de script com o id do robô que falhou. */
    private static final class RobotFailure extends RuntimeException {
        final int robot;
        final ScriptRuntimeException error;

        RobotFailure(int robot, ScriptRuntimeException error) {
            super(error.getMessage(), error, false, false);
            this.robot = robot;
            this.error = error;
        }
    }
}

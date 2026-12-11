package com.armazemautonomo.player;

import com.armazemautonomo.GameProperties;
import com.armazemautonomo.economy.Branch;
import com.armazemautonomo.economy.Contract;
import com.armazemautonomo.economy.Curriculum;
import com.armazemautonomo.economy.Reputation;
import com.armazemautonomo.economy.ShiftGoal;
import com.armazemautonomo.economy.ShiftGrade;
import com.armazemautonomo.economy.Upgrade;
import com.armazemautonomo.economy.UpgradeCatalog;
import com.armazemautonomo.economy.WarehouseBuilder;
import com.armazemautonomo.sim.FleetProgram;
import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PlayerService {

    /**
     * Primeiro turno livre, logo após o contrato de repetição: só while, move, pick e drop.
     * No galpão inicial a estante fica 3 casas ao norte do robô e a doca 1 casa a oeste.
     */
    public static final String STARTER_LOOP = """
            // Turno livre: pedidos de caixa chegam ao longo do turno.
            // A estante fica 3 casas ao norte do robô; a doca, 1 casa a oeste de onde ele começa.
            while true do
              move(north)
              // continue: chegue na estante, pick(), volte até a doca e drop()
            end
            """;

    /** Esqueleto para quem já conhece variáveis e pedidos (contrato 9 em diante). */
    public static final String STARTER_ROBOT = """
            // Os pedidos chegam ao longo do turno: espere com wait() quando não houver nenhum.
            while true do
              if order_count() == 0 then
                wait()
              else
                let item = order(0)
                // TODO: ir até a estante (shelf_x(item), shelf_y(item)), pick(),
                // voltar até a doca (dock_x(), dock_y()) e drop()
                wait()
              end
            end
            """;

    public static final int MAX_ROBOT_SCRIPTS = 32;

    /** Código inicial do turno livre, só com o que o jogador já aprendeu. */
    public static String starterFor(Player player) {
        return Curriculum.learned(player.getContracts()).contains("let") ? STARTER_ROBOT : STARTER_LOOP;
    }

    private final PlayerRepository players;
    private final ShiftRecordRepository shifts;
    private final GameProperties properties;
    private final Clock clock;

    public PlayerService(PlayerRepository players, ShiftRecordRepository shifts, GameProperties properties, Clock clock) {
        this.players = players;
        this.shifts = shifts;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public Player create() {
        String firstStarter = Curriculum.all().iterator().next().starter();
        return players.save(new Player(UUID.randomUUID(), "", List.of(firstStarter), Instant.now(clock)));
    }

    @Transactional(readOnly = true)
    public Player get(UUID id) {
        return players.findById(id).orElseThrow(PlayerNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public List<ShiftRecord> history(UUID id) {
        return shifts.findTop10ByPlayerIdOrderByNumberDesc(id);
    }

    @Transactional(readOnly = true)
    public long bestEarnings(UUID id) {
        Long best = shifts.bestEarnings(id);
        return best == null ? 0 : best;
    }

    /** Turno completo mais rápido, em ticks (nulo se nenhum ainda). */
    @Transactional(readOnly = true)
    public Integer bestTicks(UUID id) {
        return shifts.bestTicks(id);
    }

    /** Meta do próximo turno livre. */
    @Transactional(readOnly = true)
    public ShiftGoal nextGoal(UUID id) {
        Player player = get(id);
        int number = player.getShifts() + 1;
        return ShiftGoal.forShift(WarehouseBuilder.scenario(player.holdings(), player.seed(), number),
                player.seed(), number);
    }

    /** O próximo turno (o que será jogado na próxima execução). */
    @Transactional(readOnly = true)
    public Scenario nextScenario(UUID id) {
        Player player = get(id);
        return WarehouseBuilder.scenario(player.holdings(), player.seed(), player.getShifts() + 1);
    }

    @Transactional
    public Player purchase(UUID id, String upgradeId) {
        Player player = get(id);
        Upgrade upgrade = UpgradeCatalog.find(upgradeId)
                .orElseThrow(() -> new PurchaseException("Melhoria inexistente: " + upgradeId));
        if (!upgrade.repeatable() && player.getUpgrades().contains(upgradeId)) {
            throw new PurchaseException("Você já tem " + upgrade.name() + ".");
        }
        if (!UpgradeCatalog.requirementsMet(upgrade, player.achievements())) {
            String missing = upgrade.requires().stream()
                    .filter(r -> !player.achievements().contains(r))
                    .map(UpgradeCatalog::requirementName)
                    .collect(Collectors.joining(", "));
            throw new PurchaseException("Requer antes: " + missing + ".");
        }
        if (upgradeId.equals(UpgradeCatalog.ROBOT_PLUS)) {
            WarehouseBuilder.Stats stats = WarehouseBuilder.stats(player.holdings());
            if (stats.robots() >= stats.robotSlots()) {
                throw new PurchaseException("Sem vaga para outro robô: compre Expansão do galpão.");
            }
        }
        long cost = upgrade.costAt(player.level(upgradeId));
        if (player.getMoney() < cost) {
            throw new PurchaseException("Saldo insuficiente: faltam $%d.".formatted(cost - player.getMoney()));
        }
        if (upgrade.repeatable()) {
            player.buyLevel(upgradeId, cost);
        } else {
            player.buy(upgradeId, cost);
        }
        return player;
    }

    /**
     * Abre uma filial nova com os mutadores escolhidos. Exige o pavilhão e {@link Branch#REQUIRED_EARNINGS}
     * faturados na filial atual. Os módulos dos robôs continuam instalados.
     */
    @Transactional
    public Player openBranch(UUID id, List<String> mutatorIds) {
        Player player = get(id);
        if (!player.getUpgrades().contains(Branch.REQUIRED_UPGRADE)) {
            throw new GameRuleException("Para abrir uma filial, primeiro amplie este galpão até o pavilhão.");
        }
        if (player.getBranchEarnings() < Branch.REQUIRED_EARNINGS) {
            throw new GameRuleException("Para abrir uma filial, esta precisa faturar $%d (faltam $%d)."
                    .formatted(Branch.REQUIRED_EARNINGS, Branch.REQUIRED_EARNINGS - player.getBranchEarnings()));
        }
        Set<Mutator> chosen = new java.util.HashSet<>();
        for (String mutatorId : mutatorIds == null ? List.<String>of() : mutatorIds) {
            chosen.add(Mutator.find(mutatorId)
                    .orElseThrow(() -> new GameRuleException("Mutador inexistente: " + mutatorId)));
        }
        Set<String> keep = UpgradeCatalog.all().stream()
                .filter(u -> u.category() == Upgrade.Category.MODULOS).map(Upgrade::id)
                .collect(Collectors.toSet());
        player.openBranch(keep, chosen);
        return player;
    }

    public enum Mode { CONTRACT, FREE }

    /**
     * Resultado de uma execução já paga ao jogador.
     *
     * @param contract  contrato jogado (nulo no turno livre)
     * @param completed o contrato foi cumprido agora
     * @param payout    dinheiro creditado (recompensa do contrato ou faturamento do turno, meta incluída)
     * @param goal      meta do turno livre (nula no contrato)
     * @param bonus     parte do payout que veio de Marca forte e do nível do armazém
     * @param xp        experiência ganha no turno livre; {@code level}: nível do armazém depois dele
     * @param grade     nota do turno livre (nula no contrato); {@code previousBest}: recorde antes dele
     */
    public record ShiftOutcome(Mode mode, int number, Contract contract, boolean completed, long payout,
                               Scenario scenario, RunResult result, long balance, ShiftGoal goal,
                               boolean goalAchieved, long bonus, long xp, int levelBefore, int level,
                               ShiftGrade grade, long previousBest) { }

    /** Modo padrão: o contrato atual enquanto a trilha não acabou. */
    public static Mode defaultMode(Player player) {
        return Curriculum.finished(player.getContracts()) ? Mode.FREE : Mode.CONTRACT;
    }

    /**
     * Compila (pode lançar {@code CompileException} sem custo nenhum) e joga o contrato atual ou um turno livre.
     * Só pode ser usado o que a trilha já ensinou.
     */
    @Transactional
    public ShiftOutcome runShift(UUID id, String common, List<String> robotScripts, Mode requested) {
        Player player = get(id);
        Mode mode = requested == null ? defaultMode(player) : requested;
        if (mode == Mode.CONTRACT) {
            player.setContractScripts(common, robotScripts);
        } else {
            player.setScripts(common, robotScripts);
        }
        WarehouseBuilder.Stats stats = WarehouseBuilder.stats(player.holdings());

        Contract contract = null;
        Scenario scenario;
        int number;
        if (mode == Mode.CONTRACT) {
            contract = Curriculum.current(player.getContracts())
                    .orElseThrow(() -> new GameRuleException("Você já concluiu todos os contratos. Jogue turnos livres!"));
            scenario = contract.scenario();
            number = contract.number();
        } else {
            if (!player.getContracts().contains(Curriculum.FREE_SHIFTS)) {
                Contract unlock = Curriculum.find(Curriculum.FREE_SHIFTS).orElseThrow();
                throw new GameRuleException("Os turnos livres abrem depois do contrato %d (%s)."
                        .formatted(unlock.number(), unlock.title()));
            }
            number = player.getShifts() + 1;
            scenario = WarehouseBuilder.scenario(player.holdings(), player.seed(), number);
        }

        var refusal = Curriculum.refusal(player.getContracts());
        boolean contractMode = mode == Mode.CONTRACT;
        FleetProgram fleet = FleetProgram.compile(
                contractMode ? player.getContractCode() : player.getCode(),
                contractMode ? player.getContractScripts() : player.getRobotScripts(),
                scenario.floor().robotStarts().size(), Simulation.natives(stats.modules(), refusal),
                Curriculum.vocabulary(player.getContracts()));
        RunResult result = Simulation.run(scenario, fleet, properties.limits(), stats.modules());

        if (mode == Mode.CONTRACT) {
            boolean completed = result.status() == RunResult.Status.FINISHED && result.delivered() == result.totalOrders();
            if (completed) {
                player.completeContract(contract.id(), contract.reward());
            }
            return new ShiftOutcome(mode, number, contract, completed, completed ? contract.reward() : 0,
                    scenario, result, player.getMoney(), null, false, 0, 0, player.reputation(), player.reputation(),
                    null, 0);
        }
        ShiftGoal goal = ShiftGoal.forShift(scenario, player.seed(), number);
        boolean goalAchieved = goal.achieved(result);
        long bonus = Math.round(result.earnings() * (stats.payoutMultiplier() - 1));
        long payout = result.earnings() + bonus + (goalAchieved ? goal.reward() : 0);
        int levelBefore = player.reputation();
        ShiftGrade grade = ShiftGrade.of(result);
        Long best = shifts.bestEarnings(id);
        long xp = Reputation.xpOf(result);
        player.nextShift();
        player.earnShift(payout);
        player.gainXp(xp);
        shifts.save(new ShiftRecord(player, number, result.status().name(), payout, result.delivered(),
                result.onTime(), result.totalOrders(), result.ticks(), goalAchieved, grade.name(), Instant.now(clock)));
        return new ShiftOutcome(mode, number, null, false, payout, scenario, result, player.getMoney(),
                goal, goalAchieved, bonus, xp, levelBefore, player.reputation(), grade, best == null ? 0 : best);
    }

    @Transactional
    public void saveCode(UUID id, String common, List<String> robotScripts, Mode mode) {
        Player player = get(id);
        if (mode == Mode.CONTRACT) {
            player.setContractScripts(common, robotScripts);
        } else {
            player.setScripts(common, robotScripts);
        }
    }
}

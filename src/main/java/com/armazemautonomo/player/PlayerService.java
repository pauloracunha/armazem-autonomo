package com.armazemautonomo.player;

import com.armazemautonomo.GameProperties;
import com.armazemautonomo.economy.Branch;
import com.armazemautonomo.economy.Contract;
import com.armazemautonomo.economy.Curriculum;
import com.armazemautonomo.economy.DailyChallenge;
import com.armazemautonomo.economy.Medal;
import com.armazemautonomo.economy.Reputation;
import com.armazemautonomo.economy.ShiftGoal;
import com.armazemautonomo.economy.ShiftGrade;
import com.armazemautonomo.economy.Upgrade;
import com.armazemautonomo.economy.UpgradeCatalog;
import com.armazemautonomo.economy.WarehouseBuilder;
import com.armazemautonomo.lang.CompileException;
import com.armazemautonomo.sim.FleetProgram;
import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import com.armazemautonomo.sim.Simulation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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

    /** Esqueleto para quem já conhece variáveis e pedidos. */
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

    /** Turnos automáticos: um a cada {@code AWAY_SHIFT} fora, até {@code AWAY_CAP}, pagando {@code AWAY_RATE}. */
    public static final Duration AWAY_SHIFT = Duration.ofMinutes(10);
    public static final Duration AWAY_CAP = Duration.ofHours(8);
    public static final double AWAY_RATE = 0.5;

    /** Código inicial do turno livre, só com o que o jogador já aprendeu. */
    public static String starterFor(Player player) {
        return Curriculum.learned(player.getContracts(), player.getKeptWords()).contains("order_count") ? STARTER_ROBOT : STARTER_LOOP;
    }

    private final PlayerRepository players;
    private final ShiftRecordRepository shifts;
    private final DailyResultRepository dailyResults;
    private final GameProperties properties;
    private final Clock clock;

    public PlayerService(PlayerRepository players, ShiftRecordRepository shifts, DailyResultRepository dailyResults,
                         GameProperties properties, Clock clock) {
        this.players = players;
        this.shifts = shifts;
        this.dailyResults = dailyResults;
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

    /** Exclui a conta: o jogador e tudo dele (turnos, compras, ranking, sessões) somem do banco. */
    @Transactional
    public void delete(UUID id) {
        players.delete(get(id));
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
        player.award(Set.of(Medal.BRANCH));
        return player;
    }

    /** DAILY: o desafio do dia, jogado com o mesmo código do turno livre. */
    public enum Mode { CONTRACT, FREE, DAILY }

    /**
     * Resultado de uma execução já paga ao jogador.
     *
     * @param contract  contrato jogado (nulo no turno livre)
     * @param completed o contrato foi cumprido agora
     * @param payout    dinheiro creditado (recompensa do contrato ou faturamento do turno, meta incluída)
     * @param goal      meta do turno livre (nula no contrato)
     * @param bonus     parte do payout que veio de Marca forte e do nível do armazém
     * @param xp        experiência ganha no turno livre; {@code level}: nível do armazém depois dele
     * @param grade     nota do turno livre (nula no contrato); {@code previousBest}: recorde antes dele (no
     *                  desafio, o melhor resultado do dia)
     * @param medals    medalhas conquistadas agora
     * @param rank      posição deste resultado no ranking do desafio do dia (nula fora dele)
     */
    public record ShiftOutcome(Mode mode, int number, Contract contract, boolean completed, long payout,
                               Scenario scenario, RunResult result, long balance, ShiftGoal goal,
                               boolean goalAchieved, long bonus, long xp, int levelBefore, int level,
                               ShiftGrade grade, long previousBest, List<Medal> medals, Integer rank,
                               int caseNumber, int caseCount, String caseFailure) {

        public ShiftOutcome(Mode mode, int number, Contract contract, boolean completed, long payout,
                            Scenario scenario, RunResult result, long balance, ShiftGoal goal,
                            boolean goalAchieved, long bonus, long xp, int levelBefore, int level,
                            ShiftGrade grade, long previousBest, List<Medal> medals, Integer rank) {
            this(mode, number, contract, completed, payout, scenario, result, balance, goal, goalAchieved, bonus, xp,
                    levelBefore, level, grade, previousBest, medals, rank, 1, 1, null);
        }
    }

    /** Modo padrão: o contrato atual enquanto a trilha não acabou. */
    public static Mode defaultMode(Player player) {
        return Curriculum.finished(player.getContracts()) ? Mode.FREE : Mode.CONTRACT;
    }

    /**
     * Compila (pode lançar {@code CompileException} sem custo nenhum) e joga o contrato atual ou um turno livre.
     * Só pode ser usado o que a trilha já ensinou.
     */
    @Transactional
    public ShiftOutcome runShift(UUID id, String common, List<String> robotScripts, Mode requested, boolean practice) {
        Player player = get(id);
        player.touch(Instant.now(clock));
        Mode mode = requested == null ? defaultMode(player) : requested;
        if (practice && (mode != Mode.CONTRACT || !player.getContracts().contains("c05"))) {
            throw new GameRuleException("O treino de contratos abre após Doca escondida.");
        }
        if (mode == Mode.CONTRACT) {
            player.setContractScripts(common, robotScripts);
        } else {
            player.setScripts(common, robotScripts);
        }
        if (mode == Mode.DAILY) {
            return runDaily(player);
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
            requireFreeShifts(player);
            number = player.getShifts() + 1;
            scenario = WarehouseBuilder.scenario(player.holdings(), player.seed(), number);
        }

        var refusal = Curriculum.refusal(player.getContracts(), player.getKeptWords());
        boolean contractMode = mode == Mode.CONTRACT;
        Set<String> modules = new java.util.HashSet<>(stats.modules());
        if (contract != null) {
            modules.addAll(contract.modules());
        }
        FleetProgram fleet = FleetProgram.compile(
                contractMode ? player.getContractCode() : player.getCode(),
                contractMode ? player.getContractScripts() : player.getRobotScripts(),
                scenario.floor().robotStarts().size(), Simulation.natives(modules, refusal),
                Curriculum.vocabulary(player.getContracts(), player.getKeptWords()));
        RunResult result = Simulation.run(scenario, fleet, properties.limits(), modules, true);

        if (mode == Mode.CONTRACT) {
            // O mesmo código roda em cada mapa do contrato; o replay mostra o primeiro que falhou (ou o último).
            int caseIndex = 0;
            String failure = contract.failure(result, 0);
            while (failure == null && caseIndex + 1 < contract.caseCount()) {
                caseIndex++;
                scenario = contract.scenario(caseIndex);
                fleet = FleetProgram.compile(player.getContractCode(), player.getContractScripts(),
                        scenario.floor().robotStarts().size(), Simulation.natives(modules, refusal),
                        Curriculum.vocabulary(player.getContracts(), player.getKeptWords()));
                result = Simulation.run(scenario, fleet, properties.limits(), modules, true);
                failure = contract.failure(result, caseIndex);
            }
            boolean completed = failure == null;
            if (completed && !practice) {
                player.completeContract(contract.id(), contract.reward());
            }
            return new ShiftOutcome(mode, number, contract, completed, completed && !practice ? contract.reward() : 0,
                    scenario, result, player.getMoney(), null, false, 0, 0, player.reputation(), player.reputation(),
                    null, 0, List.of(), null, caseIndex + 1, contract.caseCount(), failure);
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
        int streak = player.countCleanShift(Medal.clean(result));
        Set<Medal> earned = new java.util.HashSet<>(Medal.earnedBy(result, scenario.floor().robotStarts().size(),
                streak, player.getShifts()));
        if (player.getBranch() > 1) {
            earned.add(Medal.BRANCH); // quem abriu filial antes de existirem medalhas
        }
        List<Medal> medals = player.award(earned);
        shifts.save(new ShiftRecord(player, number, result.status().name(), payout, result.delivered(),
                result.onTime(), result.totalOrders(), result.ticks(), goalAchieved, grade.name(), Instant.now(clock)));
        return new ShiftOutcome(mode, number, null, false, payout, scenario, result, player.getMoney(),
                goal, goalAchieved, bonus, xp, levelBefore, player.reputation(), grade, best == null ? 0 : best,
                medals, null);
    }

    private static void requireFreeShifts(Player player) {
        if (!player.getContracts().contains(Curriculum.FREE_SHIFTS)) {
            Contract unlock = Curriculum.find(Curriculum.FREE_SHIFTS).orElseThrow();
            throw new GameRuleException("Os turnos livres e o desafio do dia abrem depois do contrato %d (%s)."
                    .formatted(unlock.number(), unlock.title()));
        }
    }

    /** Dia do desafio (UTC). */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * Joga o desafio do dia com o código do turno livre. Só o melhor resultado do dia fica no ranking, e o
     * jogador recebe a diferença quando supera o próprio recorde: no dia todo, ganha o valor do melhor resultado.
     */
    private ShiftOutcome runDaily(Player player) {
        requireFreeShifts(player);
        DailyChallenge daily = DailyChallenge.of(today());
        Scenario scenario = daily.scenario();
        WarehouseBuilder.Stats stats = daily.stats();
        int robots = scenario.floor().robotStarts().size();
        FleetProgram fleet = FleetProgram.compile(player.getCode(), player.getRobotScripts(), robots,
                Simulation.natives(stats.modules(), Curriculum.refusal(player.getContracts(), player.getKeptWords())),
                Curriculum.vocabulary(player.getContracts(), player.getKeptWords()));
        RunResult result = Simulation.run(scenario, fleet, properties.limits(), stats.modules(), true);

        DailyResult best = dailyResults.findByPlayerIdAndDay(player.getId(), daily.day())
                .orElseGet(() -> new DailyResult(player.getId(), daily.day()));
        long previous = best.isNew() ? 0 : best.getEarnings();
        long payout = 0;
        if (result.delivered() > 0 && best.beatenBy(result.earnings(), result.ticks(), result.codeSize())) {
            payout = Math.max(0, result.earnings() - previous);
            best.record(result.earnings(), result.ticks(), result.codeSize(), result.delivered(),
                    result.totalOrders(), Instant.now(clock));
            dailyResults.save(best);
            player.earn(payout);
        }
        Integer rank = null;
        Set<Medal> earned = new java.util.HashSet<>(Medal.earnedBy(result, robots, 0, 0));
        if (result.delivered() > 0) {
            rank = (int) dailyResults.countAhead(daily.day(), result.earnings(), result.ticks(), result.codeSize()) + 1;
            earned.add(Medal.CHALLENGER);
            if (rank <= 3) {
                earned.add(Medal.PODIUM);
            }
        }
        int levelBefore = player.reputation();
        List<Medal> medals = player.award(earned);
        return new ShiftOutcome(Mode.DAILY, 0, null, false, payout, scenario, result, player.getMoney(), null,
                false, 0, 0, levelBefore, player.reputation(), ShiftGrade.of(result), previous, medals, rank);
    }

    /**
     * Situação do desafio do dia para um jogador.
     *
     * @param mine    melhor resultado dele hoje (nulo se ainda não jogou); {@code rank}: a posição dele
     * @param players quantos jogadores já entraram no ranking de hoje
     */
    public record DailyStatus(DailyChallenge challenge, Scenario scenario, WarehouseBuilder.Stats stats,
                              DailyResult mine, Integer rank, long players, List<DailyResult> top) { }

    @Transactional(readOnly = true)
    public DailyStatus daily(UUID id) {
        DailyChallenge daily = DailyChallenge.of(today());
        DailyResult mine = dailyResults.findByPlayerIdAndDay(id, daily.day()).orElse(null);
        Integer rank = mine == null ? null
                : (int) dailyResults.countAhead(daily.day(), mine.getEarnings(), mine.getTicks(), mine.getCodeSize()) + 1;
        return new DailyStatus(daily, daily.scenario(), daily.stats(), mine, rank, dailyResults.countByDay(daily.day()),
                dailyResults.findTop10ByDayOrderByEarningsDescTicksAscCodeSizeAscUpdatedAtAsc(daily.day()));
    }

    /**
     * Turnos automáticos enquanto o jogador esteve fora.
     *
     * @param minutes  tempo fora, em minutos
     * @param shifts   turnos simulados (um a cada {@link #AWAY_SHIFT}, até {@link #AWAY_CAP})
     * @param perShift pagamento de cada um (o próximo turno livre com o código salvo, a {@link #AWAY_RATE})
     * @param problem  por que não rendeu nada, quando o código salvo não compila
     */
    public record AwayReport(long minutes, int shifts, long perShift, long earnings, String problem) {
        static final AwayReport NONE = new AwayReport(0, 0, 0, 0, null);
    }

    /**
     * Paga os turnos que o armazém rodou sozinho desde a última atividade. O código salvo joga o próximo turno
     * livre uma vez (determinístico: mesma semente, mesmo resultado) e cada turno fora paga metade disso, sem
     * meta nem experiência. O tempo que não fecha um turno inteiro fica para a próxima vez.
     */
    @Transactional
    public AwayReport collectAway(UUID id) {
        Player player = get(id);
        Instant now = Instant.now(clock);
        Instant last = player.getLastSeen();
        if (last == null || !now.isAfter(last) || !player.getContracts().contains(Curriculum.FREE_SHIFTS)) {
            player.touch(now);
            return AwayReport.NONE;
        }
        Duration away = Duration.between(last, now);
        boolean capped = away.compareTo(AWAY_CAP) > 0;
        int count = (int) ((capped ? AWAY_CAP : away).toMinutes() / AWAY_SHIFT.toMinutes());
        if (count == 0) {
            return new AwayReport(away.toMinutes(), 0, 0, 0, null);
        }
        long perShift;
        String problem = null;
        try {
            perShift = awayShiftPayout(player);
        } catch (CompileException e) {
            perShift = 0;
            problem = e.getMessage();
        }
        player.earnShift(perShift * count);
        player.touch(capped ? now : last.plus(AWAY_SHIFT.multipliedBy(count)));
        return new AwayReport(away.toMinutes(), count, perShift, perShift * count, problem);
    }

    private long awayShiftPayout(Player player) {
        WarehouseBuilder.Stats stats = WarehouseBuilder.stats(player.holdings());
        Scenario scenario = WarehouseBuilder.scenario(player.holdings(), player.seed(), player.getShifts() + 1);
        FleetProgram fleet = FleetProgram.compile(player.getCode(), player.getRobotScripts(),
                scenario.floor().robotStarts().size(),
                Simulation.natives(stats.modules(), Curriculum.refusal(player.getContracts(), player.getKeptWords())),
                Curriculum.vocabulary(player.getContracts(), player.getKeptWords()));
        RunResult result = Simulation.run(scenario, fleet, properties.limits(), stats.modules());
        return Math.round(result.earnings() * stats.payoutMultiplier() * AWAY_RATE);
    }

    @Transactional
    public void saveCode(UUID id, String common, List<String> robotScripts, Mode mode) {
        Player player = get(id);
        player.touch(Instant.now(clock));
        if (mode == Mode.CONTRACT) {
            player.setContractScripts(common, robotScripts);
        } else {
            player.setScripts(common, robotScripts);
        }
    }
}

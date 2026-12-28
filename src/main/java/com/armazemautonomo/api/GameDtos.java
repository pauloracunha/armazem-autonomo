package com.armazemautonomo.api;

import com.armazemautonomo.economy.Branch;
import com.armazemautonomo.economy.Contract;
import com.armazemautonomo.economy.Curriculum;
import com.armazemautonomo.economy.Medal;
import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.economy.Reputation;
import com.armazemautonomo.economy.Upgrade;
import com.armazemautonomo.economy.UpgradeCatalog;
import com.armazemautonomo.economy.ShiftGoal;
import com.armazemautonomo.economy.WarehouseBuilder;
import com.armazemautonomo.player.Player;
import com.armazemautonomo.player.PlayerService;
import com.armazemautonomo.player.ShiftRecord;
import com.armazemautonomo.sim.Floor;
import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.Scenario;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Contratos JSON da API. */
public final class GameDtos {

    private GameDtos() {
    }

    public record Point(int x, int y) { }

    public record ShelfView(int x, int y, String item) { }

    /** @param sharedStock estantes do mesmo produto dividem um estoque só (mutador Estoque compartilhado) */
    public record FloorView(String id, int width, int height, List<String> tiles, List<ShelfView> shelves,
                            List<Point> docks, List<Point> robots, boolean sharedStock) {

        static FloorView of(Scenario scenario) {
            return of(scenario.floor(), scenario.rules().has(com.armazemautonomo.sim.Mutator.SHARED_STOCK));
        }

        static FloorView of(Floor floor, boolean sharedStock) {
            return new FloorView(floor.id(), floor.width(), floor.height(), floor.rows(),
                    floor.shelves().entrySet().stream()
                            .map(e -> new ShelfView(e.getKey().x(), e.getKey().y(), e.getValue()))
                            .sorted(Comparator.comparingInt(ShelfView::y).thenComparingInt(ShelfView::x))
                            .toList(),
                    floor.docks().stream().map(p -> new Point(p.x(), p.y())).toList(),
                    floor.robotStarts().stream().map(p -> new Point(p.x(), p.y())).toList(), sharedStock);
        }
    }

    /**
     * @param urgent   prazo bem mais curto que o normal do turno (e valor dobrado)
     * @param quantity unidades pedidas (pedido composto)
     */
    public record OrderView(String item, int arrival, int deadline, int value, boolean urgent, boolean golden,
                            int quantity) {

        static List<OrderView> of(Scenario scenario) {
            int normal = scenario.orders().stream().mapToInt(o -> o.deadline() - o.arrival()).max().orElse(0);
            return scenario.orders().stream()
                    .map(o -> new OrderView(o.item(), o.arrival(), o.deadline(), o.value(),
                            o.deadline() - o.arrival() < normal * 3 / 4, o.golden(), o.quantity()))
                    .toList();
        }
    }

    public record Requirement(String id, String name, boolean owned) { }

    /**
     * @param cost       preço da próxima compra (nas contínuas, do próximo nível)
     * @param repeatable melhoria contínua: nunca fica "instalada", só sobe de nível
     * @param level      níveis comprados (contínuas)
     */
    public record UpgradeView(String id, String category, String categoryLabel, String name, String description,
                              long cost, List<Requirement> requires, boolean owned, boolean available,
                              boolean affordable, boolean repeatable, int level) {

        static UpgradeView of(Upgrade upgrade, Player player) {
            Set<String> done = player.achievements();
            List<Requirement> requires = upgrade.requires().stream()
                    .map(id -> new Requirement(id, UpgradeCatalog.requirementName(id), done.contains(id)))
                    .toList();
            int level = player.level(upgrade.id());
            long cost = upgrade.costAt(level);
            return new UpgradeView(upgrade.id(), upgrade.category().name(), upgrade.category().label(),
                    upgrade.name(), upgrade.description(), cost, requires,
                    !upgrade.repeatable() && player.getUpgrades().contains(upgrade.id()),
                    UpgradeCatalog.requirementsMet(upgrade, done), player.getMoney() >= cost,
                    upgrade.repeatable(), level);
        }
    }

    public record MutatorView(String id, String name, String description, int bonusPercent, boolean active) { }

    /**
     * Filial atual e a próxima.
     *
     * @param multiplier     prestígio atual; {@code nextMultiplier}: o que valeria ao abrir a próxima agora
     * @param earnings       faturamento da filial atual; {@code required}: o mínimo para abrir a próxima
     * @param canOpen        já dá para abrir uma filial
     */
    public record BranchView(int number, double multiplier, double nextMultiplier, long earnings, long required,
                             boolean hasPavilion, boolean canOpen, List<MutatorView> mutators) {

        static BranchView of(Player player) {
            boolean pavilion = player.getUpgrades().contains(Branch.REQUIRED_UPGRADE);
            Set<Mutator> active = player.activeMutators();
            return new BranchView(player.getBranch(), player.prestige(),
                    Branch.multiplier(player.getBankedEarnings() + player.getBranchEarnings()),
                    player.getBranchEarnings(), Branch.REQUIRED_EARNINGS, pavilion,
                    pavilion && player.getBranchEarnings() >= Branch.REQUIRED_EARNINGS,
                    java.util.Arrays.stream(Mutator.values()).map(m -> new MutatorView(m.id(), m.label(),
                            m.description(), m.bonusPercent(), active.contains(m))).toList());
        }
    }

    public record MedalView(String id, String name, String description, boolean earned) {

        static MedalView of(Medal medal, boolean earned) {
            return new MedalView(medal.id(), medal.label(), medal.description(), earned);
        }

        static List<MedalView> of(List<Medal> medals) {
            return medals.stream().map(m -> of(m, true)).toList();
        }

        static List<MedalView> all(Player player) {
            Set<String> earned = player.getMedals();
            return java.util.Arrays.stream(Medal.values()).map(m -> of(m, earned.contains(m.id()))).toList();
        }
    }

    /**
     * Linha do ranking do desafio do dia. Os jogadores são anônimos: {@code name} vem de um resumo do id que
     * não revela o token.
     */
    public record RankEntry(int rank, String name, long earnings, int ticks, int codeSize, int delivered,
                            int totalOrders, boolean you) {

        static String nameOf(UUID player) {
            long h = (player.getMostSignificantBits() ^ player.getLeastSignificantBits()) * 0x9E3779B97F4A7C15L;
            return "Armazém %04X".formatted(h >>> 48);
        }
    }

    /** Quem está jogando: convidado ou conta Google (nome e e-mail só para o próprio jogador ver). */
    public record AccountView(String name, String email) {

        static AccountView of(com.armazemautonomo.player.Player player) {
            return new AccountView(player.getGoogleName(), player.getGoogleEmail());
        }
    }

    /**
     * Desafio do dia: o mesmo galpão e os mesmos pedidos para todos.
     *
     * @param mutator mutador do dia (nulo se não houver)
     * @param best    o melhor faturamento do jogador hoje (nulo se ainda não jogou); {@code rank}: a posição
     * @param players quantos jogadores já estão no ranking
     */
    public record DailyView(java.time.LocalDate day, MutatorView mutator, WarehouseBuilder.Stats stats,
                            FloorView floor, List<OrderView> orders, int maxTicks, Long best, Integer rank,
                            long players, List<RankEntry> top) {

        static DailyView of(PlayerService.DailyStatus status, UUID you) {
            var challenge = status.challenge();
            List<RankEntry> top = new java.util.ArrayList<>();
            for (int i = 0; i < status.top().size(); i++) {
                var r = status.top().get(i);
                top.add(new RankEntry(i + 1, RankEntry.nameOf(r.getPlayerId()), r.getEarnings(), r.getTicks(),
                        r.getCodeSize(), r.getDelivered(), r.getTotalOrders(), r.getPlayerId().equals(you)));
            }
            return new DailyView(challenge.day(),
                    challenge.mutator().map(m -> new MutatorView(m.id(), m.label(), m.description(),
                            m.bonusPercent(), true)).orElse(null),
                    status.stats(), FloorView.of(status.scenario()), OrderView.of(status.scenario()),
                    status.scenario().maxTicks(), status.mine() == null ? null : status.mine().getEarnings(),
                    status.rank(), status.players(), top);
        }
    }

    /** @param mutators ids dos mutadores da filial nova */
    public record BranchRequest(@Size(max = 10) List<@Size(max = 40) String> mutators) { }

    /**
     * Nível do armazém e a barra de experiência.
     *
     * @param levelStart XP total em que o nível atual começou; {@code nextLevel}: XP total do próximo
     */
    public record ReputationView(int level, long xp, long levelStart, long nextLevel, int bonusPercent) {

        static ReputationView of(Player player) {
            int level = player.reputation();
            return new ReputationView(level, player.getXp(), Reputation.threshold(level),
                    Reputation.threshold(level + 1),
                    (int) Math.round((Reputation.multiplier(level) - 1) * 100));
        }
    }

    public record HistoryEntry(int number, String status, long earnings, int delivered, int onTime, int totalOrders,
                               int ticks, boolean goal, String grade, Instant at) {

        static HistoryEntry of(ShiftRecord r) {
            return new HistoryEntry(r.getNumber(), r.getStatus(), r.getEarnings(), r.getDelivered(), r.getOnTime(),
                    r.getTotalOrders(), r.getTicks(), r.isGoalAchieved(), r.getGrade(), r.getCreatedAt());
        }
    }

    /** Item da trilha de contratos. */
    public record ContractSummary(String id, int number, String title, List<String> unlocks, long reward,
                                  boolean done, boolean current, String badge) { }

    /** Capítulo do contrato: número, título, posição e, no chefão, a medalha. */
    public record ChapterView(int number, String title, int position, int size, String badge) {

        static ChapterView of(Contract c) {
            return Curriculum.place(c).map(p -> new ChapterView(p.chapter().number(), p.chapter().title(),
                    p.position(), p.size(), p.boss() ? p.chapter().badge() : null)).orElse(null);
        }
    }

    /** O contrato atual, com a aula e o cenário. */
    public record ContractView(String id, int number, String title, String goal, List<String> lesson, String example,
                               List<String> unlocks, String hint, String starter, long reward, int maxTicks,
                               FloorView floor, List<OrderView> orders, List<String> expectedOutput,
                               ChapterView chapter, int cases, boolean broken, Set<String> modules) {

        static ContractView of(Contract c) {
            Scenario s = c.scenario();
            return new ContractView(c.id(), c.number(), c.title(), c.goal(), c.lesson(), c.example(), c.unlocks(),
                    c.hint(), c.starter(), c.reward(), c.maxTicks(), FloorView.of(s), OrderView.of(s), c.expectedOutput(),
                    ChapterView.of(c), c.caseCount(), Curriculum.startsBroken(c), c.modules());
        }
    }

    /** Uma palavra ou função da linguagem e o contrato que a ensina. */
    public record SyllabusEntry(String word, int contract, boolean learned) { }

    /**
     * Tudo que o cliente precisa para desenhar o armazém, a trilha e a loja.
     *
     * @param contract   contrato atual (nulo quando a trilha acabou)
     * @param freeShifts turnos livres já liberados
     * @param commonTab  a aba Comum já foi apresentada
     */
    /**
     * @param code / robotScripts                 scripts do turno livre
     * @param contractCode / contractRobots       scripts da trilha de contratos
     * @param bestTicks                           turno completo mais rápido (nulo se ainda não houve)
     * @param nextGoal                            meta opcional do próximo turno livre
     */
    /**
     * @param token   id do jogador para guardar no navegador (só convidado; com Google vale o token de sessão)
     * @param account conta Google vinculada, se houver
     */
    public record PlayerState(AccountView account, long money, int nextShift, long bestEarnings, Integer bestTicks,
                              String code, List<String> robotScripts,
                              String contractCode, List<String> contractRobots,
                              String starterRobot, GoalView nextGoal,
                              ContractView contract, List<ContractSummary> contracts, boolean freeShifts,
                              boolean commonTab, List<SyllabusEntry> syllabus,
                              WarehouseBuilder.Stats stats, FloorView floor, List<OrderView> nextOrders,
                              List<UpgradeView> upgrades, List<HistoryEntry> history,
                              ReputationView reputation, BranchView branch, List<MedalView> medals,
                              DailyView daily) { }

    /**
     * @param code   script comum (roda primeiro em todos os robôs)
     * @param robots script próprio de cada robô, pelo id; opcional (nulo mantém os salvos)
     */
    public record ShiftRequest(@NotNull @Size(max = 20_000) String code,
                               @Size(max = PlayerService.MAX_ROBOT_SCRIPTS) List<@Size(max = 20_000) String> robots,
                               PlayerService.Mode mode, Boolean practice) { }

    /** @param mode de qual modo é o código (padrão: turno livre) */
    public record CodeRequest(@NotNull @Size(max = 20_000) String code,
                              @Size(max = PlayerService.MAX_ROBOT_SCRIPTS) List<@Size(max = 20_000) String> robots,
                              PlayerService.Mode mode) { }

    /** Meta opcional do turno livre. */
    public record GoalView(String kind, String text, long reward, boolean achieved) {

        static GoalView of(ShiftGoal goal, boolean achieved) {
            return goal == null ? null : new GoalView(goal.kind().name(), goal.text(), goal.reward(), achieved);
        }
    }

    /**
     * @param earnings dinheiro creditado: recompensa do contrato cumprido ou faturamento do turno livre
     * @param contract id do contrato jogado (nulo no turno livre)
     */
    /**
     * @param bonus   parte de {@code earnings} que veio de Marca forte e do nível do armazém
     * @param xp      experiência ganha; {@code levelBefore}/{@code level}: nível do armazém antes e depois
     * @param grade   nota do turno livre (S, A, B, C; nula no contrato)
     * @param score   fração dos pontos possíveis que deu a nota (0 a 1)
     * @param previousBest recorde de faturamento antes deste turno (0 se nenhum); no desafio, o melhor do dia
     * @param medals  medalhas conquistadas neste turno
     * @param rank    posição deste resultado no ranking do desafio do dia (nula fora dele)
     */
    public record ShiftResponse(PlayerService.Mode mode, int number, String contract, boolean completed,
                                long earnings, long balance, FloorView floor, List<OrderView> orders,
                                int maxTicks, RunResult result, GoalView goal, long bonus, long xp,
                                int levelBefore, int level, String grade, double score, long previousBest,
                                List<MedalView> medals, Integer rank, int caseNumber, int caseCount,
                                String caseFailure, List<String> expectedOutput) { }
}

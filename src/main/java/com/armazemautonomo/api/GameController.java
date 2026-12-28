package com.armazemautonomo.api;

import com.armazemautonomo.api.GameDtos.CodeRequest;
import com.armazemautonomo.api.GameDtos.FloorView;
import com.armazemautonomo.api.GameDtos.GoalView;
import com.armazemautonomo.api.GameDtos.HistoryEntry;
import com.armazemautonomo.api.GameDtos.OrderView;
import com.armazemautonomo.api.GameDtos.PlayerState;
import com.armazemautonomo.api.GameDtos.ShiftRequest;
import com.armazemautonomo.api.GameDtos.ShiftResponse;
import com.armazemautonomo.api.GameDtos.UpgradeView;
import com.armazemautonomo.api.GameDtos.ContractSummary;
import com.armazemautonomo.api.GameDtos.ContractView;
import com.armazemautonomo.api.GameDtos.SyllabusEntry;
import com.armazemautonomo.auth.AuthWebConfig;
import com.armazemautonomo.auth.CurrentPlayer;
import com.armazemautonomo.economy.Contract;
import com.armazemautonomo.economy.Curriculum;
import com.armazemautonomo.economy.ShiftGrade;
import com.armazemautonomo.economy.UpgradeCatalog;
import com.armazemautonomo.economy.WarehouseBuilder;
import com.armazemautonomo.player.Player;
import com.armazemautonomo.player.PlayerService;
import com.armazemautonomo.sim.Scenario;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;
import java.util.UUID;

/**
 * API do jogo. Só joga quem entrou com o Google: o cabeçalho {@value #TOKEN} leva o token de sessão
 * (veja {@link com.armazemautonomo.auth.AuthService}). O jogador nasce no primeiro login.
 */
@RestController
@RequestMapping("/api/players")
public class GameController {

    static final String TOKEN = AuthWebConfig.TOKEN_HEADER;

    private final PlayerService service;

    public GameController(PlayerService service) {
        this.service = service;
    }

    @GetMapping("/me")
    public PlayerState me(@CurrentPlayer UUID token) {
        return state(service.get(token));
    }

    /** Exclui a conta e todo o progresso. Não tem volta. */
    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@CurrentPlayer UUID token) {
        service.delete(token);
    }

    @PostMapping("/me/upgrades/{upgradeId}")
    public PlayerState purchase(@CurrentPlayer UUID token, @PathVariable String upgradeId) {
        service.purchase(token, upgradeId);
        return state(service.get(token));
    }

    @PostMapping("/me/branches")
    public PlayerState openBranch(@CurrentPlayer UUID token, @Valid @RequestBody GameDtos.BranchRequest request) {
        service.openBranch(token, request.mutators());
        return state(service.get(token));
    }

    @PostMapping("/me/shifts")
    public ShiftResponse runShift(@CurrentPlayer UUID token, @Valid @RequestBody ShiftRequest request) {
        PlayerService.ShiftOutcome outcome = service.runShift(token, request.code(), request.robots(), request.mode(), Boolean.TRUE.equals(request.practice()));
        Scenario scenario = outcome.scenario();
        return new ShiftResponse(outcome.mode(), outcome.number(),
                outcome.contract() == null ? null : outcome.contract().id(), outcome.completed(),
                outcome.payout(), outcome.balance(), FloorView.of(scenario), OrderView.of(scenario),
                scenario.maxTicks(), outcome.result(), GoalView.of(outcome.goal(), outcome.goalAchieved()),
                outcome.bonus(), outcome.xp(), outcome.levelBefore(), outcome.level(),
                outcome.grade() == null ? null : outcome.grade().name(),
                outcome.grade() == null ? 0 : ShiftGrade.score(outcome.result()), outcome.previousBest(),
                GameDtos.MedalView.of(outcome.medals()), outcome.rank(), outcome.caseNumber(), outcome.caseCount(),
                outcome.caseFailure(), outcome.contract() == null ? java.util.List.<String>of()
                        : outcome.contract().expectedOutput(outcome.caseNumber() - 1));
    }

    /** Paga os turnos automáticos desde a última atividade (o cliente chama ao abrir o jogo). */
    @PostMapping("/me/away")
    public PlayerService.AwayReport away(@CurrentPlayer UUID token) {
        return service.collectAway(token);
    }

    @PutMapping("/me/code")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveCode(@CurrentPlayer UUID token, @Valid @RequestBody CodeRequest request) {
        service.saveCode(token, request.code(), request.robots(),
                request.mode() == null || request.mode() == PlayerService.Mode.DAILY
                        ? PlayerService.Mode.FREE : request.mode());
    }

    private PlayerState state(Player player) {
        Scenario next = service.nextScenario(player.getId());
        Set<String> done = player.getContracts();
        Contract current = Curriculum.current(done).orElse(null);
        Set<String> learned = Curriculum.learned(done, player.getKeptWords());
        // o id só serve de token para convidado; conta Google usa o token de sessão
        return new PlayerState(GameDtos.AccountView.of(player),
                player.getMoney(), player.getShifts() + 1,
                service.bestEarnings(player.getId()), service.bestTicks(player.getId()),
                player.getCode(), player.getRobotScripts(),
                player.getContractCode(), player.getContractScripts(),
                PlayerService.starterFor(player),
                GoalView.of(service.nextGoal(player.getId()), false),
                current == null ? null : ContractView.of(current),
                Curriculum.all().stream().map(c -> new ContractSummary(c.id(), c.number(), c.title(), c.unlocks(),
                        c.reward(), done.contains(c.id()), c == current,
                        Curriculum.place(c).filter(Curriculum.Place::boss).map(p -> p.chapter().badge()).orElse(null)))
                        .toList(),
                done.contains(Curriculum.FREE_SHIFTS),
                done.contains(Curriculum.COMMON_TAB) || (current != null && current.id().equals(Curriculum.COMMON_TAB)),
                Curriculum.syllabus().stream().map(w -> new SyllabusEntry(w,
                        Curriculum.teacherOf(w).map(Contract::number).orElse(0), learned.contains(w))).toList(),
                WarehouseBuilder.stats(player.holdings()), FloorView.of(next), OrderView.of(next),
                UpgradeCatalog.all().stream().map(u -> UpgradeView.of(u, player)).toList(),
                service.history(player.getId()).stream().map(HistoryEntry::of).toList(),
                GameDtos.ReputationView.of(player), GameDtos.BranchView.of(player),
                GameDtos.MedalView.all(player), GameDtos.DailyView.of(service.daily(player.getId()), player.getId()));
    }
}

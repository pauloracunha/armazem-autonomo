package com.armazemautonomo.player;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import com.armazemautonomo.economy.Branch;
import com.armazemautonomo.economy.Medal;
import com.armazemautonomo.economy.Reputation;
import com.armazemautonomo.sim.Mutator;
import com.armazemautonomo.economy.WarehouseBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Jogador anônimo: o id é também o token que o navegador guarda. */
@Entity
@Table(name = "players")
public class Player {

    @Id
    private UUID id;

    @Column(nullable = false)
    private long money;

    /** Conta Google vinculada (sub: id estável da conta); nulo para convidado. */
    @Column(name = "google_sub")
    private String googleSub;

    @Column(name = "google_email", length = 320)
    private String googleEmail;

    @Column(name = "google_name", length = 200)
    private String googleName;

    /** Turnos já jogados (e número do próximo turno, que define os pedidos). */
    @Column(nullable = false)
    private int shifts;

    /** Script comum: roda primeiro em todos os robôs. */
    @Column(length = 20_000)
    private String code;

    /** Script próprio de cada robô, na ordem dos ids (pode ter mais entradas que robôs atuais). */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_robot_scripts", joinColumns = @JoinColumn(name = "player_id"))
    @OrderColumn(name = "slot")
    @Column(name = "code", nullable = false, length = 20_000)
    private List<String> robotScripts = new ArrayList<>();

    /** Código da trilha de contratos (os mapas são outros, então fica separado do turno livre). */
    @Column(name = "contract_code", nullable = false, length = 20_000)
    private String contractCode = "";

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_contract_scripts", joinColumns = @JoinColumn(name = "player_id"))
    @OrderColumn(name = "slot")
    @Column(name = "code", nullable = false, length = 20_000)
    private List<String> contractScripts = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Bloqueio otimista: duas compras simultâneas não gastam o mesmo dinheiro duas vezes. */
    @Version
    private long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_upgrades", joinColumns = @JoinColumn(name = "player_id"))
    @Column(name = "upgrade_id", nullable = false, length = 40)
    private Set<String> upgrades = new HashSet<>();

    /** Níveis comprados das melhorias contínuas (repetíveis). */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_upgrade_levels", joinColumns = @JoinColumn(name = "player_id"))
    @MapKeyColumn(name = "upgrade_id", length = 40)
    @Column(name = "level", nullable = false)
    private Map<String, Integer> upgradeLevels = new HashMap<>();

    /** Experiência acumulada nas entregas: define o nível do armazém. */
    @Column(nullable = false)
    private long xp;

    /** Número da filial atual (1 = o primeiro galpão). */
    @Column(nullable = false)
    private int branch = 1;

    /** Faturamento das filiais já fechadas: define o multiplicador de prestígio. */
    @Column(name = "banked_earnings", nullable = false)
    private long bankedEarnings;

    /** Faturamento dos turnos livres da filial atual. */
    @Column(name = "branch_earnings", nullable = false)
    private long branchEarnings;

    /** Mutadores ligados na filial atual. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_mutators", joinColumns = @JoinColumn(name = "player_id"))
    @Column(name = "mutator_id", nullable = false, length = 40)
    private Set<String> mutators = new HashSet<>();

    /** Última atividade (turno jogado, código salvo, turnos de ausência recebidos); nulo antes da primeira. */
    @Column(name = "last_seen")
    private Instant lastSeen;

    /** Turnos livres seguidos com entregas e sem batida. */
    @Column(name = "clean_streak", nullable = false)
    private int cleanStreak;

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_medals", joinColumns = @JoinColumn(name = "player_id"))
    @Column(name = "medal_id", nullable = false, length = 40)
    private Set<String> medals = new HashSet<>();

    /** Módulos que o jogador já teve em alguma filial: as funções deles continuam liberadas no código. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_learned_modules", joinColumns = @JoinColumn(name = "player_id"))
    @Column(name = "module_id", nullable = false, length = 40)
    private Set<String> learnedModules = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_contracts", joinColumns = @JoinColumn(name = "player_id"))
    @Column(name = "contract_id", nullable = false, length = 20)
    private Set<String> contracts = new HashSet<>();

    /** Palavras que o jogador já usava quando a trilha as passou para um contrato mais adiante. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "player_kept_words", joinColumns = @JoinColumn(name = "player_id"))
    @Column(name = "word", nullable = false, length = 20)
    private Set<String> keptWords = new HashSet<>();

    protected Player() {
    }

    /** Jogador novo: código da trilha (comum + robôs); o do turno livre começa vazio. */
    public Player(UUID id, String contractCode, List<String> contractScripts, Instant createdAt) {
        this.id = id;
        this.code = "";
        this.contractCode = contractCode;
        this.contractScripts = new ArrayList<>(contractScripts);
        this.createdAt = createdAt;
    }

    /** Semente estável dos pedidos deste jogador. */
    public long seed() {
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
    }

    public void earn(long amount) {
        money += amount;
    }

    public void buy(String upgradeId, long cost) {
        if (cost > money) {
            throw new IllegalStateException("Saldo insuficiente");
        }
        money -= cost;
        upgrades.add(upgradeId);
    }

    /** Compra mais um nível de uma melhoria contínua. */
    public void buyLevel(String upgradeId, long cost) {
        if (cost > money) {
            throw new IllegalStateException("Saldo insuficiente");
        }
        money -= cost;
        upgradeLevels.merge(upgradeId, 1, Integer::sum);
    }

    public Map<String, Integer> getUpgradeLevels() {
        return Map.copyOf(upgradeLevels);
    }

    public int level(String upgradeId) {
        return upgradeLevels.getOrDefault(upgradeId, 0);
    }

    public long getXp() {
        return xp;
    }

    public void gainXp(long amount) {
        xp += amount;
    }

    /** Nível do armazém. */
    public int reputation() {
        return Reputation.level(xp);
    }

    /** Melhorias, níveis, reputação e a filial: o que monta o armazém. */
    public WarehouseBuilder.Holdings holdings() {
        return new WarehouseBuilder.Holdings(upgrades, upgradeLevels, reputation(), activeMutators(), prestige(),
                learnedModules);
    }

    public Set<Mutator> activeMutators() {
        return mutators.stream().map(Mutator::find).flatMap(java.util.Optional::stream)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public double prestige() {
        return Branch.multiplier(bankedEarnings);
    }

    /** Faturamento de turno livre: conta para o saldo e para a filial atual. */
    public void earnShift(long amount) {
        money += amount;
        branchEarnings += amount;
    }

    /**
     * Abre uma filial nova: o faturamento da atual vai para o prestígio; dinheiro, melhorias (menos as de
     * {@code keep}) e níveis zeram; código, contratos e XP continuam.
     */
    public void openBranch(Set<String> keep, Set<Mutator> chosen) {
        // as funções que o jogador já usou continuam compilando na filial nova
        learnedModules.addAll(WarehouseBuilder.stats(holdings()).modules());
        bankedEarnings += branchEarnings;
        branchEarnings = 0;
        branch++;
        money = 0;
        upgrades.retainAll(keep);
        upgradeLevels.clear();
        mutators.clear();
        chosen.forEach(m -> mutators.add(m.id()));
    }

    public Instant getLastSeen() {
        return lastSeen;
    }

    public void touch(Instant at) {
        lastSeen = at;
    }

    public int getCleanStreak() {
        return cleanStreak;
    }

    /** Atualiza a sequência de turnos livres sem batida e devolve o novo valor. */
    public int countCleanShift(boolean clean) {
        cleanStreak = clean ? cleanStreak + 1 : 0;
        return cleanStreak;
    }

    public Set<String> getLearnedModules() {
        return Set.copyOf(learnedModules);
    }

    public Set<String> getMedals() {
        return Set.copyOf(medals);
    }

    /** Guarda as medalhas ainda não conquistadas, dá a experiência de cada uma e devolve só as novas. */
    public List<Medal> award(java.util.Collection<Medal> earned) {
        List<Medal> fresh = earned.stream().filter(m -> medals.add(m.id())).sorted().toList();
        xp += Medal.XP * fresh.size();
        return fresh;
    }

    public int getBranch() {
        return branch;
    }

    public long getBankedEarnings() {
        return bankedEarnings;
    }

    public long getBranchEarnings() {
        return branchEarnings;
    }

    public int nextShift() {
        return ++shifts;
    }

    /** Vincula este jogador a uma conta Google; nome e e-mail só servem para mostrar quem entrou. */
    public void linkGoogle(String sub, String email, String name) {
        if (googleSub != null && !googleSub.equals(sub)) {
            throw new IllegalStateException("Jogador já vinculado a outra conta Google");
        }
        googleSub = sub;
        googleEmail = email;
        googleName = name;
    }

    /** Convidado antigo (de antes do login obrigatório): ainda sem conta Google. */
    public boolean isGuest() {
        return googleSub == null;
    }

    public String getGoogleEmail() {
        return googleEmail;
    }

    public String getGoogleName() {
        return googleName;
    }

    public UUID getId() {
        return id;
    }

    public long getMoney() {
        return money;
    }

    public int getShifts() {
        return shifts;
    }

    public String getCode() {
        return code;
    }

    public List<String> getRobotScripts() {
        return List.copyOf(robotScripts);
    }

    public String getContractCode() {
        return contractCode;
    }

    public List<String> getContractScripts() {
        return List.copyOf(contractScripts);
    }

    /** Salva os scripts do turno livre; {@code null} em robots mantém os scripts por robô atuais. */
    public void setScripts(String common, List<String> robots) {
        this.code = common;
        replace(robotScripts, robots);
    }

    /** Salva os scripts da trilha de contratos. */
    public void setContractScripts(String common, List<String> robots) {
        this.contractCode = common == null ? "" : common;
        replace(contractScripts, robots);
    }

    private static void replace(List<String> target, List<String> robots) {
        if (robots != null) {
            target.clear();
            robots.forEach(r -> target.add(r == null ? "" : r));
        }
    }

    public Set<String> getUpgrades() {
        return Set.copyOf(upgrades);
    }

    public Set<String> getKeptWords() {
        return Set.copyOf(keptWords);
    }

    public Set<String> getContracts() {
        return Set.copyOf(contracts);
    }

    /** Melhorias e contratos concluídos: o que conta para os requisitos da árvore. */
    public Set<String> achievements() {
        Set<String> all = new HashSet<>(upgrades);
        all.addAll(contracts);
        return all;
    }

    public void completeContract(String contractId, long reward) {
        if (contracts.add(contractId)) {
            money += reward;
        }
    }
}

package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;

/** Built once per changed project on the reactor worker. Only one viewer-specific page leaves the server. */
public final class HubReactorScores {
    public static final int BOTH = 2, SIZE = 5;
    // Both sides of a 108-row bill can exceed 2^31 units. Pages index Java lists.
    static final int MAX_ENTRIES = Integer.MAX_VALUE - SIZE;
    public enum Tab { MINE, PLAYERS, TEAMS, HISTORY }
    public record Counts(int normal, int expert) {
        public int total(int scope) { return scope == BOTH ? normal + expert : scope == 0 ? normal : expert; }
    }
    public record Rank(int place, String name, Counts scores, boolean mine) {}
    public record Payment(int side, int material, int amount, long time, String team) {}
    public record Page(int count, int place, Counts scores, int deliveries, List<Counts> materials,
                       List<Rank> ranks, List<Payment> history) {
        public Page {
            materials = List.copyOf(materials);
            ranks = List.copyOf(ranks);
            history = List.copyOf(history);
        }
        public int pages() { return Math.max(1, (count + SIZE - 1) / SIZE); }
    }

    private record TeamKey(int side, UUID id) {}
    private class Tally {
        final UUID id;
        String name = "";
        final int[][] amounts = new int[rules.bill(project).size()][2];
        void add(int side, int mat, int amount, int goal) {
            var row = amounts[mat];
            int weight=weights[mat];
            // Round once per material, independently of the size and number of deliveries.
            points[side] -= (int)((long)row[side]*weight/goal);
            row[side] += amount;
            points[side] += (int)((long)row[side]*weight/goal);
        }
        final int[] points = new int[2];
        final int[] places = new int[3];

        Tally(UUID id) { this.id = id; }
        Counts scores() { return new Counts(points[0], points[1]); }
        int total(int scope) { return scope == BOTH ? points[0] + points[1] : points[scope]; }
    }
    private final class Player extends Tally {
        final List<Payment> payments = new ArrayList<>();
        final Set<Tally> teams = new HashSet<>();
        Player(UUID id) { super(id); }
    }

    private final Map<UUID, Player> players = new HashMap<>();
    private final Map<TeamKey, Tally> teams = new HashMap<>();
    private final List<List<Tally>> playerBoards = new ArrayList<>(), teamBoards = new ArrayList<>();
    private final HubReactorRules rules;
    private final HubReactorChain project;
    private final int[] weights;

    HubReactorScores(boolean demo) { this(demo, HubReactorChain.REACTOR); }
    HubReactorScores(boolean demo, HubReactorChain project) {
        this(HubReactorRules.defaults(demo),project);
    }
    HubReactorScores(HubReactorRules rules, HubReactorChain project) {
        this.rules = rules;
        this.project = project;
        this.weights=new int[rules.bill(project).size()];
        for (int i=0;i<weights.length;i++) weights[i]=rules.points(project,i);
    }

    // Receipts arrive in reverse chronological order so the latest known name wins.
    void add(UUID id, Author author, int side, Material mat, int accepted, long time) {
        add(id,author,side,HubReactorMaterial.index(rules.bill(project),mat.ids.get(0)),accepted,time);
    }
    void add(UUID id, Author author, int side, int mat, int accepted, long time) {
        if (accepted <= 0) return;
        int goal = rules.bill(project).get(mat).goal(side);
        Player player = players.computeIfAbsent(id, Player::new);
        if (player.name.isEmpty()) player.name = author.name();
        player.add(side, mat, accepted, goal);
        String teamName = "";
        if (author.team() != null) {
            teamName = author.teamName().isBlank() ? "Команда" : author.teamName();
            Tally team = teams.computeIfAbsent(new TeamKey(side, author.team()), k -> new Tally(k.id()));
            if (team.name.isEmpty()) team.name = teamName;
            team.add(side, mat, accepted, goal);
            player.teams.add(team);
        }
        player.payments.add(new Payment(side, mat, accepted, time, teamName));
    }

    // Shared rows carry a single value on the wire. They never enter either factory ranking.
    void crystals(UUID id, int mat, int amount) {
        if (mat<0 || !rules.bill(project).get(mat).resonance() || amount<1)
            throw new IllegalArgumentException("Invalid personal resonance total");
        players.computeIfAbsent(id,Player::new).amounts[mat][0]=amount;
    }

    HubHorizonArchive.Roll memorial;
    String firstShipment = "";

    /** Materialize the permanent roll once on the worker, never once per nearby spectator. */
    HubHorizonArchive.Roll roll() {
        var people = new HashMap<UUID,HubHorizon.Personal>();
        var bill = rules.bill(project);
        for (var p : players.values()) {
            int crystals=0;
            for (int i=0;i<bill.size();i++) if (bill.get(i).resonance()) crystals+=p.amounts[i][0];
            people.put(p.id,new HubHorizon.Personal(p.points[0],p.points[1],p.places[BOTH],p.payments.size(),crystals));
        }
        return new HubHorizonArchive.Roll(podium(playerBoards.get(BOTH)),podium(teamBoards.get(BOTH)),
                firstShipment,Map.copyOf(people));
    }

    private List<HubHorizon.Entry> podium(List<Tally> board) {
        return board.stream().limit(3).map(t -> new HubHorizon.Entry(t.id,
                t.name.isBlank() ? "Инженер " + t.id.toString().substring(0,6) : t.name,
                t.places[BOTH],t.total(BOTH),t.points[0]==0 ? 1 : t.points[1]==0 ? 0 : 2)).toList();
    }

    HubReactorScores finish() {
        for (int scope = 0; scope <= BOTH; scope++) {
            playerBoards.add(board(players.values(), scope));
            teamBoards.add(board(teams.values(), scope));
        }
        return this;
    }

    private static List<Tally> board(Iterable<? extends Tally> entries, int scope) {
        List<Tally> result = new ArrayList<>();
        for (Tally t : entries) if (t.total(scope) > 0) result.add(t);
        result.sort(Comparator.comparingInt((Tally t) -> t.total(scope)).reversed()
                .thenComparing(t -> t.name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(t -> t.id).thenComparingInt(t -> t.points[0]));
        int previous = 0, place = 0;
        for (int i = 0; i < result.size(); i++) {
            Tally row = result.get(i);
            if (row.total(scope) != previous) place = i + 1;
            row.places[scope] = place;
            previous = row.total(scope);
        }
        return result;
    }

    Page page(UUID viewer, Tab tab, int scope, int page, Function<UUID, String> legacyName) {
        Player self = players.get(viewer);
        int start = page * SIZE;
        List<Counts> materials = new ArrayList<>();
        List<Rank> ranks = new ArrayList<>();
        List<Payment> history = List.of();
        int count = 0;
        if (tab == Tab.MINE) {
            for (int i=0;i<rules.bill(project).size();i++) {
                int[] amounts = self == null ? null : self.amounts[i];
                materials.add(amounts == null ? new Counts(0, 0) : new Counts(amounts[0], amounts[1]));
            }
        } else if (tab == Tab.HISTORY && self != null) {
            count = self.payments.size();
            history = self.payments.subList(Math.min(start, count), Math.min(start + SIZE, count));
        } else if (tab == Tab.PLAYERS || tab == Tab.TEAMS) {
            List<Tally> board = (tab == Tab.PLAYERS ? playerBoards : teamBoards).get(scope);
            count = board.size();
            for (int i = start; i < Math.min(start + SIZE, count); i++) {
                Tally row = board.get(i);
                boolean mine = self != null && (row == self || self.teams.contains(row));
                String name = row.name.isBlank() ? legacyName.apply(row.id) : row.name;
                ranks.add(new Rank(row.places[scope], name, row.scores(), mine));
            }
        }
        return new Page(count, self == null ? 0 : self.places[scope], self == null ? new Counts(0, 0) : self.scores(),
                self == null ? 0 : self.payments.size(), materials, ranks, history);
    }
}

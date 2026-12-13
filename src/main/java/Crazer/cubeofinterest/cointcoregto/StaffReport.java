package Crazer.cubeofinterest.cointcoregto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.StaffActivity.*;

final class StaffReport {
    static final String USAGE = "/staffstats [7|14] [all|normal|expert] [страница] или /staffstats <ник> [7|14] [all|normal|expert]";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(MSK);
    private static final int PAGE_SIZE = 6;
    record Query(String name, int days, String scope, int page) {
        static Query parse(String args) {
            String[] parts = args.isBlank() ? new String[0] : args.strip().split("\\s+");
            int i = 0;
            String name = "";
            if (i < parts.length && !parts[i].matches("[0-9]+|(?i:all|normal|expert)")) name = parts[i++];
            if (!name.matches("[a-zA-Z0-9_.-]{0,64}")) throw new IllegalArgumentException();
            int days = i < parts.length && parts[i].matches("[0-9]+") ? Integer.parseInt(parts[i++]) : 7;
            String scope = i < parts.length ? parts[i++].toLowerCase(Locale.ROOT) : "all";
            int page = i < parts.length && name.isEmpty() ? Integer.parseInt(parts[i++]) : 1;
            if (i != parts.length || (days != 7 && days != 14) || !scope.matches("normal|expert|all") || page < 1)
                throw new IllegalArgumentException();
            return new Query(name, days, scope, page);
        }
    }

    private static final class Totals {
        long active, afk, login, seen;
        int local, global, trade, tp;
        String name;
        void add(Row r, LocalDate first) {
            if (name == null || r.seen() >= seen) {
                name = r.name();
                seen = r.seen();
            }
            login = Math.max(login, r.login());
            if (r.key().day().isBefore(first)) return;
            active += r.active();
            afk += r.afk();
            local += r.local();
            global += r.global();
            trade += r.trade();
            tp += r.tp();
        }
        String time() {
            return "§a" + duration(active) + " §7актив · §e" + duration(afk) + " §7AFK";
        }
        String counters() {
            return "§7Чат §f" + (local + global + trade) + " §8(§aL " + local + " §6G " + global
                    + " §b$ " + trade + "§8) §7· ТП §f" + tp;
        }
    }

    static String duration(long ms) {
        if (ms < 60_000) return ms / 1000 + "с";
        long min = ms / 60_000;
        return min < 60 ? min + "м" : min / 60 + "ч " + min % 60 + "м";
    }

    static List<String> render(List<Row> rows, Query query, LocalDate today, String normal, String expert) {
        LocalDate first = today.minusDays(query.days - 1);
        String scope = switch (query.scope) {
            case "normal" -> "Normal";
            case "expert" -> "Expert";
            default -> "Normal + Expert";
        };
        var people = new HashMap<UUID, Totals>();
        for (Row r : rows) {
            if (r.key().day().isAfter(today) || (!normal.equals(r.node()) && !expert.equals(r.node()))) continue;
            if (query.scope.equals("normal") && !normal.equals(r.node())) continue;
            if (query.scope.equals("expert") && !expert.equals(r.node())) continue;
            people.computeIfAbsent(r.player(), k -> new Totals()).add(r, first);
        }
        var result = new ArrayList<String>();
        result.add("§6Модерация §8· §f" + scope + " §8· §f" + query.days + " дн. §7МСК");
        if (query.name.isEmpty()) {
            if (people.isEmpty()) return List.of("§7Нет данных о сотрудниках за последние 30 дней на " + scope + ".");
            var ranked = people.values().stream().sorted(Comparator.comparingLong((Totals t) -> t.active)
                    .thenComparing(t -> t.name, String.CASE_INSENSITIVE_ORDER)).toList();
            int pages = (ranked.size() + PAGE_SIZE - 1) / PAGE_SIZE;
            if (query.page > pages) return List.of("§cВсего страниц " + pages);
            for (int i = (query.page - 1) * PAGE_SIZE; i < Math.min(ranked.size(), query.page * PAGE_SIZE); i++) {
                var t = ranked.get(i);
                result.add("§f" + t.name + " §7· " + t.time() + " §7· чат §f" + (t.local+t.global+t.trade) + " §7· ТП §f" + t.tp);
                result.add("  §7Последний онлайн §f" + DATE.format(Instant.ofEpochMilli(t.seen)));
            }
            result.add("§7Стр. " + query.page + "/" + pages + (query.page < pages
                    ? " §e/staffstats " + query.days + " " + query.scope + " " + (query.page + 1)
                    : " §e/staffstats <ник> " + query.days + " " + query.scope));
            return result;
        }
        var matches = people.entrySet().stream().filter(e -> e.getValue().name.equalsIgnoreCase(query.name)).toList();
        if (matches.isEmpty()) return List.of("§7Нет данных о сотруднике за последние 30 дней на " + scope + ".");
        if (matches.size() != 1) return List.of("§cНик соответствует нескольким аккаунтам. Уточните сервер.");
        UUID player = matches.get(0).getKey();
        var total = matches.get(0).getValue();
        result.add("§f" + total.name + " §7· вход §f" + DATE.format(Instant.ofEpochMilli(total.login))
                + " §7· последний онлайн §f" + DATE.format(Instant.ofEpochMilli(total.seen)));
        result.add("§7Всего §f" + duration(total.active + total.afk) + " §7· " + total.time());
        result.add(total.counters());
        if (query.scope.equals("all")) {
            for (String node : List.of(normal, expert)) {
                Totals t = new Totals();
                for (Row r : rows) if (r.node().equals(node) && player.equals(r.player()) && !r.key().day().isAfter(today))
                    t.add(r, first);
                result.add((node.equals(normal) ? "§bNormal" : "§dExpert") +
                        (t.name == null ? " §7· нет данных" : " §7· " + t.time()));
                if (t.name != null) result.add("  " + t.counters());
            }
        }
        return result;
    }
}

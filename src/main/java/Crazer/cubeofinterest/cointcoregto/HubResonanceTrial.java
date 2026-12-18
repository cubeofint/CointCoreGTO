package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;

/** A single operator's rehearsal. No database or season references, even for crafting. */
final class HubResonanceTrial {
    final UUID token = UUID.randomUUID();
    HubResonanceSession session=new HubResonanceSession(token,0);
    private long deadline;
    private Profile tool = Profile.START;
    private int carry, crystals;

    HubResonanceTrial(long now, int minutes) {
        if (minutes < 1 || minutes > 120) throw new IllegalArgumentException("minutes");
        deadline = now + minutes * HubResonanceRules.MINUTE;
    }

    long left(long now) { return Math.max(0, deadline - now); }
    void rehearse(HubUmbraEvent.Kind kind,long now) {
        if(kind==HubUmbraEvent.Kind.EVAC) deadline=Math.min(deadline,now+60000);
        session.anomaly.rehearse(kind,now);
    }
    boolean valid(long now, boolean operator, boolean publicGate) {
        return operator && !publicGate && left(now) > 0;
    }
    Profile tool() { return tool; }
    int crystals() { return crystals; }

    void reset() {
        session=new HubResonanceSession(token,0);
        tool = Profile.START;
        carry = crystals = 0;
    }

    void level(int level) {
        if (level < 1 || level > LEVELS.size()) throw new IllegalArgumentException("level");
        tool = new Profile(LEVELS.get(level - 1), 0, true);
    }

    Profile forge(UUID request) {
        if (!token.equals(request)) return null;
        return tool = tool.forge();
    }

    int mine(HubResonanceRules rules, Score score) {
        return mine(rules,score,HubResonanceSession.Boost.NONE);
    }

    int mine(HubResonanceRules rules, Score score,HubResonanceSession.Boost boost) {
        if (!score.success()) return 0;
        var yield = rules.yieldFor(1, carry, Integer.MAX_VALUE, tool.bonus() + score.bonus(),boost);
        carry = yield.carry();
        crystals += yield.paid();
        tool = tool.earn(yield.paid(), score);
        return yield.paid();
    }

    Profile sphere() {
        if (!tool.forged() || tool.nextXp() < 0) return null;
        return tool = new Profile(tool.xp() + 1, tool.shards(), true);
    }
}

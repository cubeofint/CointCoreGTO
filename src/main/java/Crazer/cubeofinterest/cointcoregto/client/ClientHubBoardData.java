package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArrival;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch;
import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Mode;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import Crazer.cubeofinterest.cointcoregto.HubRoster;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.DISPATCH;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.DURATION;

/** Public data only. Online counts come from the already filtered, de-duplicated TAB roster. */
final class ClientHubBoardData {
    private static final ZoneId MSK=ZoneId.of("Europe/Moscow");
    private static final DateTimeFormatter HMS=DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT).withZone(MSK);
    private static final long PERIOD=6*60*60*1000L;
    private static final long DEMO_START=Instant.parse("2026-01-01T16:59:51Z").toEpochMilli();
    static final long STALE=20_000, DEMO_MS=90_000;

    record Population(int online,int slots) {
        static final Population UNKNOWN=new Population(0,0);
        static Population count(HubRoster roster,ClientHubSky side) {
            int online=0,slots=0;
            for (var n:roster.nodes()) if (!n.lobby() && ClientHubSky.node(n.id())==side) {
                online+=n.rows().size();
                slots+=n.slots();
            }
            return new Population(online,slots);
        }
        String label() { return slots<=0?"Нет связи":online+" / "+slots; }
        float fill() { return slots<=0?0:Math.min(1,online/(float)slots); }
    }

    record Cargo(String payload,long start,Mode mode) {
        static final Cargo NONE=new Cargo("",-1,Mode.LIVE), IDLE=new Cargo("",0,Mode.LIVE);
        boolean moving(long now) { return !payload.isEmpty() && now>=start && now-start<DURATION; }
        float position(long now) { return moving(now)?Math.min(1,(now-start)/(float)DISPATCH):0; }
        String label(long now) {
            if (!moving(now)) return this==NONE?"Нет сигнала":"Док свободен";
            if (mode==Mode.PREVIEW) return "Пробный рейс";
            if (mode==Mode.REPLAY) return "Повтор рейса";
            long elapsed=now-start-HubReactorDispatch.LAND;
            if (elapsed<0) return "Прибытие";
            if (elapsed<2800) return "Стыковка";
            if (elapsed<9500) return "Разгрузка";
            return "Приём груза";
        }
    }

    record Frame(Population normal,Population expert,String clock,String restartAt,String restart,boolean demo,
                 String stage,int index,int percent,String gate,String timer,boolean open,
                 Cargo left,Cargo right,int installed) {
        Frame previewPower(int stageIndex) {
            return new Frame(normal,expert,clock,restartAt,restart,true,stage,index,percent,gate,timer,open,
                    left,right,stageIndex);
        }
    }

    static long untilRestart(long epoch) {
        // Normal and Expert share four daily boundaries. The lobby itself remains running.
        int offset=MSK.getRules().getOffset(Instant.ofEpochMilli(epoch)).getTotalSeconds();
        return PERIOD-Math.floorMod(epoch+offset*1000L,PERIOD);
    }

    static String duration(long ms) {
        long seconds=(Math.max(0,ms)+999)/1000;
        return two(seconds/3600)+":"+two(seconds/60%60)+":"+two(seconds%60);
    }

    private static String two(long n) { return n<10?"0"+n:Long.toString(n); }

    record Feed(Population normal,Population expert,HubArrival arrival,long received) {
        static Feed read(HubRoster roster,long now) {
            return new Feed(Population.count(roster,ClientHubSky.NORMAL),
                    Population.count(roster,ClientHubSky.EXPERT),roster.arrival(),now);
        }
        boolean fresh(long now) { return now>=received && now-received<STALE; }
    }

    static Frame live(Feed feed,long now,int circuits,Cargo left,Cargo right) {
        boolean recent=feed!=null && feed.fresh(now);
        var a=recent?feed.arrival:null;
        return frame(recent?feed.normal:Population.UNKNOWN,recent?feed.expert:Population.UNKNOWN,
                a,recent?now-feed.received:0,circuits,left,right,false);
    }

    static Frame demo(long start,long now) {
        long age=now-start;
        boolean open=age>=9000;
        var a=new HubArrival(DEMO_START,4,67,false,
                open?HubArrival.Gate.OPEN:HubArrival.Gate.CHARGING,open?1_809_000:9000);
        long loop=start+age/(DURATION+4000)*(DURATION+4000);
        return frame(new Population(54,75),new Population(31,40),a,age,4,
                new Cargo("1 024 × Силовая ферма",loop,Mode.LIVE),
                new Cargo("48 × Термоядерная капсула",loop+2000,Mode.LIVE),true);
    }

    private static Frame frame(Population normal,Population expert,HubArrival a,long age,
                               int circuits,Cargo left,Cargo right,boolean demo) {
        long epoch=a==null?0:a.serverTime()+age;
        String clock=epoch>0?HMS.format(Instant.ofEpochMilli(epoch))+" МСК":"— МСК";
        long delay=epoch>0?untilRestart(epoch):0;
        String restartAt=epoch>0?"Рестарт в "+HMS.format(Instant.ofEpochMilli(epoch+delay)).substring(0,5):"До рестарта";
        String restart=epoch>0?duration(delay):"—";
        int index=a==null?-1:a.stage();
        int percent=a==null?0:a.percent();
        String stage;
        if (index>=0 && index<9) {
            stage=HubReactorPhase.ALL.get(index).label();
            if (a.paused()) stage="Пауза · "+stage;
        } else if (index==9) {
            stage=circuits==9?"Реактор запущен":"Материалы собраны";
        } else stage=a==null || a.gate()==HubArrival.Gate.UNKNOWN?"Нет данных":"Нет активного этапа";

        var state=a==null || a.gate()==null?HubArrival.Gate.UNKNOWN:a.gate();
        boolean timed=state==HubArrival.Gate.NEXT || state==HubArrival.Gate.CHARGING || state==HubArrival.Gate.OPEN;
        long remaining=a==null?0:a.gateMs()-age;
        // Never announce an opening on prediction alone. Wait for the next authoritative heartbeat.
        if (timed && remaining<=0) state=HubArrival.Gate.UNKNOWN;
        String gate=switch (state) {
            case OPEN -> "До закрытия";
            case NEXT -> "До открытия";
            case CHARGING -> "Зарядка";
            case MANUAL -> "Ручной запуск";
            case PAUSED -> "Пауза";
            case INACTIVE -> "Нет события";
            case QUOTA -> "Квота собрана";
            case UNAVAILABLE -> "Врата не готовы";
            case UNKNOWN -> timed?"Сверка":"Нет данных";
        };
        return new Frame(normal,expert,clock,restartAt,restart,demo,stage,index,percent,gate,
                timed && remaining>0?duration(remaining):"",state==HubArrival.Gate.OPEN,left,right,Math.max(0,circuits));
    }

    private ClientHubBoardData() {}
}

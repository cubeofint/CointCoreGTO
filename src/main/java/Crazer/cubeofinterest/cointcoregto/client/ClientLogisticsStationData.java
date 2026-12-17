package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.Phase;
import static java.lang.Math.*;

/** Per-course occupancy, not a division of the total block count into nine equal parts. */
record ClientLogisticsStationData(HubReactorBuildView view, int powered, List<Course> courses) {
    record Course(int id, int normal, int expert, int built, int total) {
        HubReactorPhase phase() { return HubReactorPhase.ALL.get(id-1); }
        int percent() { return built*100/total; }
        boolean supplied() { return normal==100 && expert==100; }
    }

    static ClientLogisticsStationData read(HubReactorBuildView view) {
        int powered=view.poweredCircuits();
        if (powered<0) return null;
        var mask=view.owned();
        var parts=view.parts();
        var list=new ArrayList<Course>(9);
        int start=0;
        for (int id=1; id<=9; id++) {
            int from=HubReactorPhase.boundary(id-1), to=HubReactorPhase.boundary(id);
            int lo=start, hi=parts.size();
            while (lo<hi) {
                int mid=(lo+hi)>>>1;
                if (parts.get(mid).threshold()<=to) lo=mid+1;
                else hi=mid;
            }
            if (lo==start) return null;
            list.add(new Course(id,percent(view.normal(),from,to),percent(view.expert(),from,to),
                    mask.get(start,lo).cardinality(),lo-start));
            start=lo;
        }
        return new ClientLogisticsStationData(view,powered,List.copyOf(list));
    }

    private static int percent(int value,int from,int to) {
        return max(0,min(100,(value-from)*100/(to-from)));
    }

    // A pin shows the service restored here. Keep navigation routes keyed to physical sectors.
    private static final int[] SECTOR = {0,1,6,3,4,2,5,7,8,9};

    static int sector(int stage) { return SECTOR[stage]; }

    static int stage(int sector) {
        for (int i=1;i<SECTOR.length;i++) if (SECTOR[i]==sector) return i;
        return 0;
    }

    int focus() { return min(powered+1,9); }
    Course course(int id) { return courses.get(id-1); }

    String status(int id, boolean live, long age) {
        if (!live) return "Последние данные";
        if (view.phase()==Phase.REMOVING) return "Идёт разборка";
        if (view.phase()==Phase.IGNITION) return "Запуск ядра";
        if (id<=powered) return "Система в сети";
        if (id>focus()) return "Сначала этап "+focus();
        if (view.phase()==Phase.PAUSED || view.phase()==Phase.OCCUPIED || view.phase()==Phase.BLOCKED)
            return view.phase().title;
        var c=course(id);
        if (c.built==c.total) return "Подготовка запуска";
        if (view.phase()==Phase.BUILDING) return "Дроны ведут монтаж";
        if (!view.inShift(age) && view.funded()>view.built()) return "Смена в "+view.nextShift(age);
        if (!c.supplied()) return c.normal==100?"Ждём Expert":c.expert==100?"Ждём Normal":"Идёт сбор ресурсов";
        if (!view.inShift(age)) return "Смена в "+view.nextShift(age);
        return "Ожидаем монтаж";
    }

    // Ignore local /stationpower previews and delayed sky packets when displaying an actual report.
    ClientHubCircuits.Frame lighting(ClientHubCircuits.Frame world, boolean live) {
        if (live && world.circuits()==powered && (world.launch()>=0)==(view.phase()==Phase.IGNITION))
            return world;
        return new ClientHubCircuits.Frame(powered,powered,0,-1);
    }
}

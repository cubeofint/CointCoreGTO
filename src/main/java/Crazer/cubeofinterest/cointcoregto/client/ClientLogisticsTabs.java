package Crazer.cubeofinterest.cointcoregto.client;

import java.util.ArrayList;
import java.util.List;

/** Shared drawing and hit boxes for all dispatch layouts, including optional server features. */
final class ClientLogisticsTabs {
    enum Page {
        FREIGHT, BUILD, STATION, HISTORY, ZENITH;
        boolean construction() { return this==BUILD || this==STATION; }
        boolean dispatch() { return this==FREIGHT || this==ZENITH; }
    }

    record Slot(Page page, String title, int x, int width) {
        boolean contains(double mx) { return mx>=x && mx<x+width; }
    }

    private ClientLogisticsTabs() {}

    static boolean title(int width) { return width>=540; }

    static List<Slot> layout(int width, boolean history, boolean zenith) {
        boolean small=width<345, compact=width<434;
        int x=title(width)?145:35;
        List<Slot> tabs=new ArrayList<>(5);
        for (var page:Page.values()) {
            if (page==Page.HISTORY && !history || page==Page.ZENITH && !zenith) continue;
            var slot=switch (page) {
                case FREIGHT -> new Slot(page,compact?"Грузы":"Поставки",x,small?39:compact?46:68);
                case BUILD -> new Slot(page,compact?"Стройка":"Строительство",x,small?50:compact?59:96);
                case STATION -> new Slot(page,"Станция",x,small?49:compact?56:64);
                case HISTORY -> new Slot(page,"История",x,small?49:compact?56:63);
                case ZENITH -> new Slot(page,"Зенит",x,small?39:compact?46:54);
            };
            tabs.add(slot);
            x+=slot.width+3;
        }
        return List.copyOf(tabs);
    }
}

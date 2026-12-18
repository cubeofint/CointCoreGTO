package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientLogisticsZenith.dockStatus;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientLogisticsZenithTest {
    @Test void emptyJournalShowsTheTrueDockPhaseThroughLandingAndCraneTransfer() {
        var lane=new Lane(true,8,11,1000,0,false);
        assertEquals("Полёт",dockStatus(lane,LAND-1001));
        assertEquals("Разгрузка",dockStatus(lane,LAND-1000));
        assertEquals("Передача",dockStatus(lane,GRIP-1000));
        assertEquals("Доставлено",dockStatus(lane,DROP-1000));
        assertEquals("Свободен",dockStatus(lane,END-1000));
    }

    @Test void noShipmentIsInventedForIdlePreviewOrQueuedLanes() {
        assertEquals("Без площадки",dockStatus(IDLE,0));
        assertEquals("Свободен",dockStatus(new Lane(true,0,0,0,0,false),0));
        assertEquals("Пробный рейс",dockStatus(new Lane(true,0,0,0,0,true),LAND));
        assertEquals("В очереди",dockStatus(new Lane(true,0,0,0,9,false),0));
    }
}

package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Objects;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Cargo;

/** A read-only, viewer-scoped projection. No grid keys, controller handles or debit tokens travel here. */
public final class HubReactorZenith {
    public static final int PAGE=24, MAX_PORTS=12;
    private static final int CAP=HubReactorRules.CAP;
    private HubReactorZenith() {}

    public enum Status {
        FLIGHT("В полёте"), RUNNING("Серия активна"), WAITING("Ожидание"),
        PAUSED("На паузе"), BLOCKED("Нужна проверка"), IDLE("Свободен");
        public final String title;
        Status(String title) { this.title=title; }
    }

    public record Parcel(String resource,int left,int rate) {
        public Parcel {
            if (!HubReactorMaterial.resource(resource) || left<1 || left>CAP || rate<1 || rate>left)
                throw new IllegalArgumentException("Invalid shipment balance");
        }
    }

    public record Port(String dimension,int x,int y,int z,String tier,Status status,String reason,int ticks,List<Parcel> parcels) {
        public Port {
            Objects.requireNonNull(status);
            parcels=List.copyOf(parcels);
            if (dimension.length()>128 || tier.length()>16 || reason.length()>180 || ticks<0
                    || parcels.size()>HubReactorMaterial.LIMIT) throw new IllegalArgumentException("Invalid receiver");
        }
    }

    public record Ports(List<Port> devices,int total) {
        public static final Ports EMPTY=new Ports(List.of(),0);
        public Ports {
            devices=List.copyOf(devices);
            if (total<devices.size() || devices.size()>MAX_PORTS) throw new IllegalArgumentException("Invalid receiver count");
        }
    }

    /** All amounts are accepted units. ETA is a Moscow-day forecast on the DB clock, or zero. */
    public record Goal(String resource,int personal,int paid,int network,int remaining,HubReactorQuota.View quota,long eta) {
        public Goal {
            if (!HubReactorMaterial.resource(resource) || personal<0 || personal>CAP || paid<0 || paid>CAP
                    || network<0 || network>paid || remaining<0 || remaining>CAP || eta<0)
                throw new IllegalArgumentException("Invalid daily statistics");
        }
    }

    public record Panel(int side,String team,long now,boolean demo,boolean teamsReady,List<Cargo> mine,boolean more,
                        List<Goal> goals,Ports ports) {
        public Panel {
            Objects.requireNonNull(ports);
            mine=List.copyOf(mine);
            goals=List.copyOf(goals);
            if (side < -1 || side>1 || team.length()>64 || now<0 || mine.size()>PAGE
                    || goals.size()>HubReactorMaterial.LIMIT || side==-1 && (!goals.isEmpty() || ports.total()!=0))
                throw new IllegalArgumentException("Invalid Zenith overview");
        }
    }
}

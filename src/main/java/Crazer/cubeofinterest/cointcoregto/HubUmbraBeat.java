package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.NOTES;

/** Constant-tempo dance tracks. The hub analyzes once, never on a tick or for individual players. */
record HubUmbraBeat(int duration,double bpm,int offsetMs) {
    HubUmbraBeat {
        if (duration<8000 || !Double.isFinite(bpm) || bpm<60 || bpm>240 || Math.abs((long)offsetMs)>=duration)
            throw new IllegalArgumentException("Expected 60–240 BPM and offset smaller than song length");
        double period=60_000.0*stride(bpm)/bpm;
        offsetMs=(int)Math.round(offsetMs-Math.floor(offsetMs/period)*period);
    }
    private static int stride(double bpm) {
        return bpm<=72?1:bpm<=144?2:4;
    }
    // A pickaxe hit every ~1 s. Skip beats that would be too close at the loop seam.
    List<Integer> next(int position,HubUmbraBeat... following) {
        int earliest=1250;
        var notes=new ArrayList<Integer>(NOTES);
        long loop=following.length==0?-Math.floorMod(position,duration):-(long)position;
        HubUmbraBeat track=this;
        int index=0;
        while (notes.size()<NOTES) {
            double period=60_000.0*stride(track.bpm)/track.bpm;
            long i=Math.max(0,(long)Math.ceil((earliest-loop-track.offsetMs-.49)/period));
            long target=loop+track.offsetMs+Math.round(period*i);
            if (target>=loop+track.duration) {
                loop+=track.duration;
                if (index<following.length) track=following[index++];
                continue;
            }
            notes.add(Math.toIntExact(target));
            earliest=Math.toIntExact(target)+810;
        }
        return List.copyOf(notes);
    }

    /** Positive changes in bass and broadband energy, integrated over 5 ms windows. */
    static final class Detector implements HubUmbraAudio.Sink {
        private final double[] energy=new double[HubUmbraAudio.MAX_SECONDS*200+1];
        private double bass,sum;
        private int bins,frames;
        @Override public void accept(short[] samples,int length,int rate,int channels) {
            double alpha=1-Math.exp(-2*Math.PI*180/rate);
            for (int i=0;i<length;i+=channels) {
                double x=channels==1?samples[i]:(samples[i]+samples[i+1])*.5;
                bass+=alpha*(x-bass);
                sum+=bass*bass+.09*x*x;
                if (++frames*200L>=(bins+1L)*rate) {
                    energy[bins++]=Math.sqrt(sum);
                    sum=0;
                }
            }
        }
        private record Peak(int ms,double strength) {}
        private List<Peak> accents() {
            var peaks=new ArrayList<Peak>();
            double[] rise=new double[bins];
            for (int i=0;i<bins;i++) {
                double prior=0;
                for (int k=1;k<=6 && k<=i;k++) prior+=energy[i-k];
                rise[i]=Math.max(0,energy[i]-prior/6);
            }
            for (int i=0;i<bins;i++) {
                if (rise[i]<100) continue;
                double local=0;
                for (int k=Math.max(0,i-18);k<=Math.min(bins-1,i+18);k++) local=Math.max(local,rise[k]);
                if (rise[i]<local) continue;
                int onset=i;
                while (onset>i-6 && onset>0 && rise[onset-1]>.22*local) onset--;
                peaks.add(new Peak(onset*5,Math.sqrt(local)));
                i+=15;
            }
            return peaks;
        }

        // Fold transients at each candidate tempo. Reward repeated accents at one phase
        // and normalize by beat count so half/double-tempo candidates compete fairly.
        private record Fit(double tempo,double phase,double score,double strength) {}
        private Fit fit(List<Peak> peaks,double bpm,int limit) {
            double period=60000/bpm;
            int n=(int)Math.round(period/10);
            double[] bins=new double[n];
            double sum=0;
            for (var p:peaks) {
                if (p.ms>=limit) break;
                bins[(int)Math.round(p.ms*n/period)%n]+=p.strength;
                sum+=p.strength;
            }
            int at=0;
            double best=0;
            for (int j=0;j<n;j++) {
                double score=0;
                for (int k=-5;k<=5;k++) score+=bins[(j+k+n)%n]*(6-Math.abs(k))/6;
                if (score>best) { best=score;at=j; }
            }
            return new Fit(bpm,at*period/n,best/Math.sqrt(bpm),best/Math.max(1,sum));
        }

        HubUmbraBeat analyze(int duration,double manual,Integer offset) {
            if (manual!=0 && (!Double.isFinite(manual) || manual<60 || manual>240))
                throw new IllegalArgumentException("BPM must be 0 or 60–240");
            if (manual!=0 && offset!=null) return new HubUmbraBeat(duration,manual,offset);
            var peaks=accents();
            if (peaks.size()<6) throw new IllegalArgumentException("No regular beat, set bpm and offsetMs");
            Fit best=null;
            if (manual==0) {
                // Use a representative slice, then refine over the whole track.
                int horizon=Math.min(duration,peaks.get(0).ms+60_000);
                for (int n=600;n<=2000;n++) {
                    var candidate=fit(peaks,n/10.,horizon);
                    if (best==null || candidate.score>best.score) best=candidate;
                }
                int center=(int)Math.round(best.tempo*1000);
                best=null;
                for (int n=Math.max(60_000,center-200);n<=center+200;n+=2) {
                    var candidate=fit(peaks,n/1000.,duration);
                    if (best==null || candidate.score>best.score) best=candidate;
                }
                if (best.strength<.19) throw new IllegalArgumentException("Unclear beat, set bpm and offsetMs");
            } else best=fit(peaks,manual,duration);
            double bpm=best.tempo;
            if (offset!=null) return new HubUmbraBeat(duration,bpm,offset);
            double period=60_000/bpm,phase=best.phase;
            double[] power=new double[stride(bpm)];
            for (var p:peaks) {
                long n=Math.round((p.ms-phase)/period);
                if (Math.abs(p.ms-phase-n*period)<55) power[Math.floorMod(n,power.length)]+=p.strength;
            }
            int strongest=0;
            for (int j=1;j<power.length;j++) if (power[j]>power[strongest]) strongest=j;
            double interval=power.length*period;
            double first=phase+strongest*period;
            if (interval-first<=6) first=0;
            return new HubUmbraBeat(duration,bpm,(int)Math.round(first));
        }
    }
}

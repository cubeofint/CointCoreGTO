package Crazer.cubeofinterest.cointcoregto.client;

import static java.lang.Math.*;

/** The schematic is north-up. Station block (0,0) is at the centre of the reactor. */
record ClientLogisticsStationLayout(int x,int y,int width,int height,boolean navigation) {
    ClientLogisticsStationLayout(int x,int y,int width,int height) { this(x,y,width,height,false); }
    private static final int[] X={0,0,-97,109,178,-109,0,124,0,0};
    private static final int[] Z={0,123,0,109,0,-109,-145,-195,231,0};

    int side() { return min(229,max(134,width*40/100)); }
    int mapWidth() { return width-side()-8; }
    int right() { return x+mapWidth()+8; }
    int cx() { return x+mapWidth()/2; }
    int mapHeight() { return height-(navigation?23:0); }
    int cy() { return y+mapHeight()/2; }
    int radius() { return min(mapWidth()/2-12,mapHeight()/2-26); }
    int navTop() { return y+height-20; }
    int navHit(double mx,double my,boolean multiple) {
        if (!navigation || mx<x || mx>=x+mapWidth() || my<navTop() || my>=navTop()+20) return 0;
        if (multiple && mx<x+22) return -1;
        if (multiple && mx>=x+mapWidth()-22) return 1;
        return 2;
    }
    int u(double x) { return cx()+(int)round(x*radius()/250); }
    int v(double z) { return cy()+(int)round(z*radius()/250); }
    float markerRadius(int id) { return (float)hypot(X[id],Z[id]); }
    int markerX(int id) { return u(X[id]); }
    int markerY(int id) { return v(Z[id]); }
    int markerX(int id,int px,int py) {
        int x=markerX(id);
        if (Z[id]==0 || abs(px-x)>9 || abs(py-markerY(id))>9) return x;
        // Move the tag, never the player. When close to the rim keep the tag on the chart.
        int candidate=x+(px>=x?-13:13);
        return max(this.x+7,min(this.x+mapWidth()-8,candidate));
    }
    int markerY(int id,int px,int py) {
        int y=markerY(id);
        if (Z[id]!=0 || abs(px-markerX(id))>9 || abs(py-y)>9) return y;
        return y+(py>=y?-13:13);
    }
    boolean list() { return height>=267 && side()>=178; }
    int row() { return list()?(height-126)/9:0; }
    int listTop() { return y+height-(list()?9*row():19); }
    int cell(int i) { return right()+i*side()/9; }

    int hit(double mx,double my,int px,int py) {
        if (mx<x || my<y || mx>=x+width || my>=y+height) return 0;
        if (mx>=right() && my>=listTop()) {
            if (list()) return 1+(int)(my-listTop())/row();
            for (int i=1;i<=9;i++) if (mx<cell(i)) return i;
        }
        if (mx>=x+mapWidth() || my>=y+mapHeight()) return 0;
        // At the minimum GUI scale adjacent label edges can touch. Prefer the nearest drawn centre.
        int tag=0;
        double nearest=Double.MAX_VALUE;
        for (int i=1;i<=9;i++) {
            double dx=mx-markerX(i,px,py),dy=my-markerY(i,px,py),d=dx*dx+dy*dy;
            if (abs(dx)<=7 && abs(dy)<=7 && d<nearest) { tag=i; nearest=d; }
        }
        if (tag!=0) return tag;
        double a=250*(mx-cx())/radius(), b=250*(my-cy())/radius(), r=hypot(a,b);
        if (r>262) return 0;
        if (r<38 || r>=212 || min(min(abs(a),abs(b)),abs(abs(a)-abs(b))*.707)<18
                || abs(a)<40 && b>=97 && b<=150 || abs(abs(a)-97)<28 && abs(b)<28)
            return ClientHubCircuits.sector((int)round(a),(int)round(b));
        return 0;
    }
}

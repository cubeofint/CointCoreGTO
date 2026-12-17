package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubRailLine;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static java.lang.Math.*;

final class ClientHubRailScreen extends Screen {
    private static final int PAPER=0xffecf6ff, TEAL=0xff57f4bf, MUTED=0xff92acc5;
    private final int stop;

    ClientHubRailScreen(int stop) {
        super(Component.literal("Монорельс"));
        this.stop=stop;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        var p=minecraft.player;
        if (p==null || !ClientHubPower.canBoard() || p.isPassenger() || HubRailLine.pad(p.getX(),p.getY(),p.getZ())!=stop) onClose();
    }

    private int sizeX() { return min(width-10,398); }
    private int row() { return min(25,(height-83)/7); }
    private int top() { return (height-70-7*row())/2; }

    private int choice(double x,double y) {
        int left=(width-sizeX())/2;
        double dy=y-top()-42;
        if (x<left+9 || x>=left+sizeX()-9 || dy<0 || dy>=7*row()) return -1;
        return (stop+1+(int)(dy/row()))%COUNT;
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button!=0) return false;
        int goal=choice(x,y);
        if (goal>=0 && minecraft.getConnection()!=null) {
            minecraft.getConnection().sendCommand("monorail "+(goal+1));
            onClose();
            return true;
        }
        int right=(width+sizeX())/2;
        if (x>=right-28 && x<right && y>=top() && y<top()+28) { onClose(); return true; }
        return false;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);
        int l=(width-sizeX())/2,r=l+sizeX(),y=top(),h=row(),bottom=y+70+h*7;
        long tick=minecraft.level.getGameTime();
        int wait=waitTicks(tick);
        g.fill(l-1,y-1,r+1,bottom+1,0xff27617a);
        g.fill(l,y,r,bottom,0xfa081420);
        g.fill(l,y,l+4,y+34,TEAL);
        g.drawString(font,title,l+13,y+8,PAPER,false);
        g.drawString(font,"Вы здесь  ·  "+NAMES.get(stop),l+13,y+22,TEAL,false);
        g.drawString(font,"×",r-17,y+9,PAPER,false);
        int hover=choice(mx,my);
        for (int i=1;i<COUNT;i++) {
            int to=(stop+i)%COUNT,at=y+42+(i-1)*h,mid=at+h/2;
            boolean selected=hover==to;
            g.fill(l+9,at,r-9,at+h-1,selected?0xff1a4556:0xff102338);
            g.fill(l+21,i==1?mid:at,l+22,i==7?mid:at+h,0xff427685);
            g.fill(l+19,mid-2,l+24,mid+3,selected?PAPER:TEAL);
            g.drawString(font,NAMES.get(to),l+33,mid-4,selected?TEAL:PAPER,false);
            long eta=(plan(stop,to,tick).arrival()-tick+19)/20;
            String value=(eta>=60?eta/60+" мин ":"")+eta%60+" с";
            g.drawString(font,value,r-19-font.width(value),mid-4,selected?PAPER:MUTED,false);
        }
        g.drawString(font,wait==0?"Посадка открыта":"Посадка через "+((wait+19)/20)+" с",l+12,bottom-18,TEAL,false);
        String action="Выберите остановку";
        g.drawString(font,action,r-12-font.width(action),bottom-18,MUTED,false);
    }
}

package village;

import java.util.*;
import static java.lang.Math.*;

/** Coordinates in scaled GUI pixels, independent of the desktop resolution. */
final class Panel {
    record Area(int x,int y,int w,int h) {
        boolean hit(double mx,double my) {return mx>=x && my>=y && mx<x+w && my<y+h;}
    }
    interface Ink {
        void fill(int x,int y,int w,int h,int color);
        void text(String label,int x,int y,int color);
        int width(String label);
        default void center(String s,Area a,int color) {
            text(fit(s,a.w-4),a.x+max(2,(a.w-width(s))/2),a.y+(a.h-8)/2,color);
        }
        default String fit(String s,int limit) {
            if(width(s)<=limit)return s;
            int end=s.length();
            while(end>0 && width(s.substring(0,end)+"…")>limit)
                end=s.offsetByCodePoints(end,-1);
            return s.substring(0,end)+"…";
        }
    }
    static final int LIGHT=0xfff3f0dd, MUTED=0xffacc6bc, GOLD=0xffffd281, GREEN=0xff97e2bf;
    static final int DARK=0xff132321, BASE=0xff1a2e2b, EDGE=0xff45635a;
    final int x,y,w,h,rail,right,rw,bottom;
    final Area map,history,edit;
    final LinkedHashMap<String,Area> buttons=new LinkedHashMap<>();
    int overflow;
    Panel(int width,int height) {
        w=min(width-10,548);h=min(height-10,330);
        x=(width-w)/2;y=(height-h)/2;
        rail=min(162,max(110,(int)(w*.32)));
        right=x+rail+10;rw=w-rail-20;
        bottom=y+h;
        int size=min(rail-14,h-171);
        map=new Area(x+(rail-size)/2,y+54+(h-171-size)/2,size,size);
        edit=new Area(right,bottom-67,rw-48,21);
        history=new Area(right,y+56,rw,bottom-72-y-56);
        buttons.put("mode",new Area(x+w-114,y+6,82,18));
        buttons.put("materials",new Area(x+w-169,y+6,49,18));
        buttons.put("close",new Area(x+w-26,y+6,18,18));
        buttons.put("less",new Area(x+rail-57,y+33,14,16));
        buttons.put("more",new Area(x+rail-21,y+33,14,16));
        buttons.put("scan",new Area(x+7,bottom-90,rail-14,19));
        int half=(rail-18)/2;
        buttons.put("near",new Area(x+7,bottom-67,half,19));
        buttons.put("reset",new Area(x+11+half,bottom-67,rail-18-half,19));
        buttons.put("check",new Area(right+rw-88,y+33,49,17));
        buttons.put("status",new Area(right+rw-35,y+33,35,17));
        buttons.put("send",new Area(right+rw-44,bottom-67,44,21));
        buttons.put("info",new Area(x+rail-43,bottom-30,36,20));
        int bw=(rw-10)/3;
        buttons.put("pause",new Area(right,bottom-30,bw,20));
        buttons.put("build",new Area(right+bw+5,bottom-30,bw,20));
        buttons.put("stop",new Area(right+2*(bw+5),bottom-30,rw-2*(bw+5),20));
    }
    void panel(Ink g,String state,int radius,int percent,String name,boolean ai,boolean waiting) {
        g.fill(x-1,y+2,w+3,h+2,0x9905090a);
        g.fill(x-1,y-1,w+2,h+2,EDGE);
        g.fill(x,y,w,h,DARK);
        g.fill(x,y,w,29,0xff243e38);
        g.fill(x,y+29,rail,h-67,BASE);
        g.fill(x,y+29,w,1,EDGE);
        g.fill(x,bottom-38,w,38,0xff213833);
        g.fill(x,bottom-39,w,1,EDGE);
        for(int i=0;i<6;i++)g.fill(x+16-i,y+7+i,2*i+2,1,GOLD);
        g.fill(x+12,y+13,10,8,GOLD);
        g.fill(x+15,y+16,4,5,BASE);
        g.text("村落工坊",x+31,y+11,LIGHT);
        g.fill(x+86,y+13,4,4,percent>=0?GOLD:GREEN);
        g.text(g.fit(state,w-270),x+95,y+11,GREEN);
        g.text("半径",x+8,y+37,MUTED);
        g.center(""+radius,new Area(x+rail-43,y+33,22,16),LIGHT);
        g.text(ai?"自动设计":"桌面接手",right,y+38,ai?GOLD:LIGHT);
        if(waiting && rw>216)g.text("等待回复…",right+66,y+38,GOLD);
        g.fill(right,y+53,rw,1,0xff2d4440);
        if(percent>=0)g.fill(x,bottom-39,(w*percent)/100,2,GREEN);
        g.text(g.fit(name,rail-55),x+8,bottom-24,LIGHT);
        g.fill(edit.x,edit.y,edit.w,edit.h,0xff0e1c1b);
    }

    static void button(Ink g,Area a,String label,int type,boolean enabled,boolean hover) {
        int bg=!enabled?0xff273936:switch(type){
            case 1 -> hover?0xffaae7cb:0xff80d3b1;
            case 2 -> hover?0xffffdf9d:0xffefbc67;
            case 3 -> hover?0xffa34e43:0xff703831;
            default -> hover?0xff477065:0xff324e47;
        };
        g.fill(a.x,a.y,a.w,a.h,bg);
        g.fill(a.x,a.y+a.h-1,a.w,1,0x50000000);
        if(hover && enabled)g.fill(a.x,a.y,a.w,1,LIGHT);
        g.center(label,a,!enabled?0xff869993:type==1||type==2?DARK:LIGHT);
    }
    int cell(Terrain t,double mx,double my) {
        if(!map.hit(mx,my))return -1;
        return (int)((my-map.y)*t.width/map.h)*t.width + (int)((mx-map.x)*t.width/map.w);
    }
    void plot(Ink g,Terrain t,Plan plan,int mx,int my) {
        int s=map.w,l=map.x,top=map.y;
        g.fill(l-1,top-1,s+2,s+2,EDGE);
        String caption="勘察后点两个角";
        if(t==null)landscape(g);
        else {
            int n=t.width;
            // Horizontally merge runs. Undersampled maps still include every projected footprint.
            for(int j=0;j<s;j++){
                int row=j*n/s*n;
                for(int i=0;i<s;){
                    int color=t.colors[row+i*n/s], a=i++;
                    while(i<s && t.colors[row+i*n/s]==color)i++;
                    g.fill(l+a,top+j,i-a,1,color);
                }
            }
            if(plan!=null)for(var b:plan.steps) {
                int a=t.index(b.x(),b.z()), z=t.index(b.x2(),b.z2());
                if(a<0||z<0)continue;
                int x0=a%n*s/n,y0=a/n*s/n;
                g.fill(l+x0,top+y0,max(1,((z%n+1)*s+n-1)/n-x0),
                    max(1,((z/n+1)*s+n-1)/n-y0),0xfffaae42);
            }
            var lot=Desk.lot;
            if(lot!=null && lot.site()==t.site) {
                int a=t.index(lot.x(),lot.z());
                int x0=l+(a%n)*s/n, z0=top+(a/n)*s/n;
                int w=l+((a%n+lot.width())*s+n-1)/n-x0, h=top+((a/n+lot.depth())*s+n-1)/n-z0;
                g.fill(x0,z0,w,1,GOLD);g.fill(x0,z0+h-1,w,1,GOLD);
                g.fill(x0,z0,1,h,GOLD);g.fill(x0+w-1,z0,1,h,GOLD);
            }
            int hit=cell(t,mx,my);
            caption=t.point(hit<0?t.selected:hit);
            if(t.selected>=0) {
                int a=l+(2*(t.selected%n)+1)*s/(2*n),b=top+(2*(t.selected/n)+1)*s/(2*n);
                g.fill(a-3,b,7,1,0xff161e1a);g.fill(a,b-3,1,7,0xff161e1a);
                g.fill(a-1,b-1,3,3,LIGHT);
            }
        }
        g.center(caption,new Area(x+2,bottom-104,rail-4,12),MUTED);
    }

    // Draw after the survey and selection. Never write the local player's position to the map.
    static final int SELF=0xff55f5ff;
    void player(Ink g,Terrain t,int px,int py,int pz) {
        int i=t.index(px,pz), n=t.width;
        if(i>=0) {
            int u=map.x+(2*(i%n)+1)*map.w/(2*n);
            int v=map.y+(2*(i/n)+1)*map.h/(2*n);
            for(int j=-4;j<=4;j++){
                int r=4-abs(j);
                g.fill(u-r,v+j,2*r+1,1,0xff072336);
                if(r>0)g.fill(u-r+1,v+j,2*r-1,1,SELF);
            }
            g.fill(u-1,v-1,3,3,0xffffffff);
        }
        String me=i<0?"我·图外":"我";
        String label=me+"  X "+px+"  Y "+py+"  Z "+pz;
        if(g.width(label)>rail-8)label=me+" "+px+" "+py+" "+pz;
        if(g.width(label)>rail-8) {
            g.center(me+" X "+px,new Area(x+2,bottom-116,rail-4,12),SELF);
            g.fill(x+1,bottom-104,rail-2,12,BASE);
            label="Y "+py+" Z "+pz;
            g.center(label,new Area(x+2,bottom-104,rail-4,12),SELF);
        } else g.center(label,new Area(x+2,bottom-116,rail-4,12),SELF);
    }

    private void landscape(Ink g) {
        int s=map.w;
        for(int i=0;i<s;i++){
            int u=100*i/s;
            int ridge=33+min(abs(u-21),abs(u-80))/2;
            int shore=62+abs(u-75)/6;
            int grass=82+min(10,u/5);
            int a=map.x+i,b=map.y;
            g.fill(a,b,1,s,0xff7bada8);
            if(u>=66&&u<85){
                int p=abs(75-u)>7?5:abs(75-u)>5?2:0;
                g.fill(a,b+(14+p)*s/100,1,(19-2*p)*s/100,0xffffd888);
            }
            g.fill(a,b+ridge*s/100,1,s-ridge*s/100,0xff507e70);
            g.fill(a,b+shore*s/100,1,s-shore*s/100,0xff93ab67);
            g.fill(a,b+grass*s/100,1,s-grass*s/100,0xff456e5a);
        }
        int p=max(1,s/48),a=map.x+s/2,b=map.y+7*s/10;
        for(int d:new int[]{-16,15}){
            for(int i=0;i<15;i++){
                int r=i/3;
                g.fill(a+(d-r)*p,b+(i-15)*p,(2*r+1)*p,p,0xff245348);
            }
            g.fill(a+d*p,b,p,3*p,0xff5c4733);
        }
        g.fill(a-8*p,b-9*p,16*p,10*p,0xffffdda0);
        g.fill(a+4*p,b-18*p,2*p,8*p,0xff713d2b);
        for(int i=0;i<10;i++)g.fill(a-i*p,b+(i-18)*p,(2*i+1)*p,p,i==9?0xff773e26:0xffba603d);
        g.fill(a-p,b-5*p,3*p,6*p,0xff634030);
        for(int d:new int[]{-6,4})g.fill(a+d*p,b-6*p,3*p,3*p,0xff2a554b);
    }

    private record Bubble(String who, List<String> rows, int width) {}
    private final List<Bubble> bubbles=new ArrayList<>();
    private int cached=-1,contentHeight;
    void conversation(Ink g,List<Desk.Message> messages,int revision,int scroll) {
        if(cached!=revision) {
            bubbles.clear(); contentHeight=0;
            for(var m:messages) {
                List<String> rows=new ArrayList<>();
                int length=0,maxWidth=36;
                StringBuilder row=new StringBuilder();
                for(int i=0;i<m.text().length();) {
                    int cp=m.text().codePointAt(i); i+=Character.charCount(cp);
                    int size=g.width(Character.toString(cp));
                    if(length+size>rw-35 && !row.isEmpty()){
                        rows.add(row.toString());row.setLength(0);length=0;
                    }
                    row.appendCodePoint(cp);length+=size;maxWidth=max(maxWidth,length);
                }
                rows.add(row.toString());
                bubbles.add(new Bubble(m.author(),rows,maxWidth+14));
                contentHeight+=23+rows.size()*12;
            }
            cached=revision;
        }
        overflow=max(0,contentHeight-history.h);
        int y0=history.y-overflow+min(overflow,scroll);
        for(Bubble b:bubbles) {
            int bh=18+b.rows.size()*12;
            if(y0+bh>history.y && y0<history.y+history.h) {
                boolean me=b.who.equals("我");
                int l=me?right+rw-b.width-5:right;
                int tint=me?GOLD:b.who.equals("Codex")?0xff9ed6ff:GREEN;
                g.fill(l,y0,b.width,bh,me?0xff3c3c30:0xff203631);
                g.fill(l,y0,2,bh,tint);
                g.text(b.who,l+7,y0+4,tint);
                for(int i=0;i<b.rows.size();i++)g.text(b.rows.get(i),l+7,y0+16+12*i,LIGHT);
            }
            y0+=bh+5;
        }
        if(overflow>0){
            int sh=max(9,history.h*history.h/contentHeight);
            g.fill(right+rw-2,history.y+(history.h-sh)*(overflow-min(scroll,overflow))/overflow,2,sh,EDGE);
        }
    }
}

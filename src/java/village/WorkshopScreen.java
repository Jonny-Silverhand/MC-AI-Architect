package village;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.Component;

final class WorkshopScreen extends Screen {
    private Panel panel;
    private EditBox edit;
    private int radius=Desk.terrain==null?48:Desk.terrain.site.radius(), scroll, seen;
    private final List<Tile> buttons=new ArrayList<>();
    private static Component label(String s) {return Component.m_237113_(s);}
    WorkshopScreen() {super(label("村落工坊"));}

    private final class Paint implements Panel.Ink {
        final GuiGraphics g;
        Paint(GuiGraphics g) {this.g=g;}
        public void fill(int x,int y,int w,int h,int c) {g.m_280509_(x,y,x+w,y+h,c);}
        public void text(String s,int x,int y,int c) {g.m_280056_(f_96547_,s,x,y,c,false);}
        public int width(String s) {return f_96547_.m_92895_(s);}
    }
    private String title(String id) {
        return switch (id) {
            case "mode" -> Desk.auto()?"切到桌面":"切到自动";
            case "materials" -> "材料库";
            case "close" -> "X";
            case "less" -> "-";
            case "more" -> "+";
            case "scan" -> Desk.terrain!=null?"调整选框":"勘察 "+(radius*2+1)+"×"+(radius*2+1);
            case "check" -> "权限";
            case "status" -> "进度";
            case "near" -> "中心区";
            case "reset" -> "重选";
            case "info" -> "边界";
            case "pause" -> ClientCommands.active() && ClientCommands.live.paused()?"继续":"暂停";
            case "build" -> ClientCommands.active()?"已启用":"启用工地";
            case "send" -> "发送";
            default -> "停止";
        };
    }
    private boolean enabled(String id) {
        boolean free=!ClientCommands.busy();
        return switch (id) {
            case "less" -> ClientCommands.canSurvey() && radius>8;
            case "more" -> ClientCommands.canSurvey() && radius<96;
            case "scan" -> ClientCommands.canSurvey() || (free && Desk.terrain!=null && Desk.terrain.selected>=0);
            case "mode" -> free || (ClientCommands.active() && ClientCommands.live.allowedAI);
            case "info" -> Desk.lot!=null;
            case "near" -> free && Desk.terrain!=null;
            case "reset" -> free && ClientCommands.hasSurvey();
            case "pause" -> ClientCommands.active();
            case "build" -> free && Desk.lot!=null;
            case "stop" -> !free || ClientCommands.ticket()!=0;
            case "send" -> !Desk.input.isBlank();
            default -> true;
        };
    }
    private final class Tile extends AbstractButton {
        final String id;
        final Panel.Area area;
        Tile(String id,Panel.Area area) {
            super(area.x(),area.y(),area.w(),area.h(),label(WorkshopScreen.this.title(id)));
            this.id=id; this.area=area;
        }
        @Override public void m_5691_() {if(enabled(id))press(id);}
        @Override protected void m_168797_(NarrationElementOutput o) {m_168802_(o);}
        @Override protected void m_87963_(GuiGraphics g,int x,int y,float partial) {
            int type=switch(id) {
                case "send","scan" -> 1;
                case "build" -> 2;
                case "stop" -> 3;
                default -> 0;
            };
            Panel.button(new Paint(g),area,title(id),type,f_93623_,m_198029_());
        }
    }
    @Override protected void m_7856_() {
        panel=new Panel(f_96543_,f_96544_);
        buttons.clear();
        panel.buttons.forEach((id,a)->buttons.add(m_142416_(new Tile(id,a))));
        var box=panel.edit;
        edit=new EditBox(f_96547_,box.x()+5,box.y()+6,box.w()-10,12,label("工坊对话"));
        edit.m_94182_(false);
        edit.m_94199_(512);
        edit.m_94202_(Panel.LIGHT);
        edit.m_94144_(Desk.input);
        edit.m_94151_(s->Desk.input=s);
        m_142416_(edit);
        m_264313_(edit);
    }
    private void press(String id) {
        switch(id) {
            case "close" -> m_7379_();
            case "less" -> radius=Math.max(8,radius-8);
            case "more" -> radius=Math.min(96,radius+8);
            case "scan" -> {
                if(Desk.terrain==null)ClientCommands.act("scan",radius);
                else {
                    Desk.clearSelection();
                    Desk.note("地图已保留，请点两个对角调整金框。");
                }
            }
            case "near" -> Desk.near();
            case "reset" -> ClientCommands.reselect();
            case "info" -> Desk.note(Desk.lot.bounds());
            case "pause" -> ClientCommands.live.control(ClientCommands.live.paused()?"resume":"pause");
            case "send" -> send();
            case "mode" -> Desk.toggle();
            case "materials" -> ClientCommands.browse("");
            case "build" -> confirm();
            default -> ClientCommands.act(id,0);
        }
    }
    private void confirm() {
        if(!edit.m_94155_().isBlank()){Desk.note("请先发送输入框中的要求，或清空输入框。");return;}
        var mc=Minecraft.m_91087_();
        var world=mc.f_91073_;
        var area=Desk.lot;
        boolean auto=Desk.ai;
        String brief=Desk.brief;
        String body=area.bounds()+"。本机工地接口可读取现场、在框内分段放置。"+
            (auto?"向 Codex 发送要求、建材候选、相对方块和外围 6 格地表，最多 20 轮，消耗额度。":"仅桌面对话接手。")+
            "限一小时、16384 格。关闭面板继续，停止不回滚。"+
            (brief.isBlank()?"等待新要求。":"要求："+(brief.length()>60?brief.substring(0,60)+"…":brief));
        mc.m_91152_(new ConfirmScreen(ok-> {
            if(world!=mc.f_91073_ || !ClientCommands.attach()) {mc.m_91152_(null);return;}
            mc.m_91152_(this);
            if(ok && area==Desk.lot) {
                ClientCommands.startField(area,auto,brief);
                if(ClientCommands.active())Desk.brief="";
            }
        },label(auto?"授权自动建造和桌面接手？":"授权本机桌面建造？"),label(body),label("确认施工范围"),label("取消")));
    }
    private void send() {
        String text=edit.m_94155_();
        if(text.isBlank())return;
        edit.m_94144_("");
        Desk.submit(text);
        scroll=0;
        m_7522_(edit);
    }

    @Override public void m_86600_() {edit.m_94120_();}
    @Override public boolean m_7043_() {return false;}
    @Override public boolean m_7933_(int key,int scan,int mods) {
        if((key==257||key==335) && edit.m_93696_()) {send();return true;}
        return super.m_7933_(key,scan,mods);
    }
    @Override public boolean m_6050_(double x,double y,double delta) {
        if(panel.history.hit(x,y)) {
            scroll=Math.max(0,Math.min(panel.overflow,scroll+(int)Math.round(delta*26)));
            return true;
        }
        return super.m_6050_(x,y,delta);
    }
    @Override public boolean m_6375_(double x,double y,int button) {
        if(button==0 && Desk.terrain!=null && panel.map.hit(x,y)){
            Desk.choose(panel.cell(Desk.terrain,x,y));
            return true;
        }
        if(button==0 && panel.edit.hit(x,y) && !edit.m_93696_())m_7522_(edit);
        return super.m_6375_(x,y,button);
    }
    @Override public void m_88315_(GuiGraphics g,int mx,int my,float partial) {
        if(seen!=Desk.revision){seen=Desk.revision;scroll=0;}
        for(Tile b:buttons)b.f_93623_=enabled(b.id);
        var ink=new Paint(g);
        ink.fill(0,0,f_96543_,f_96544_,0x98061013);
        String name=Desk.lot==null?"未框选":Desk.lot.width()+" × "+Desk.lot.depth();
        panel.panel(ink,ClientCommands.state(),radius,ClientCommands.percent(),name,Desk.auto(),false);
        panel.plot(ink,Desk.terrain,ClientCommands.visiblePlan(),mx,my);
        var mc=Minecraft.m_91087_();
        if(Desk.terrain!=null && mc.f_91074_!=null && mc.f_91073_!=null &&
            Desk.terrain.site.dimension().equals(mc.f_91073_.m_46472_().m_135782_().toString())) {
            var pos=mc.f_91074_.m_20183_();
            panel.player(ink,Desk.terrain,pos.m_123341_(),pos.m_123342_(),pos.m_123343_());
        }
        var box=panel.history;
        g.m_280588_(box.x(),box.y(),box.x()+box.w(),box.y()+box.h());
        try { panel.conversation(ink,Desk.lines,Desk.revision,scroll); }
        finally {g.m_280618_();}
        box=panel.edit;
        if(edit.m_93696_())ink.fill(box.x(),box.y()+box.h()-1,box.w(),1,Panel.GREEN);
        if(edit.m_94155_().isEmpty())ink.text(ink.fit(ClientCommands.active()?"补充要求，或说暂停…":"想建什么？",box.w()-16),
            box.x()+9,box.y()+6,Panel.MUTED);
        super.m_88315_(g,mx,my,partial);
    }
}

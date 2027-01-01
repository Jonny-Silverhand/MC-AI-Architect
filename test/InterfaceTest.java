package village;

import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import com.google.gson.*;
import static village.WorkshopTest.*;

final class InterfaceTest {
    static Terrain sample(Path file) throws Exception {
        var data=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        var g=new Gson();
        var c=g.fromJson(data.get("columns"),int[][].class);
        var a=g.fromJson(data.get("center"),int[].class);
        BitSet seen=new BitSet();
        for(int i=0;i<c.length;i++)if(c[i]!=null)seen.set(i);
        var site=new Plan.Site(data.get("scan").getAsString(),"minecraft:overworld",a[0],a[1],a[2],
            data.get("radius").getAsInt(),-64,320,seen);
        return new Terrain(site,c,g.fromJson(data.get("palette"),String[].class));
    }
    private static final class Preview implements Panel.Ink {
        final Graphics2D g;
        Preview(BufferedImage image) {
            g=image.createGraphics();
            g.setFont(new Font("Microsoft YaHei",Font.PLAIN,18));
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        public void fill(int x,int y,int w,int h,int color){
            g.setColor(new Color(color,true));
            g.fillRect(x*2,y*2,2*w,2*h);
        }
        public void text(String s,int x,int y,int color){
            g.setColor(new Color(color,true));
            g.drawString(s,x*2,y*2+15);
        }
        public int width(String s){return (g.getFontMetrics().stringWidth(s)+1)/2;}
    }
    static void draw(int w,int h,Path file,Terrain t,Plan draft) throws Exception {
        var panel=new Panel(w,h);
        var image=new BufferedImage(w*2,h*2,BufferedImage.TYPE_INT_RGB);
        var g=new Preview(image);
        g.fill(0,0,w,h,0xff0f1c18);
        String bounds=Desk.lot==null?"未框选":Desk.lot.width()+" × "+Desk.lot.depth();
        panel.panel(g,t==null?"未扫描":"勘察已缓存",t==null?48:t.site.radius(),-1,bounds,Desk.ai,false);
        panel.plot(g,t,draft,-1,-1);
        if(t!=null)panel.player(g,t,t.site.x(),t.site.y(),t.site.z());
        var hist=panel.history;
        g.g.setClip(hist.x()*2,hist.y()*2,hist.w()*2,hist.h()*2);
        panel.conversation(g,Desk.lines,Desk.revision,0);
        g.g.setClip(null);
        g.text(g.fit("想建什么？",panel.edit.w()-16),panel.edit.x()+9,panel.edit.y()+6,Panel.MUTED);
        for(var e:panel.buttons.entrySet()) {
            var id=e.getKey();
            var title=switch (id){
                case "less" -> "-";case "more" -> "+";case "scan" -> t==null?"勘察 97×97":"调整选框";
                case "mode" -> Desk.ai?"切到桌面":"切到自动";case "close" -> "X";case "check" -> "权限";
                case "near" -> "中心区";case "reset" -> "重选";case "status" -> "进度";
                case "materials" -> "材料库";
                case "pause" -> "暂停";case "info" -> "边界";case "build" -> "启用工地";
                case "stop" -> "停止";default -> "发送";
            };
            boolean enabled=!Set.of("stop","pause","send").contains(id) && (t==null || !Set.of("less","more").contains(id))
                && (t!=null || !Set.of("near","reset","info","build").contains(id));
            Panel.button(g,e.getValue(),title,id.equals("scan")?1:id.equals("build")?2:0,enabled,false);
        }
        g.g.dispose();
        ImageIO.write(image,"png",file.toFile());
    }
    static void run(Path work) throws Exception {
        var t=sample(work.resolve("scan.json"));
        check(t.width==49 && t.index(-25,0)==-1);

        check(Desk.intent(" 请帮我扫描 32 格。").equals("scan:32"));
        check(Desk.intent("检查权限").equals("check"));
        check(Desk.intent("停止施工").equals("stop"));
        check(Desk.intent("确认施工").equals("confirm"));
        check(Desk.intent("/mcai build 123456").equals("ask"));
        check(Desk.intent("不要扫描").equals("ask"));
        Desk.reset();
        check(!Desk.ai && Desk.lot==null);
        Desk.submit("确认施工");
        check(!ClientCommands.busy() && ClientCommands.ticket()==0);
        Desk.reset();
        draw(640,360,work.resolve("welcome.png"),null,null);
        Desk.newSurvey(t);
        Desk.choose(t.index(-9,-10));
        check(t.selected>=0 && Desk.lot==null);
        Desk.choose(t.index(13,10));
        Desk.toggle();
        Desk.submit("沿河建一座小茶馆，保留岸边的树，露台朝水。");
        Plan draft=null;
        check(Desk.lot.width()==23 && Desk.lot.depth()==21 && Desk.brief.contains("茶馆"));
        check(ClientCommands.ticket()==0);
        draw(640,360,work.resolve("gui.png"),t,draft);
        draw(320,240,work.resolve("small.png"),t,draft);
        for(int[] dims:List.of(new int[]{320,240},new int[]{426,240},new int[]{640,360},new int[]{854,480})){
            int w=dims[0],h=dims[1];
            Panel p=new Panel(w,h);
            boolean ok=true;
            for(var a:p.buttons.values()) {
                ok &= a.x()>=0 && a.y()>=0 && a.x()+a.w()<w && a.y()+a.h()<h;
                for(var b:p.buttons.values()) if(a!=b)ok &= a.x()>=b.x()+b.w() || a.y()>=b.y()+b.h()
                    || b.x()>=a.x()+a.w() || b.y()>=a.y()+a.h();
            }
            check(ok);
            check(p.cell(t,p.map.x()+p.map.w()*.5,p.map.y()+p.map.h()*.5)==t.index(0,0));
            check(p.cell(t,0,0)==-1);
            var image=new BufferedImage(w*2,h*2,BufferedImage.TYPE_INT_RGB);
            var ink=new Preview(image);
            for(int offset:new int[]{-24,-10,0,13,24}){
                int u=p.map.x()+(2*(24+offset)+1)*p.map.w()/98;
                int v=p.map.y()+(2*(24-offset)+1)*p.map.h()/98;
                p.plot(ink,t,null,-1,-1);
                p.player(ink,t,offset,87,-offset);
                check(image.getRGB(2*u,2*v)==0xffffffff && image.getRGB(2*u+4,2*v)==Panel.SELF);
            }
            p.plot(ink,t,null,-1,-1);
            int before=image.getRGB(p.map.x()*2,p.map.y()*2);
            p.player(ink,t,-25,87,-24);
            check(before==image.getRGB(p.map.x()*2,p.map.y()*2));
            ink.g.dispose();
        }
        Desk.choose(t.index(7,0));check(Desk.lot!=null);
        Desk.clearSelection();Desk.choose(t.index(7,0));check(Desk.lot==null);
        Desk.near(); check(Desk.lot.width()==25);
        Desk.clearSelection();check(Desk.lot==null);
        check(Architect.arguments(Path.of("codex.exe")).containsAll(List.of("read-only","--ephemeral","--no-subagents")));
        if(Architect.class.getResource("/mcai-cli.path")!=null) {
            var args=new ArrayList<>(Architect.arguments(Architect.executable()));
            args.add("--help");
            var process=new ProcessBuilder(args).directory(work.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            check(process.waitFor(10,java.util.concurrent.TimeUnit.SECONDS) && process.exitValue()==0);
            System.out.println("PASS: offline CLI location and --help only");
        }
        Desk.ai=true;
        Desk.reset();
        check(Desk.lines.size()==1 && !Desk.ai && Desk.terrain==null && Desk.lot==null);
    }
}

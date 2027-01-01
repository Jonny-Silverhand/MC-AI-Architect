package village;

import static village.WorkshopTest.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;

final class FieldTest {
    static class Ground implements LiveProject.Port {
        final Materials lib=MaterialsTest.sample();
        public Materials materials(){return lib;}
        final Field.Lot lot;
        final List<String> sent=new ArrayList<>();
        final Map<Plan.Cell,String> placed=new HashMap<>();
        boolean unloaded,entity;
        Ground(Field.Lot lot){this.lot=lot;}
        int ground(int x) {return lot.y()-1-(x<lot.x()+3 ? 2 : 0);}
        public Field.Surface surface(int x,int z){
            if(unloaded)return null;
            int top=ground(x);
            for(var p:placed.keySet()) if(p.x()==x && p.z()==z)top=Math.max(top,p.y());
            return new Field.Surface(top,block(x,top,z));
        }
        public String block(int x,int y,int z) {
            if(y<=ground(x))return x<lot.x()?"minecraft:water":"minecraft:grass_block";
            return placed.get(new Plan.Cell(x,y,z));
        }
        public void requireAccess(Plan p){}
        public int missing(Plan.Step s) {
            if(entity)throw new IllegalStateException("玩家挡住");
            int missing=0;
            for(int x=s.x();x<=s.x2();x++)for(int y=s.y();y<=s.y2();y++)for(int z=s.z();z<=s.z2();z++) {
                String old=block(x,y,z);
                if(old==null) missing++;
                else if(!old.equals(s.block()))throw new IllegalStateException("冲突");
            }
            return missing;
        }
        public void send(String s) {
            check(s.endsWith(" keep"));
            sent.add(s);
            var a=s.split(" ");
            int x=Integer.parseInt(a[1]),y=Integer.parseInt(a[2]),z=Integer.parseInt(a[3]);
            int u=x,v=y,w=z;
            if(a[0].equals("fill")){u=Integer.parseInt(a[4]);v=Integer.parseInt(a[5]);w=Integer.parseInt(a[6]);}
            for(int i=x;i<=u;i++)for(int j=y;j<=v;j++)for(int k=z;k<=w;k++){
                check(block(i,j,k)==null && lot.inside(i-lot.x(),j-lot.y(),k-lot.z()));
                placed.put(new Plan.Cell(i,j,k),a[a.length-2]);
            }
        }
    }
    static class Pending implements LiveProject.Model {
        boolean cancelled;
        Architect.Reply reply;
        public boolean done(){return reply!=null;}
        public void cancel(){cancelled=true;}
        public Architect.Reply receive(){return reply;}
    }
    static class Builder implements LiveProject.Factory {
        String input;
        Pending pending;
        int count;
        public Pending start(String prompt){
            input=prompt;count++;return pending=new Pending();
        }
        void stage(String... lines){pending.reply=new Architect.Reply("边坡加柱",List.of(lines),"build");}
    }
    final Path dir;
    final Terrain terrain;
    final Field.Lot lot;
    final Ground port;
    final Builder model=new Builder();
    long clock=System.currentTimeMillis();
    LiveProject p;
    FieldTest(Path work)throws Exception{
        dir=Files.createTempDirectory(work,"field-");
        terrain=InterfaceTest.sample(work.resolve("scan.json"));
        lot=Field.Lot.select(terrain,terrain.index(0,0),terrain.index(8,8));
        port=new Ground(lot);
    }
    JsonObject read(String name)throws Exception {
        return JsonParser.parseString(Files.readString(dir.resolve(name+".json"))).getAsJsonObject();
    }
    void steps(int count) {for(int i=0;i<count;i++){clock+=650;p.tick();}}
    void waitPhase(String expected)throws Exception {
        for(int i=0;i<20;i++) {
            if(read("state").get("phase").getAsString().equals(expected)){check(true);return;}
            steps(1);
        }
        throw new AssertionError("Expected "+expected+" "+read("state"));
    }
    void submit(JsonObject data)throws Exception{
        Files.writeString(dir.resolve("next.json"),data.toString());
        steps(1);
    }
    void exercise()throws Exception {
        Field f=new Field(lot);
        check(!f.sample(port,10));check(f.sample(port,1000));
        check(f.stage(List.of("post 1 0 3 oak_log")).blocks==3);
        check(f.stage(List.of("post 6 0 3 oak_log")).blocks==1);
        for(String bad:List.of("1 0 1 9 0 1 stone","1 -3 1 1 0 1 stone","0 0 0 0 0 0 air",
            "0 0 0 0 0 0 water","post -1 0 0 stone","post 0 32 0 stone","op user","0 0 0 0 0 0 command_block"))
            reject(()->f.stage(List.of(bad)));
        reject(()->f.stage(List.of("post 1 0 3 stone","post 1 0 3 stone")));
        reject(()->Architect.parse("{\"action\":\"done\",\"boxes\":[\"x\"],\"message\":\"test\"}"));
        reject(()->Architect.parse("{\"action\":\"build\",\"boxes\":[],\"message\":\"test\"}"));
        check(Architect.parse("{\"action\":\"ask\",\"boxes\":[],\"message\":\"test\"}").action().equals("ask"));
        p=new LiveProject(lot,terrain,port,true,"看水岸的位置选址",dir,model,()->clock);
        waitPhase("THINK");
        check(model.input.contains("mcwwindows:oak_window2") && model.input.contains("materials"));
        check(read("materials").get("session").getAsString().equals(p.id));
        check(model.input.contains("minecraft:water") && model.input.contains("看水岸的位置选址") && !model.input.contains(p.id));
        var first=model.pending;
        p.steer("改为朝西");
        check(first.cancelled);
        steps(6);check(model.input.contains("改为朝西"));
        model.stage("post 2 0 2 oak_log");
        port.placed.put(new Plan.Cell(lot.x()+2,lot.y(),lot.z()+2),"minecraft:glass");
        steps(9);check(port.sent.isEmpty() && model.input.contains("minecraft:glass"));
        model.stage("post 1 0 1 stone_bricks","post 5 0 1 oak_log");
        waitPhase("BUILD");steps(1);check(port.sent.size()==1);
        p.steer("保留木色屋顶");steps(7);
        check(port.sent.size()==1 && model.input.contains("minecraft:stone_bricks") && model.input.contains("保留木色屋顶"));
        model.stage("post 5 0 1 quark:limestone_bricks");
        waitPhase("BUILD");waitPhase("THINK");
        check(port.sent.size()==2 && port.sent.get(1).endsWith("quark:limestone_bricks keep") && model.input.contains("回读通过"));
        var other=model.pending;
        p.control("take");steps(6);
        check(other.cancelled && !p.automatic());waitPhase("DESKTOP");
        var packet=read("scene");
        packet.remove("context");packet.addProperty("op","reply");
        packet.add("reply",JsonParser.parseString("{\"action\":\"build\",\"message\":\"放窗户\",\"boxes\":[\"post 6 0 1 mcwwindows:oak_window2[facing=east]\"]}"));
        var stale=packet.deepCopy();stale.addProperty("revision",1);submit(stale);
        check(port.sent.size()==2 && read("state").get("phase").getAsString().equals("DESKTOP"));
        submit(packet);waitPhase("BUILD");waitPhase("DESKTOP");check(port.sent.size()==3);
        check(port.sent.get(2).endsWith("mcwwindows:oak_window2[facing=east] keep"));
        submit(packet);check(port.sent.size()==3);
        p.control("auto");steps(6);check(p.automatic());
        model.stage("post 7 0 2 stone");waitPhase("BUILD");
        port.entity=true;steps(1);check(p.paused() && port.sent.size()==3);
        port.entity=false;p.control("resume");steps(6);
        model.pending.reply=new Architect.Reply("已复核",List.of(),"done");
        waitPhase("CLOSED");check(p.closed());steps(10);check(port.sent.size()==3);
        int calls=model.count;
        p=new LiveProject(lot,terrain,port,false,"",dir,model,()->clock);
        p.control("auto");steps(5);check(!p.automatic() && model.count==calls);
        waitPhase("DESKTOP");
        submit(packet);check(port.sent.size()==3);
        port.unloaded=true;p.control("observe");steps(4);check(p.paused());
        clock+=3600001;steps(1);check(p.closed());
        System.out.println("PASS: sloped site, live rescan, changed instructions, desktop handoff, stale replies, occupancy and expiry");
    }
}

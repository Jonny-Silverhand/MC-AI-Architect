package village;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import static java.nio.file.StandardCopyOption.*;

/** One permission, one world, one writer. No continuation across reconnects. */
final class LiveProject {
    static final int MAX_CALLS=20, MAX_BLOCKS=16384;
    static final Path DIR=Path.of("D:\\MC_AI_GPT\\local\\live");
    private static final Gson JSON=new Gson();
    enum Phase { READ, DESKTOP, THINK, VERIFY, BUILD, PAUSED, CLOSED }
    interface Port extends Runner.Port,Field.Reader {
        void requireAccess(Plan p);
        default Materials materials(){return Materials.EMPTY;}
    }
    interface Model {
        boolean done();
        Architect.Reply receive();
        void cancel();
    }
    interface Factory {Model start(String prompt);}
    final Field.Lot lot;
    final boolean allowedAI;
    final String id=UUID.randomUUID().toString();
    private final Path dir;
    private final Terrain map;
    private final Port port;
    private final Factory factory;
    private final java.util.function.LongSupplier clock;
    private final List<String> instructions=new ArrayList<>(),journal=new ArrayList<>();
    private final long until;
    private long heartbeat,checkAt,resampleAt,revision;
    private Field sampling,current;
    private Model request;
    private Runner runner;
    private Architect.Reply candidate;
    private List<String> lastRows=List.of();
    private int calls,stages,reserved,retries;
    private boolean auto;
    private String detail="读取地形";
    private Phase phase=Phase.READ;
    LiveProject(Field.Lot lot,Terrain map,Port port,boolean ai,String brief,Path dir,Factory factory) throws IOException {
        this(lot,map,port,ai,brief,dir,factory,System::currentTimeMillis);
    }
    LiveProject(Field.Lot lot,Terrain map,Port port,boolean ai,String brief,Path dir,Factory factory,
                java.util.function.LongSupplier clock) throws IOException {
        this.clock=clock;
        this.lot=lot; this.map=map;this.port=port;this.auto=this.allowedAI=ai;
        this.dir=dir; this.factory=factory;
        Files.createDirectories(dir);
        until=now()+3600000L;
        if(!brief.isBlank())instructions.add(brief);
        write("materials.json",Map.of("session",id,"items",port.materials().items.values()));
        read("已授权 "+lot.bounds()+"。"+(ai?"自动设计，桌面可随时接手。":"等待桌面对话接手。"));
        publish();
    }
    private long now(){return clock.getAsLong();}
    boolean closed(){return phase==Phase.CLOSED;}
    boolean paused(){return phase==Phase.PAUSED;}
    boolean automatic(){return auto;}
    Plan plan(){return runner==null ? null : runner.plan;}
    String status(){
        return switch(phase){
            case READ -> "现场勘察中";
            case VERIFY -> "复核最新地形";
            case THINK -> "设计中 · 第 "+calls+" 轮";
            case DESKTOP -> "桌面接手 · 等待设计";
            case PAUSED -> "工地已暂停";
            case CLOSED -> "施工已结束";
            case BUILD -> "第 "+(stages+1)+" 段 · "+runner.progress();
        };
    }
    int progress(){return runner==null?-1:runner.percent();}
    private void clear(){
        if(request!=null)request.cancel();
        request=null; candidate=null; runner=null; sampling=null;
    }
    private void transition(Phase p,String message) {
        phase=p;detail=message;revision++;heartbeat=0;
        if(!message.isBlank())Desk.note(message);
    }
    private void read(String reason) {
        clear();
        sampling=new Field(lot);
        resampleAt=now()+350;
        transition(Phase.READ,reason);
    }
    void pause(String why) {
        if(closed())return;
        clear();
        transition(Phase.PAUSED,why);
    }
    void close(String why) {
        if(closed())return;
        clear();
        transition(Phase.CLOSED,why);
        try {publish();}catch(IOException ignored){}
    }
    void steer(String text) {
        if(closed()||text.isBlank())return;
        instructions.add(text.substring(0,Math.min(512,text.length())));
        if(instructions.size()>12)instructions.remove(1);
        retries=0;
        read("收到新要求，已取消未发送的操作，重新查看现场。");
    }
    void control(String action) {
        if(closed())return;
        switch(action) {
            case "stop" -> close("授权已结束，已放方块保留。");
            case "pause" -> pause("已暂停。修改要求或点击继续可重新勘察。");
            case "resume" -> {if(paused()){retries=0;read("继续前重新勘察。");}}
            case "take" -> {auto=false;read("已交给桌面对话，正在刷新现场。");}
            case "auto" -> {
                if(!allowedAI){Desk.note("本次仅授权桌面模式。");return;}
                auto=true;read("自动设计已恢复。");
            }
            case "observe" -> {if(!auto && phase==Phase.DESKTOP)read("正在更新桌面现场。");}
            default -> Desk.note("没有执行未知操作。");
        }
    }
    private void remember(String note) {
        journal.add(note);
        if(journal.size()>12)journal.remove(0);
    }
    private void write(String name,Object obj) throws IOException {
        var temp=Files.createTempFile(dir,"export-", ".tmp");
        try {
            Files.writeString(temp,JSON.toJson(obj));
            Files.move(temp,dir.resolve(name),ATOMIC_MOVE,REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
    private Map<String,Object> stamp() {
        var m=new LinkedHashMap<String,Object>();
        m.put("session",id);m.put("revision",revision);m.put("phase",phase.name());
        return m;
    }
    private void publish() throws IOException {
        var m=stamp();
        m.put("updated",now());m.put("expires",until);m.put("mode",auto?"auto":"desktop");
        m.put("canAuto",allowedAI);m.put("status",status());m.put("detail",detail);
        m.put("stages",stages);m.put("calls",calls);m.put("reserved",reserved);
        m.put("origin",List.of(lot.x(),lot.y(),lot.z()));m.put("bounds",lot.bounds());
        write("state.json",m);heartbeat=now()+1500;
    }
    private void inbox() throws IOException {
        Path f=dir.resolve("next.json");
        if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS))return;
        if(Files.size(f)>32768) {close("桌面请求过大，已结束授权。");return;}
        String raw=Files.readString(f);
        Files.delete(f);
        try {
            var m=JsonParser.parseString(raw).getAsJsonObject();
            if(!id.equals(m.get("session").getAsString()))return;
            String op=m.get("op").getAsString();
            if(Set.of("stop","pause","take").contains(op)){control(op);return;}
            if(m.get("revision").getAsLong()!=revision){Desk.note("已忽略过期的桌面请求。");return;}
            if(Set.of("resume","auto","observe").contains(op)){control(op);return;}
            if(op.equals("steer")){steer(m.get("text").getAsString());return;}
            if(phase!=Phase.DESKTOP || auto || !op.equals("reply"))return;
            accept(Architect.parse(m.get("reply").toString()));
        } catch(RuntimeException ex){pause("桌面请求无效，未执行。"+ex.getMessage());}
    }
    private void observed() throws IOException {
        int changes=sampling.difference(current);
        current=sampling; sampling=null;
        current.paint(map);
        var ctx=new LinkedHashMap<String,Object>();
        ctx.put("requirements",instructions);
        ctx.put("completedStages",stages);
        ctx.put("remainingCalls",MAX_CALLS-calls);
        ctx.put("remainingBlocks",MAX_BLOCKS-reserved);
        ctx.put("changedCells",changes);
        ctx.put("lastAttempt",lastRows);
        ctx.put("journal",journal);
        var scene=current.describe();
        ctx.put("scene",scene);
        var nearby=new ArrayList<String>();
        for(Object name:(Collection<?>)scene.get("palette"))nearby.add(name.toString());
        ctx.put("materials",port.materials().recommend(String.join(" ",instructions),nearby,stages));
        if(!auto)transition(Phase.DESKTOP,"现场已更新，等待桌面设计。");
        else if(instructions.isEmpty())pause("请在输入框说出你想建什么。");
        else if(calls>=MAX_CALLS) {auto=false;transition(Phase.DESKTOP,"已达本次自动设计轮次上限，桌面仍可接手。");}
        else {
            calls++;
            transition(Phase.THINK,"");
            request=factory.start(Architect.fieldPrompt(ctx));
        }
        var snapshot=stamp();snapshot.put("context",ctx);
        write("scene.json",snapshot);
    }
    private void accept(Architect.Reply reply) {
        if(!Set.of("ask","done","build").contains(reply.action()))throw new IllegalArgumentException("未知现场动作。");
        Desk.add(auto?"Codex":"桌面",reply.message());
        remember(reply.message());
        if(reply.action().equals("ask")){pause("等待补充要求。");return;}
        candidate=reply;
        sampling=new Field(lot);
        transition(Phase.VERIFY,"");
    }
    private void replan(String problem) {
        String reason=problem.replaceAll("-?\\d{3,}","#");
        remember("需调整："+reason);
        if(++retries>2)pause("连续遇到冲突，已暂停。"+problem);
        else read("现场变化，重看后再决定下一步。"+problem);
    }
    private void verified() {
        if(sampling.difference(current)!=0 || !Arrays.equals(sampling.surface,current.surface)){
            replan("设计期间现场有变化。");return;
        }
        if(candidate.action().equals("done")){
            close("已结束本次施工，共核对 "+stages+" 段。");return;
        }
        lastRows=candidate.boxes();
        try {
            Plan plan=sampling.stage(lastRows,port.materials());
            if(reserved+plan.blocks>MAX_BLOCKS){pause("已达到授权的方块上限。");return;}
            port.requireAccess(plan);
            runner=new Runner(plan,port);
            if(runner.checkAll()!=plan.blocks) {replan("待放位置已改变。");return;}
            reserved+=plan.blocks;
            candidate=null;sampling=null;
            transition(Phase.BUILD,"开始第 "+(stages+1)+" 段，共 "+plan.blocks+" 格。");
        } catch(IllegalArgumentException ex){replan(ex.getMessage());}
        catch(IllegalStateException ex) {
            if(ex.getMessage()!=null && ex.getMessage().startsWith("冲突"))replan("目标位置已有其他方块。");
            else throw ex;
        }
    }
    private void work(long time) {
        try {
            if(!runner.tick(time))return;
            if(runner.checkAll()!=0){replan("本段回读有缺失。");return;}
            stages++;retries=0;
            remember("第 "+stages+" 段回读通过，"+runner.plan.blocks+" 格。");
            read("第 "+stages+" 段已核对，重新观察周围。");
        } catch(IllegalStateException ex) {
            if(ex.getMessage()!=null && ex.getMessage().startsWith("冲突"))replan(ex.getMessage());
            else throw ex;
        }
    }
    void tick() {
        if(closed())return;
        long t=now();
        if(t>=until){close("现场授权一小时已到期。");return;}
        try {
            if(t>=checkAt){checkAt=t+100;inbox();}
            switch(phase){
                case READ -> {if(t>=resampleAt && sampling.sample(port,192))observed();}
                case THINK -> {if(request.done()) {var r=request.receive();request=null;accept(r);}}
                case VERIFY -> {if(sampling.sample(port,192))verified();}
                case BUILD -> work(t);
                default -> {}
            }
            if(t>=heartbeat)publish();
        } catch(Exception ex) {
            if(ex instanceof IOException)close("本地通信失败，已停止。请检查工坊目录。");
            else if(ex instanceof java.util.concurrent.CompletionException)pause("自动设计暂时不可用。可重试或交给桌面。");
            else pause("已暂停。"+ex.getMessage());
        }
    }
}

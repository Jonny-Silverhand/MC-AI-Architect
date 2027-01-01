package village;

import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=Workshop.ID, value=Dist.CLIENT)
public final class ClientCommands {
    private static ClientLevel world;
    private static ClientPacketListener link;
    private static ClientPort port;
    private static Survey survey;
    private static Plan.Site site;
    private static SurveyCache cache;
    private static boolean unreadable,unsaved;
    private static Runner runner;
    private static int code;
    private static boolean running;
    private static long expires;
    private static String bounds="";
    static LiveProject live;
    static boolean active(){return live!=null && !live.closed();}
    static boolean busy() { return active() || survey != null || running; }
    static int percent() {return active()?live.progress():survey!=null?survey.percent():running?runner.percent():-1;}
    static int ticket() {return runner!=null && !running && now()<=expires ? code : 0;}
    static String bounds() {return bounds;}
    static Plan visiblePlan() {return active()?live.plan():runner==null ? null : runner.plan;}
    static void invalidate() {if (!busy())clearJob();}
    static boolean hasSurvey(){return Desk.terrain!=null || unreadable;}
    static boolean canSurvey(){return !busy() && !hasSurvey();}
    static boolean cached(){return Desk.terrain!=null && cache!=null && !unsaved;}

    static void restoreSurvey(SurveyCache storage) {
        cache=storage;
        unreadable=false;unsaved=false;
        if(storage==null){
            Desk.note("暂时无法识别这个世界，勘察仅保存在本次连接中。");
            return;
        }
        try {
            var saved=storage.load();
            if(saved==null)return;
            Desk.newSurvey(saved.map());
            site=saved.map().site;
            Desk.lot=saved.lot();
            int width=saved.map().width;
            String selection=Desk.lot!=null?"金框已恢复。"+Desk.lot.bounds()+"。":
                saved.map().selected>=0?"已恢复第一角，请点对角。":"点击地图选择两个对角。";
            Desk.note("已从本机恢复 "+width+" × "+width+" 格勘察。"+selection+
                "点击“重选”才会清空本地勘察。");
        } catch(Exception ex) {
            unreadable=true;
            Desk.note("本地勘察缓存无法读取或高度范围已变，已保留原文件。点击“重选”可清空后再勘察。");
        }
    }
    static void rememberSurvey() {
        var map=Desk.terrain;
        if(map==null || cache==null || unreadable)return;
        map.dirty=false;
        try {
            cache.store(map,Desk.lot);
            unsaved=false;
        } catch(Exception ex){
            if(!unsaved)Desk.note("勘察未能写入本机，退出后可能丢失最近改动。请检查 mcai 目录。");
            unsaved=true;
        }
    }
    static void reselect() {
        if(busy() || !hasSurvey())return;
        try {
            if(cache!=null)cache.clear(Desk.terrain);
        } catch(Exception ex){
            Desk.note("无法清空缓存，已保留当前地图。请检查 mcai 目录。");
            return;
        }
        clearJob();
        site=null;
        unreadable=false;unsaved=false;
        Desk.newSurvey(null);
        Desk.note("已清空此世界当前维度的勘察和选区，点击“勘察”重新选址。");
    }
    static void startField(Field.Lot lot,boolean auto,String requirements) {
        if(!attach() || busy() || lot.site()!=site || Desk.terrain==null)return;
        clearJob();
        try {
            live=new LiveProject(lot,Desk.terrain,port,auto,requirements,LiveProject.DIR,
                Architect::new);
        } catch(Exception ex) { say("无法创建工地。"+ex.getMessage()); }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cmd(String name) {
        return LiteralArgumentBuilder.literal(name);
    }
    private static RequiredArgumentBuilder<CommandSourceStack,Integer> arg(String name, int min, int max) {
        return RequiredArgumentBuilder.argument(name,IntegerArgumentType.integer(min,max));
    }
    @SubscribeEvent public static void register(RegisterClientCommandsEvent event) {
        var root = cmd("mcai").executes(c -> act("help",0));
        for (String name : new String[]{"help","check","preview","status","stop"})
            root.then(cmd(name).executes(c -> act(name,0)));
        root.then(cmd("scan").executes(c -> act("scan",48))
            .then(arg("radius",8,96).executes(c -> act("scan",IntegerArgumentType.getInteger(c,"radius")))));
        root.then(cmd("build").then(arg("code",100000,999999)
            .executes(c -> act("build",IntegerArgumentType.getInteger(c,"code")))));
        event.getDispatcher().register(root);
    }

    private static long now() { return System.nanoTime()/1_000_000L; }
    private static Path folder() { return Minecraft.m_91087_().f_91069_.toPath().resolve("mcai"); }
    private static void say(String msg) {
        var mc=Minecraft.m_91087_();
        Desk.note(msg);
        if(mc.f_91080_ instanceof WorkshopScreen)return;
        var player = mc.f_91074_;
        if (player != null) player.m_5661_(Component.m_237113_("§3[村落工坊] §r" + msg),false);
    }
    static String state() {
        if(active())return live.status();
        if (survey != null) return "正在勘察地表";
        if (running) return "施工中 " + runner.progress();

        if (runner != null) return "预检通过，等待确认";

        if(unreadable)return "缓存不可用";
        return site == null ? "未扫描" : cached()?"勘察已缓存":"勘察未持久保存";
    }
    private static void clearJob() {
        runner = null;
        code = 0;
        running = false;
        survey = null;
    }
    static void reset() {
        if(active())live.close("连接或维度变化，工地授权已结束。");
        live=null;
        clearJob();
        if(unsaved)rememberSurvey();
        cache=null;
        unreadable=false;unsaved=false;
        Desk.reset();
        world = null;
        link = null;
        site = null;
        port = null;
    }
    private static SurveyCache storage(Minecraft mc) {
        var local=mc.m_91092_();
        String id;
        if(local!=null)id=SurveyCache.save(local.m_129843_(LevelResource.f_78182_));
        else {
            var remote=link.m_245416_();
            if(remote==null)remote=mc.m_91089_();
            if(remote==null || remote.f_105363_==null || remote.f_105363_.isBlank())return null;
            id=SurveyCache.server(remote.f_105363_);
        }
        return new SurveyCache(folder(),id,world.m_46472_().m_135782_().toString(),
            world.m_141937_(),world.m_151558_());
    }
    private static void fail(Exception ex) {
        String progress = running ? "（" + runner.progress() + "）" : "";
        clearJob();
        String detail = ex.getMessage();
        if (detail == null) detail = ex.getClass().getSimpleName();
        say("已停止" + progress + "。" + detail.substring(0,Math.min(180,detail.length())));
    }
    static boolean attach() {
        var mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null || mc.f_91074_ == null || mc.m_91403_() == null) return false;
        if (world != mc.f_91073_ || link != mc.m_91403_()) {
            reset();
            world = mc.f_91073_;
            link = mc.m_91403_();
            var materials=MaterialScanner.scan(world,folder());
            port = new ClientPort(world,link,materials);
            restoreSurvey(storage(mc));
            Desk.note("智能材料库已就绪，模组建材 "+materials.items.size()+" 种。点击「材料库」查看。");
        }
        return true;
    }
    static void browse(String query){
        if(port!=null)Desk.note(port.materials().browse(query));
    }
    static int act(String action, int value) {
        if(!attach())return 0;
        var mc=Minecraft.m_91087_();
        try {
            if (busy() && !action.equals("stop") && !action.equals("status")
                && !action.equals("help") && !action.equals("check")) {
                say(state()+"。可点击“停止”结束当前任务。");
                return 0;
            }
            switch (action) {
                case "check" -> say(port.access()+"。仅检查指令列表，未测试写入。");
                case "status" -> say(state());
                case "scan" -> {
                    if(!canSurvey()){say("已保留上次勘察。要更换地点，请先在 F8 点击“重选”。");return 0;}
                    if(value<8 || value>96)throw new IllegalArgumentException("半径范围为 8 到 96 格。");
                    clearJob();
                    survey = new Survey(world,mc.f_91074_.m_20183_(),value);
                    say("只读勘察中，半径 "+value+" 格。");
                }
                case "preview" -> {
                    clearJob();
                    if (site == null) throw new IllegalStateException("请先勘察地形。");
                    Plan plan = Plan.load(folder().resolve("plan.json"),site);
                    runner = new Runner(plan,port);
                    int missing = runner.checkAll();
                    var xs = plan.steps.stream().mapToInt(Plan.Step::x).min().getAsInt();
                    var xe = plan.steps.stream().mapToInt(Plan.Step::x2).max().getAsInt();
                    var zs = plan.steps.stream().mapToInt(Plan.Step::z).min().getAsInt();
                    var ze = plan.steps.stream().mapToInt(Plan.Step::z2).max().getAsInt();
                    var ys = plan.steps.stream().mapToInt(Plan.Step::y).min().getAsInt();
                    var ye = plan.steps.stream().mapToInt(Plan.Step::y2).max().getAsInt();
                    bounds="X " + xs+"…"+xe+"  Y "+ys+"…"+ye+"  Z "+zs+"…"+ze
                        +"，待放 "+missing+" / "+plan.blocks+" 格，最多 "+plan.steps.size()+" 条指令。";
                    say("预检范围 "+bounds);
                    if (missing == 0) { clearJob(); break; }
                    port.requireAccess(plan);
                    code = ThreadLocalRandom.current().nextInt(100000,1000000);
                    expires = now()+300000;
                    if(mc.f_91080_ instanceof WorkshopScreen)say("预检通过，5 分钟内可点击“开工”确认。");
                    else say("仅确认施工后输入 /mcai build "+code+"，5 分钟内有效。/mcai stop 停止后续指令，已放方块会保留。");
                }
                case "build" -> {
                    if (value==0 || runner == null || code != value || now() > expires)
                        throw new IllegalStateException("请重新预检。");
                    port.requireAccess(runner.plan);
                    runner.checkAll();
                    code = 0;
                    running = true;
                    say("开始逐批施工。点击“停止”可中止后续批次。");
                }
                case "stop" -> {
                    if(active())live.control("stop");
                    clearJob();
                    say("已取消任务。已发送的指令不会撤销。");
                }
                default -> say("/mcai check 查看权限 · scan [8-96] 勘察 · preview 预检 · build 确认码 施工 · status 进度 · stop 停止");
            }
            return 1;
        } catch (Exception ex) { fail(ex); return 0; }
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.m_91087_();
        while (WorkshopKeys.consume()) {
            if(mc.f_91080_==null && attach()) mc.m_91152_(new WorkshopScreen());
        }
        if(world==null)return;
        if (world != mc.f_91073_ || link != mc.m_91403_() || mc.f_91074_ == null || !link.m_6198_()) {
            reset();
            return;
        }
        try {
            if(active()){
                live.tick();
                if(Desk.terrain!=null && Desk.terrain.dirty)rememberSurvey();
                return;
            }
            if (survey != null && survey.tick()) {
                site = survey.save(folder(),port.access());
                Desk.newSurvey(survey.terrain());
                survey = null;
                rememberSurvey();
                int width = 2*site.radius()+1;
                say("勘察完成，覆盖 "+site.seen().cardinality()+" / "+width*width+" 列。"+port.access());
            }
            if (running && runner.tick(now())) {
                String progress = runner.progress();
                int left = runner.checkAll();
                clearJob();
                say(left == 0 ? "施工完成，客户端复检通过。"+progress : "已停止，复检发现 "+left+" 格缺失，请重新预检。");
            } else if (!running && runner != null && now() > expires) {
                clearJob();
                say("确认已过期，请重新预检。");
            }
        } catch (Exception ex) { fail(ex); }
    }
}

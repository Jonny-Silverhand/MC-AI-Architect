package village;

import java.util.*;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;

public final class WorkshopTest {
    static int passed;
    static final BitSet loaded = new BitSet();
    static final Plan.Site site = new Plan.Site("abc","minecraft:overworld",-3,64,-10,8,-64,320,loaded);
    static final String single = "[-1,65,-9,-1,65,-9,\"minecraft:spruce_stairs[facing=east,half=top]\"]";
    static final String floor = "[-6,64,-11,-1,64,-9,\"minecraft:oak_planks\"]";
    static String data(String rows) {
        return "{\"version\":1,\"scan\":\"abc\",\"dimension\":\"minecraft:overworld\",\"steps\":["+rows+"]}";
    }
    static Plan plan(String rows) { return Plan.parse(data(rows),site); }
    static void check(boolean success) {
        if (!success) throw new AssertionError();
        passed++;
    }
    static void reject(Runnable fn) {
        try { fn.run(); } catch (RuntimeException ok) { passed++; return; }
        throw new AssertionError("Unexpected acceptance");
    }
    static class SimulatedPort implements Runner.Port {
        boolean conflict;
        Set<Plan.Step> built = new HashSet<>();
        List<String> sent = new ArrayList<>();
        public int missing(Plan.Step step) {
            if (conflict) throw new IllegalStateException("blocked");
            return built.contains(step) ? 0 : step.volume();
        }
        public void send(String cmd) { sent.add(cmd); }
    }
    static void commands() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        ClientCommands.register(new RegisterClientCommandsEvent(dispatcher,null));
        var root = dispatcher.getRoot().getChild("mcai");
        check(root != null && root.getChildren().size()==7);
        for (String s : List.of("mcai","mcai scan 8","mcai scan 96","mcai scan","mcai check",
            "mcai preview","mcai build 123456","mcai status","mcai stop","mcai help")) {
            var parsed = dispatcher.parse(s,(CommandSourceStack)null);
            check(parsed.getContext().getCommand() != null && !parsed.getReader().canRead());
        }
        for (String s : List.of("mcai build","mcai build 10","mcai scan 999","mcai scan 0","mcai run")) {
            var parsed = dispatcher.parse(s,(CommandSourceStack)null);
            check(parsed.getContext().getCommand() == null || parsed.getReader().canRead());
        }
    }
    static void demo(java.nio.file.Path file) throws Exception {
        BitSet known = new BitSet();
        known.set(0,49*49);
        var sim = new Plan.Site("DEMO","minecraft:overworld",0,65,0,24,-64,320,known);
        var p = Plan.load(file,sim);
        check(p.blocks==180 && p.steps.size()==34);
        reject(()->Plan.parse(com.google.gson.JsonParser.parseString(data(single)).toString(),sim));
        var port = new SimulatedPort();
        var runner = new Runner(p,port);
        check(runner.checkAll()==180 && port.sent.isEmpty());
        long time = 1000;
        for(var step:p.steps) {
            check(!runner.tick(time) && port.sent.get(port.sent.size()-1).equals(step.command()));
            port.built.add(step);
            time += 550;
        }
        check(runner.tick(time) && port.sent.size()==34 && runner.checkAll()==0);
    }
    public static void main(String[] args) throws Exception {
        commands();
        demo(java.nio.file.Path.of(args[0]));
        InterfaceTest.run(java.nio.file.Path.of(args[0]).getParent());
        CacheTest.run(java.nio.file.Path.of(args[0]).getParent());
        MaterialsTest.run(java.nio.file.Path.of(args[0]).getParent());
        new FieldTest(java.nio.file.Path.of(args[0]).getParent()).exercise();
        loaded.set(0,289);
        var p = plan(floor+","+single);
        check(p.blocks == 19);
        check(p.steps.get(0).command().equals("fill -6 64 -11 -1 64 -9 minecraft:oak_planks keep"));
        check(p.steps.get(1).command().equals("setblock -1 65 -9 minecraft:spruce_stairs[facing=east,half=top] keep"));
        reject(()->plan(floor+","+floor));
        reject(()->plan(""));
        reject(()->plan(floor.replace("-6","-12")));
        reject(()->plan(floor.replace("-6","2")));
        reject(()->plan(floor.replace("-6","-5.6")));
        reject(()->plan(floor.replace("64","129")));
        reject(()->plan(floor.replace("-1,64,-9","5,100,-3")));
        reject(()->Plan.parse(data(floor).replace("abc","xyz"),site));
        reject(()->Plan.parse(data(floor).replace("overworld","the_nether"),site));
        for (String name : List.of("air","command_block","tnt","chest","lava","water",
                "oak_planks destroy","stone{foo:1}","stone\\nkill","oak_slab[waterlogged=true]"))
            reject(()->plan(floor.replace("oak_planks",name)));
        loaded.clear(8*17+8);
        reject(()->plan(floor));
        loaded.set(8*17+8);
        var port = new SimulatedPort();
        var build = new Runner(p,port);
        check(build.checkAll() == 19 && port.sent.isEmpty());
        port.conflict = true;
        reject(build::checkAll);
        reject(()->build.tick(1000));
        check(port.sent.isEmpty());
        port.conflict = false;
        check(!build.tick(1000) && port.sent.size() == 1);
        check(!build.tick(1950) && port.sent.size() == 1);
        port.built.add(p.steps.get(0));
        check(!build.tick(2000) && port.sent.size() == 2);
        port.built.add(p.steps.get(1));
        check(!build.tick(2100));
        check(build.tick(2550) && build.checkAll() == 0);
        check(new Runner(p,port).tick(3000) && port.sent.size() == 2);
        port.built.clear();
        var timeout = new Runner(p,port);
        timeout.tick(500);
        reject(()->timeout.tick(10500));
        check(port.sent.size() == 3);
        port.built.add(p.steps.get(0));
        var resume = new Runner(p,port);
        check(resume.checkAll()==1 && !resume.tick(600) && port.sent.get(3).startsWith("setblock "));
        System.out.println("PASS: "+passed+" offline Forge command, validation and queue checks");
    }
}

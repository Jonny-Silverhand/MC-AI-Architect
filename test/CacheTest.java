package village;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static village.WorkshopTest.check;

final class CacheTest {
    static SurveyCache storage(Path dir,String host,String dim) {
        return new SurveyCache(dir,SurveyCache.server(host),dim,-64,320);
    }
    static void run(Path work) throws Exception {
        Path dir=Files.createTempDirectory(work,"survey-");
        String dim="minecraft:overworld";
        var cache=storage(dir,"Server.Example:25565",dim);
        var next=storage(dir,"server.example",dim);
        var other=storage(dir,"server.example:25566",dim);
        var nether=storage(dir,"server.example","minecraft:the_nether");
        var local=new SurveyCache(dir,SurveyCache.save(dir.resolve("saves/a")),dim,-64,320);
        var local2=new SurveyCache(dir,SurveyCache.save(dir.resolve("saves/b")),dim,-64,320);
        check(cache.file.equals(next.file) && !local.file.equals(local2.file));
        var t=InterfaceTest.sample(work.resolve("scan.json"));
        check(cache.load()==null);
        cache.store(t,null);
        check(other.load()==null && nether.load()==null && local.load()==null);
        check(cache.load().map().selected==-1);
        check(!Files.readString(cache.file).contains("server.example"));
        other.store(t,null);
        local.store(t,null);
        ClientCommands.reset();
        ClientCommands.restoreSurvey(next);
        check(Desk.terrain!=null && ClientCommands.cached() && !ClientCommands.canSurvey());
        check(Desk.terrain.site.seen().equals(t.site.seen()) && Arrays.deepEquals(Desk.terrain.columns,t.columns));
        check(Arrays.equals(Desk.terrain.colors,t.colors) && Arrays.equals(Desk.terrain.palette,t.palette));
        int a=t.index(10,11),b=t.index(-5,-7);
        Desk.choose(a);
        ClientCommands.reset();
        check(Desk.terrain==null && Files.exists(cache.file));
        ClientCommands.restoreSurvey(cache);
        check(Desk.terrain.selected==a && Desk.lot==null);
        Desk.choose(b);
        String original=Desk.lot.bounds();
        int y=Desk.lot.y();
        check(Desk.lot.width()==16 && Desk.lot.depth()==19);
        Desk.choose(t.index(0,0));
        check(Desk.lot.bounds().equals(original) && Desk.terrain.selected==a);
        Desk.ai=true;Desk.brief="旧要求";
        ClientCommands.reset();
        ClientCommands.restoreSurvey(other);
        check(Desk.terrain!=null && Desk.lot==null && Desk.terrain.selected==-1);
        ClientCommands.reset();
        ClientCommands.restoreSurvey(next);
        check(Desk.terrain.selected==a && Desk.lot.site()==Desk.terrain.site && Desk.lot.bounds().equals(original));
        check(Desk.brief.isEmpty() && !Desk.auto() && !ClientCommands.busy() && ClientCommands.ticket()==0);
        // New higher roof inside the original lot, restored without re-deriving the Y bounds.
        for(int z=-7;z<=11;z++)for(int x=-5;x<=10;x++)
            Desk.terrain.update(t.index(x,z),y+10,"minecraft:bricks");
        check(Desk.terrain.dirty);
        int[] colors=Desk.terrain.colors.clone();
        ClientCommands.rememberSurvey();
        check(!Desk.terrain.dirty);
        ClientCommands.reset();
        ClientCommands.restoreSurvey(cache);
        check(Arrays.equals(Desk.terrain.colors,colors));
        check(Desk.terrain.columns[b][0]==y+10 && Desk.lot.bounds().equals(original));
        Desk.near();
        check(next.load().lot().width()==25);
        Path export=dir.resolve("scan.json");
        Files.writeString(export,"{\"scan\":\"unrelated\"}");
        ClientCommands.reselect();
        check(Files.exists(export) && cache.load()==null && ClientCommands.canSurvey());
        check(other.load()!=null && local.load()!=null);
        ClientCommands.reset();
        ClientCommands.restoreSurvey(next);
        check(Desk.terrain==null && Desk.lot==null && ClientCommands.canSurvey());
        Files.copy(work.resolve("scan.json"),export,StandardCopyOption.REPLACE_EXISTING);
        cache.store(t,null);
        ClientCommands.restoreSurvey(cache);
        ClientCommands.reselect();
        check(!Files.exists(export) && !Files.exists(cache.file));
        cache.store(t,null);
        var text=Files.readString(cache.file);
        for(String bad:List.of("{",text.replace("\"version\":2","\"version\":3"),
            text.replace("\"radius\":24","\"radius\":500"),
            text.replace("\"selected\":-1","\"selected\":99999999"),
            text.replace("\"selected\":-1","\"selected\":1,\"lot\":[0,64,0,99,99]"),
            text.replace("\"height\":[-64,320]","\"height\":[0,256]"),
            text.replace("\"scope\":\"","\"scope\":\"wrong"))){
            Files.writeString(cache.file,bad);
            ClientCommands.reset();
            ClientCommands.restoreSurvey(cache);
            check(Desk.terrain==null && !ClientCommands.canSurvey() && Files.readString(cache.file).equals(bad));
            ClientCommands.reselect();
            check(!Files.exists(cache.file) && ClientCommands.canSurvey());
        }
        // Interrupted save leaves the last successfully written survey readable.
        cache.store(t,null);
        try {cache.store(t,Field.Lot.select(next.load().map(),a,b));throw new AssertionError();}
        catch(IOException expected){check(next.load().map().site.id().equals(t.site.id()));}
        ClientCommands.reset();
        System.out.println("PASS: cache persistence, separate worlds, selection, fixed height, reset, damaged files");
    }
}

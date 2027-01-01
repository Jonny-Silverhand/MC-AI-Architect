package village;

import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static village.WorkshopTest.*;

final class MaterialsTest {
    static Materials sample(){
        var lib=new Materials();
        for(String id:List.of("quark:limestone_bricks","create:cut_granite_bricks","mcwwindows:oak_window2",
            "another_furniture:oak_chair","mcwfences:oak_picket_fence","farmersdelight:canvas_rug")){
            var states=id.endsWith("chair")||id.endsWith("window2")?
                Map.of("facing",List.of("east","west","north","south")):Map.<String,List<String>>of();
            lib.add(id,Materials.classify(id),states);
        }
        return lib;
    }
    static void run(Path work)throws Exception{
        Materials lib=sample();
        check(lib.items.size()==6 && lib.browse("窗户").contains("mcwwindows:oak_window2"));
        check(lib.browse("橡木").contains("another_furniture:oak_chair"));
        check(lib.recommend("海岸白色墙体",List.of("minecraft:sand"),0).get(0).id().equals("quark:limestone_bricks"));
        check(lib.recommend("保留座椅",List.of(),4).get(0).id().equals("another_furniture:oak_chair"));
        check(lib.recommend("",List.of("create:cut_granite_bricks"),0).get(0).id().equals("create:cut_granite_bricks"));
        check(lib.recommend("用红砖",List.of(),0).get(0).id().equals("create:cut_granite_bricks"));
        check(lib.recommend("用 mcwwindows",List.of(),1).get(0).id().equals("mcwwindows:oak_window2"));
        for(String denied:List.of("unknown:oak_chair","minecraft:command_block","create:mechanical_drill",
            "quark:trapped_chest","quark:infested_stone","farmersdelight:oak_cabinet","handcrafted:oak_bed",
            "mcwwindows:oak_window2{}","mcwstairs:oak_stairs destroy","supplementaries:bomb"))
            check(!Materials.candidate(denied));
        var t=InterfaceTest.sample(work.resolve("scan.json"));
        var lot=Field.Lot.select(t,t.index(0,0),t.index(8,8));
        var f=new Field(lot);
        check(f.sample(new FieldTest.Ground(lot),2000));
        String post="post 6 0 1 ";
        String id="another_furniture:oak_chair";
        reject(()->f.stage(List.of(post+id)));
        check(f.stage(List.of(post+id+"[facing=west]"),lib).steps.get(0).command().endsWith(id+"[facing=west] keep"));
        for(String bad:List.of(id+"[facing=up]",id+"[facing=west,facing=east]",id+"[waterlogged=true]",
            id+"[facing=west]{}","quark:missing_bricks","foo:bar","quark:limestone_bricks[axis=y]",id+" destroy"))
            reject(()->f.stage(List.of(post+bad),lib));
        var path=Files.createTempDirectory(work,"materials-").resolve("cache.json");
        var tags=Map.of(id,Materials.classify(id));
        MaterialScanner.save(path,tags);
        check(MaterialScanner.read(path).equals(tags));
        Files.writeString(path,"{");
        check(MaterialScanner.read(path).isEmpty());
        var blocked=new SimulatedPort(){
            public void beforeSend(Plan.Step s){throw new IllegalStateException("support");}
        };
        reject(()->new Runner(f.stage(List.of(post+id),lib),blocked).tick(1000));
        check(blocked.sent.isEmpty());
        System.out.println("PASS: material selection, properties, namespaced placement, cache and support guard");
    }

    // Optional local pack audit. Resource names alone never grant placement permission.
    public static void main(String[] args)throws Exception{
        var ids=new TreeSet<String>();
        try(var files=Files.list(Path.of(args[0]))){
            for(var file:files.filter(p->p.toString().endsWith(".jar")).toList()){
                try(var zip=new ZipFile(file.toFile())){
                    zip.stream().map(e->e.getName()).filter(n->n.startsWith("assets/") && n.contains("/blockstates/") && n.endsWith(".json"))
                        .map(n->n.substring(7,n.length()-5).replace("/blockstates/",":"))
                        .filter(Materials::candidate).forEach(ids::add);
                }
            }
        }
        var counts=new TreeMap<String,Integer>();
        for(String id:ids)counts.merge(id.split(":")[0],1,Integer::sum);
        System.out.println("Candidate resources before runtime checks: "+ids.size()+" "+counts);
        for(String id:sample().items.keySet())if(!ids.contains(id))throw new AssertionError(id);
    }
}

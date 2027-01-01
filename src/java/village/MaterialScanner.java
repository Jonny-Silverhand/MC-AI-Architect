package village;

import com.google.gson.Gson;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Cache only classification, re-check registration and properties for each connection. */
final class MaterialScanner {
    private static final java.util.regex.Pattern LABEL=java.util.regex.Pattern.compile("[一-龥]{1,12}");
    private static final Gson JSON=new Gson();
    private record Cache(int version,Map<String,Materials.Tags> tags){}
    static Map<String,Materials.Tags> read(Path file){
        try{
            if(Files.isRegularFile(file) && Files.size(file)<4_000_000){
                Cache c=JSON.fromJson(Files.readString(file),Cache.class);
                if(c.version==1 && c.tags!=null)return c.tags;
            }
        }catch(Exception ignored){}
        return Map.of();
    }
    static void save(Path file,Map<String,Materials.Tags> data)throws IOException {
        SurveyCache.atomic(file,JSON.toJson(new Cache(1,data)));
    }
    private static <T extends Comparable<T>> List<String> options(Property<T> p){
        return p.m_6908_().stream().map(p::m_6940_).filter(v->v.matches("[a-z0-9_]+")).sorted().toList();
    }
    static boolean usable(BlockState s){
        return !s.m_60795_() && !s.m_155947_() && s.m_60819_().m_76178_() &&
            !(s.m_60734_() instanceof FallingBlock) && !(s.m_60734_() instanceof EntityBlock) &&
            !(s.m_60734_() instanceof DoorBlock) && !(s.m_60734_() instanceof BedBlock);
    }
    private static Map<String,List<String>> attributes(String id,BlockState s){
        var states=new TreeMap<String,List<String>>();
        for(var p:s.m_61147_()){
            String k=p.m_61708_();
            if(k.equals("part") && !id.startsWith("mcwwindows:"))return null;
            if(k.equals("half") && options(p).contains("upper"))return null;
            if(Set.of("facing","axis","half","color","horizontal_facing").contains(k) ||
                k.equals("type") && id.endsWith("_slab")){
                var values=options(p).stream().filter(v->!v.equals("double")&&!v.equals("up")&&!v.equals("down")).toList();
                if(!values.isEmpty())states.put(k,values);
            }
        }
        return states;
    }
    static Materials scan(ClientLevel world,Path dir){
        var result=new Materials();
        Path file=dir.resolve("materials-v1.json");
        var cached=read(file);
        var next=new TreeMap<String,Materials.Tags>();
        int skipped=0;
        for(Block block:BuiltInRegistries.f_256975_){
            try{
                String id=BuiltInRegistries.f_256975_.m_7981_(block).toString();
                if(!Materials.candidate(id) || !block.m_245993_(world.m_246046_()))continue;
                BlockState state=block.m_49966_();
                if(!usable(state))continue;
                var props=attributes(id,state);
                if(props==null)continue;
                var tags=cached.get(id);
                if(tags==null || !LABEL.matcher(String.valueOf(tags.use())).matches() ||
                    !LABEL.matcher(String.valueOf(tags.material())).matches() ||
                    !LABEL.matcher(String.valueOf(tags.tone())).matches())tags=Materials.classify(id);
                next.put(id,tags);
                result.add(id,tags,props);
            }catch(RuntimeException | LinkageError e){skipped++;}
        }
        if(!next.equals(cached))try{save(file,next);}catch(Exception e){Desk.note("材料分类缓存写入失败，本次仍可用。");}
        if(skipped>0)Desk.note("跳过 "+skipped+" 个无法读取的方块。");
        return result;
    }
}

package village;

import java.util.*;
import java.util.regex.Pattern;

/** Session-local permission set. Only the scanner adds entries, never the disk cache or model. */
final class Materials {
    record Tags(String use,String material,String tone) {}
    record Item(String id,Tags tags,Map<String,List<String>> states) {}
    static final Materials EMPTY=new Materials();
    private static final Pattern ID=Pattern.compile("[a-z0-9_]+:[a-z0-9_]{1,90}");
    private static final Pattern HAZARD=Pattern.compile(".*(tnt|bomb|fire|lava|infested|unstable|portal|spawner|radioactive|falling|trapped|powered|command|explosive|piston|redstone|magnet|fluid|chest|barrel|fan_|_ore_|suspicious|encased|torch|cannon|engine|door|gate|bed_|windmill).*");
    private static final Map<String,Pattern> RULES=new LinkedHashMap<>();
    static {
        rule("mcwwindows","[a-z0-9_]+_(window2?|parapet)");
        rule("mcwstairs","[a-z0-9_]+_(stairs|railing|balcony|platform)");
        rule("mcwfences","[a-z0-9_]+_(wall|fence|railing)");
        rule("handcrafted another_furniture","[a-z0-9_]+_(chair|table|stool|bench|counter|sofa|corner_trim|pillar_trim)");
        rule("farmersdelight","canvas_rug|tatami_mat|[a-z0-9_]+_crate");
        rule("create quark supplementaries architects_palette decorative_blocks biomesoplenty regions_unexplored biomeswevegone environmental ecologics autumnity atmospheric upgrade_aquatic woodworks vinery meadow beachparty twigs",
            "(?:[a-z0-9_]+_)?(?:bricks|brick_tiles|tiles|limestone|basalt|jasper|marble|planks|pillar|log|wood|slab|stairs|wall|fence|beam|boards|shingles|pavement|terracotta|mosaic|panels|parquet|glass|glass_pane|stone|cobblestone|sandstone|granite|diorite|andesite|calcite|scoria|tuff)");
    }
    private static void rule(String mods,String regex){
        var p=Pattern.compile(regex);
        for(String mod:mods.split(" "))RULES.put(mod,p);
    }
    static boolean candidate(String id){
        if(!ID.matcher(id).matches())return false;
        int sep=id.indexOf(':');
        var rule=RULES.get(id.substring(0,sep));
        String path=id.substring(sep+1);
        return rule!=null && rule.matcher(path).matches() && !HAZARD.matcher(path).matches();
    }
    private static String first(String path,String fallback,String... pairs){
        for(int i=0;i<pairs.length;i+=2)
            for(String word:pairs[i].split("\\|"))if(path.contains(word))return pairs[i+1];
        return fallback;
    }
    static Tags classify(String id){
        String p=id.substring(id.indexOf(':')+1);
        String use=first(p,"墙体","window|glass","窗户","fence|railing|wall|parapet","围栏","stairs","楼梯",
            "chair|sofa|bench|stool","座椅","counter|table","桌台","trim|balcony|platform","装饰",
            "shingles","屋顶","pillar|beam|log|wood","梁柱","rug|mat|slab|planks|pavement|parquet","地板");
        String material=first(p,"其他","sandstone","砂岩","dark_oak","深色橡木","spruce","云杉","birch","白桦",
            "oak","橡木","cherry","樱花木","acacia","金合欢","mangrove","红树","bamboo","竹",
            "limestone","石灰岩","granite","花岗岩","diorite","闪长岩","andesite","安山岩","glass","玻璃",
            "terracotta","陶瓦","brick","砖","planks|log|wood","木材","stone|basalt|slate","石材");
        String tone=first(p,"自然色","black|deepslate|basalt|scoria","黑","blue|lapis","蓝","green|moss","绿",
            "pink|cherry","粉","white|calcite|diorite|birch|limestone","白","orange|acacia","橙",
            "red|mangrove|jasper|crimsite|granite","红","sandstone|yellow|bamboo","黄","gray|stone|andesite","灰",
            "dark_oak|spruce","深棕","oak|wood","浅棕");
        return new Tags(use,material,tone);
    }
    final Map<String,Item> items=new TreeMap<>();
    void add(String id,Tags tags,Map<String,List<String>> states){
        if(candidate(id))items.put(id,new Item(id,tags,Map.copyOf(states)));
    }
    boolean allows(String block){
        int i=block.indexOf('[');
        var item=items.get(i<0?block:block.substring(0,i));
        if(item==null)return false;
        if(i<0)return true;
        if(!block.endsWith("]"))return false;
        var keys=new HashSet<String>();
        for(String entry:block.substring(i+1,block.length()-1).split(",",-1)){
            String[] kv=entry.split("=",-1);
            if(kv.length!=2 || !keys.add(kv[0]) || !item.states.getOrDefault(kv[0],List.of()).contains(kv[1]))return false;
        }
        return true;
    }
    String browse(String query){
        String q=query.strip().toLowerCase(Locale.ROOT);
        if(items.isEmpty())return "暂无通过筛选的模组建材，可继续使用原版材料。";
        var counts=new TreeMap<String,Integer>();
        var matches=new ArrayList<String>();
        for(var m:items.values()){
            counts.merge(m.tags.use,1,Integer::sum);
            if(!q.isEmpty() && (m.id+" "+m.tags.use+m.tags.material+m.tags.tone).contains(q))matches.add(m.id);
        }
        if(!q.isEmpty())return "匹配 "+matches.size()+" 项。"+String.join("  ",matches.stream().limit(8).toList());
        return "模组建材 "+items.size()+" 种。"+counts.toString().replace("="," ").replaceAll("[{}]","")+
            "。输入「材料 橡木」或「材料 窗户」可查前八项。实际放置以服务端回读为准。";
    }
    List<Item> recommend(String request,Collection<String> nearby,int stage){
        var seen=new HashSet<String>();
        for(String block:nearby)seen.add(block.split("\\[",2)[0]);
        String brief=request.toLowerCase(Locale.ROOT);
        boolean dark=brief.matches("(?s).*(深色|暗色|暗黑|哥特).*");
        boolean light=!dark && (brief.matches("(?s).*(海岸|海边|地中海|明亮|浅色).*") ||
            seen.stream().anyMatch(k->k.contains("sand")||k.contains("water")));
        var localMaterials=new HashSet<String>();
        for(String id:seen)if(items.containsKey(id))localMaterials.add(items.get(id).tags.material);
        else if(id.startsWith("minecraft:"))localMaterials.add(classify(id).material);
        localMaterials.remove("其他");
        var ranked=new TreeMap<Integer,List<Item>>(Comparator.reverseOrder());
        for(Item m:items.values()){
            Tags t=m.tags;
            int score=seen.contains(m.id)?12:0;
            if(brief.contains(m.id))score+=100;
            if(brief.contains(m.id.substring(0,m.id.indexOf(':'))))score+=12;
            if(localMaterials.contains(t.material))score+=3;
            if(brief.contains(t.material))score+=18;
            if(brief.contains(t.use))score+=14;
            if(brief.contains(t.tone))score+=9;
            if(light && Set.of("浅棕","白","黄").contains(t.tone))score+=4;
            if(dark && Set.of("深棕","黑","灰").contains(t.tone))score+=4;
            if(stage<2 && Set.of("墙体","梁柱","地板").contains(t.use))score+=2;
            if(stage>=2 && Set.of("窗户","座椅","桌台","围栏").contains(t.use))score+=2;
            ranked.computeIfAbsent(score,k->new ArrayList<>()).add(m);
        }
        var out=new LinkedHashSet<Item>();
        var groups=new HashSet<String>();
        ranked.values().stream().flatMap(List::stream).limit(12).forEach(out::add);
        for(var list:ranked.values())for(var m:list)
            if(groups.add(m.tags.use+":"+m.id.split(":")[0]))out.add(m);
        for(var list:ranked.values())out.addAll(list);
        return out.stream().limit(56).toList();
    }
}

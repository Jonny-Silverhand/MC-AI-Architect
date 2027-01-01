package village;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Pure data. The on-disk format has no command, script, path, selector or NBT fields. */
final class Plan {
    static final int MAX_BLOCKS = 32768, MAX_STEPS = 8192, MAX_BATCH = 512;
    private static final Pattern STATE = Pattern.compile(
        "minecraft:([a-z_]+)(?:\\[[a-z_]+=[a-z0-9_]+(?:,[a-z_]+=[a-z0-9_]+)*\\])?");
    private static final Pattern MATERIAL = Pattern.compile(
        "(?:(?:dark_oak|oak|birch|cherry|spruce|mangrove|jungle|acacia|warped|crimson)_" +
        "(?:planks|stairs|slab|fence|fence_gate|trapdoor|button|log|wood|leaves)|" +
        "stripped_(?:oak|birch|dark_oak|spruce|cherry|mangrove|jungle|acacia)_(?:log|wood)|" +
        "(?:stone|smooth_stone|cobblestone|mossy_cobblestone|stone_brick|mossy_stone_brick|sandstone|" +
        "smooth_sandstone|red_sandstone|brick|mud_brick|packed_mud|polished_andesite|andesite|granite|" +
        "diorite|polished_granite|polished_diorite|calcite|tuff|cobbled_deepslate|deepslate_tile|" +
        "deepslate_brick|polished_deepslate|blackstone|quartz|smooth_quartz|prismarine|dark_prismarine|" +
        "cut_copper|waxed_cut_copper|oxidized_cut_copper|waxed_weathered_cut_copper)(?:_stairs|_slab|_wall|s)?|" +
        "(?:(?:white|light_gray|gray|black|brown|red|orange|yellow|lime|green|cyan|light_blue|blue|" +
        "purple|magenta|pink)_)?(?:concrete|terracotta|wool|carpet|stained_glass|stained_glass_pane)|" +
        "lantern|soul_lantern|chain|iron_bars|glass|glass_pane|bookshelf|crafting_table|hay_block|" +
        "glowstone|sea_lantern|shroomlight|moss_block|moss_carpet|quartz_block|quartz_pillar|" +
        "chiseled_stone_bricks|cracked_stone_bricks|dirt|coarse_dirt|grass_block|rooted_dirt|podzol|" +
        "clay|mud|bricks|flower_pot|dandelion|poppy|cornflower|azure_bluet|oxeye_daisy|allium|blue_orchid)");

    record Site(String id, String dimension, int x, int y, int z, int radius,
                int minY, int maxY, BitSet seen) {
        boolean contains(int px, int py, int pz) {
            int dx = px - x + radius, dz = pz - z + radius, width = radius * 2 + 1;
            return dx >= 0 && dx < width && dz >= 0 && dz < width && py >= minY && py < maxY
                && Math.abs((long)py - y) <= 64 && seen.get(dz * width + dx);
        }
    }
    record Cell(int x, int y, int z) {}
    record Step(int x, int y, int z, int x2, int y2, int z2, String block) {
        int volume() { return (x2-x+1)*(y2-y+1)*(z2-z+1); }
        String pos() { return x+" "+y+" "+z; }
        String command() {
            return (volume() == 1 ? "setblock " + pos() : "fill " + pos()+" "+x2+" "+y2+" "+z2)
                + " " + block + " keep";
        }
    }

    final List<Step> steps;
    final int blocks;
    private Plan(List<Step> steps, int blocks) {
        this.steps = List.copyOf(steps);
        this.blocks = blocks;
    }
    static Plan load(Path file, Site site) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > 2_000_000)
            throw new IOException("缺少 plan.json 或文件超过 2 MB");
        return parse(Files.readString(file), site);
    }
    private static int number(JsonElement e) {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()
            || !e.getAsString().matches("-?[0-9]{1,8}")) throw new IllegalArgumentException("坐标须为整数");
        return e.getAsInt();
    }
    static Plan parse(String text, Site site) {
        return parse(text,site,Materials.EMPTY);
    }
    static Plan parse(String text, Site site, Materials materials) {
        JsonObject data = JsonParser.parseString(text).getAsJsonObject();
        if (!data.keySet().equals(Set.of("version","scan","dimension","steps"))
            || number(data.get("version")) != 1 || !site.id.equals(data.get("scan").getAsString())
            || !site.dimension.equals(data.get("dimension").getAsString()))
            throw new IllegalArgumentException("蓝图版本、扫描编号或维度不符，请按本次扫描重新生成");
        JsonArray list = data.getAsJsonArray("steps");
        if (list.size() < 1 || list.size() > MAX_STEPS) throw new IllegalArgumentException("批次数超限或蓝图为空");
        var cells = new HashSet<Cell>();
        var steps = new ArrayList<Step>();
        for (JsonElement item : list) {
            JsonArray a = item.getAsJsonArray();
            if (a.size() != 7) throw new IllegalArgumentException("每批需要两端坐标和方块");
            String block = a.get(6).getAsString();
            var m = STATE.matcher(block);
            boolean vanilla=m.matches() && MATERIAL.matcher(m.group(1)).matches();
            if (block.length() > 140 || (!vanilla && !materials.allows(block))
                || block.contains("waterlogged=true") || block.contains("powered=true"))
                throw new IllegalArgumentException("方块或属性不在许可列表，第 " + (steps.size()+1) + " 批");
            var s = new Step(number(a.get(0)),number(a.get(1)),number(a.get(2)),
                number(a.get(3)),number(a.get(4)),number(a.get(5)),block);
            if (!site.contains(s.x,s.y,s.z) || !site.contains(s.x2,s.y2,s.z2)
                || s.x2 < s.x || s.y2 < s.y || s.z2 < s.z || s.volume() > MAX_BATCH
                || cells.size()+s.volume() > MAX_BLOCKS)
                throw new IllegalArgumentException("范围错误或超过方块上限，起点 " + s.pos());
            for (int x=s.x; x<=s.x2; x++) for (int z=s.z; z<=s.z2; z++) {
                if (!site.contains(x,s.y,z)) throw new IllegalArgumentException("包含未勘察列 " + x+" "+z);
                for (int y=s.y; y<=s.y2; y++) if (!cells.add(new Cell(x,y,z)))
                    throw new IllegalArgumentException("蓝图坐标重复 " + x+" "+y+" "+z);
            }
            steps.add(s);
        }
        return new Plan(steps, cells.size());
    }
}

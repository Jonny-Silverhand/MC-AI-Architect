package village;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

final class Survey {
    private final ClientLevel world;
    private final Plan.Site site;
    private final int[][] columns;
    private int index;
    private final Map<String,Integer> palette = new LinkedHashMap<>();

    Survey(ClientLevel world, BlockPos origin, int radius) {
        this.world = world;
        this.site = new Plan.Site(UUID.randomUUID().toString(),world.m_46472_().m_135782_().toString(),
            origin.m_123341_(),origin.m_123342_(),origin.m_123343_(),radius,
            world.m_141937_(),world.m_151558_(),new BitSet());
        this.columns = new int[(2*radius+1)*(2*radius+1)][];
    }

    static LevelChunk loaded(ClientLevel world, int x, int z) {
        // ClientChunkCache.getChunk(..., FULL, false) never substitutes the empty fallback chunk.
        return world.m_7726_().m_7587_(x >> 4,z >> 4,ChunkStatus.f_62326_,false);
    }

    static String id(BlockState state) {
        return BuiltInRegistries.f_256975_.m_7981_(state.m_60734_()).toString();
    }
    private int material(LevelChunk chunk, int x, int y, int z) {
        if (y < site.minY() || y >= site.maxY()) return -1;
        String block = id(chunk.m_8055_(new BlockPos(x,y,z)));
        return palette.computeIfAbsent(block, k -> palette.size());
    }
    boolean tick() {
        int w = site.radius()*2+1;
        for (int n=0; n<512 && index<columns.length; n++,index++) {
            int x = site.x() + index%w - site.radius();
            int z = site.z() + index/w - site.radius();
            LevelChunk chunk = loaded(world,x,z);
            if (chunk == null || !world.m_6857_().m_61937_(new BlockPos(x,site.y(),z))) continue;
            int top = chunk.m_5885_(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
            int solid = chunk.m_5885_(Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
            if (top < site.minY() || solid < site.minY() || top < solid) continue;
            columns[index] = new int[]{top,material(chunk,x,top,z),solid,
                material(chunk,x,solid,z),material(chunk,x,solid-1,z)};
            site.seen().set(index);
        }
        return index == columns.length;
    }

    Terrain terrain() { return new Terrain(site,columns,palette.keySet().toArray(String[]::new)); }
    int percent() { return index*100/columns.length; }
    Plan.Site save(Path dir, String access) throws IOException {
        if (site.seen().isEmpty()) throw new IOException("没有可用地表，等待区块加载后重试");
        var data = new LinkedHashMap<String,Object>();
        data.put("version",1);
        data.put("scan",site.id());
        data.put("dimension",site.dimension());
        data.put("center",List.of(site.x(),site.y(),site.z()));
        data.put("radius",site.radius());
        data.put("height",List.of(site.minY(),site.maxY()));
        data.put("access",access);
        data.put("palette",palette.keySet());
        data.put("columns",columns);
        SurveyCache.atomic(dir.resolve("scan.json"),new Gson().toJson(data));
        return site;
    }
}

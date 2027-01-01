package village;

import java.util.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

final class ClientPort implements LiveProject.Port {
    private final ClientLevel world;
    private final ClientPacketListener link;
    private final Materials library;
    @Override public Materials materials(){return library;}
    private final Map<String,BlockStateParser.BlockResult> parsed = new HashMap<>();
    private final Map<BlockState,String> names = new IdentityHashMap<>();
    private net.minecraft.world.level.chunk.LevelChunk column;
    @Override public Field.Surface surface(int x,int z) {
        column=Survey.loaded(world,x,z);
        if(column==null)return null;
        int h=column.m_5885_(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,x&15,z&15);
        if(h<world.m_141937_())return null;
        return new Field.Surface(h,Survey.id(column.m_8055_(new BlockPos(x,h,z))));
    }
    @Override public String block(int x,int y,int z) {
        var s=column.m_8055_(new BlockPos(x,y,z));
        if(s.m_60795_())return null;
        return names.computeIfAbsent(s,BlockStateParser::m_116769_);
    }

    ClientPort(ClientLevel world, ClientPacketListener link,Materials library) {
        this.world = world;
        this.link = link;
        this.library=library;
    }

    private boolean creative() {
        var mode = Minecraft.m_91087_().f_91072_;
        return mode != null && mode.m_105295_() == GameType.CREATIVE;
    }
    private boolean visible(String command) {
        return link.m_105146_().getRoot().getChild(command) != null;
    }
    String access() {
        return "创造 " + (creative()?"是":"否") + " · setblock " + (visible("setblock")?"可见":"不可见")
            + " · fill " + (visible("fill")?"可见":"不可见");
    }
    public void requireAccess(Plan plan) {
        if (!creative()) throw new IllegalStateException("请先切换至创造模式");
        for (var step : plan.steps) {
            String verb = step.volume()==1 ? "setblock" : "fill";
            if (!visible(verb)) throw new IllegalStateException("指令树缺少 /"+verb+"，请确认权限");
        }
    }
    private BlockStateParser.BlockResult parse(String name) {
        try {
            var result = BlockStateParser.m_245437_(BuiltInRegistries.f_256975_.m_255303_(),name,false);
            if (result.f_234748_().m_155947_() || result.f_234748_().m_60795_())
                throw new IllegalArgumentException("不支持空气或方块实体 " + name);
            if(!name.startsWith("minecraft:") && (!library.allows(name) ||
                !MaterialScanner.usable(result.f_234748_()) ||
                !result.f_234748_().m_60734_().m_245993_(world.m_246046_())))
                throw new IllegalArgumentException("模组材料不可用 "+name);
            return result;
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("客户端不认识该方块或属性 " + name);
        }
    }

    private static boolean matches(BlockState actual, BlockStateParser.BlockResult expected) {
        // Ignore connection properties (fences, stairs, etc.) unless explicitly specified.
        return actual.m_60734_() == expected.f_234748_().m_60734_()
            && actual.m_61148_().entrySet().containsAll(expected.f_234749_().entrySet());
    }

    @Override public int missing(Plan.Step s) {
        var target = parsed.computeIfAbsent(s.block(),this::parse);
        int missing = 0;
        for (int x=s.x(); x<=s.x2(); x++) for (int z=s.z(); z<=s.z2(); z++) {
            var chunk = Survey.loaded(world,x,z);
            if (chunk == null) throw new IllegalStateException("区块未加载 " + x + " " + z);
            for (int y=s.y(); y<=s.y2(); y++) {
                var pos = new BlockPos(x,y,z);
                if (!world.m_46739_(pos) || !world.m_6857_().m_61937_(pos))
                    throw new IllegalStateException("超出世界边界 " + pos);
                var actual = chunk.m_8055_(pos);
                if (matches(actual,target)) continue;
                if (!actual.m_60795_()) throw new IllegalStateException("冲突 " + x+" "+y+" "+z+" 已有 "+Survey.id(actual));
                missing++;
            }
        }
        if (missing > 0) {
            var box = new AABB(s.x(),s.y(),s.z(),s.x2()+1,s.y2()+1,s.z2()+1);
            if (!world.m_45933_((Entity)null,box).isEmpty())
                throw new IllegalStateException("玩家或实体挡住了施工区域，批次起点 " + s.pos());
        }
        return missing;
    }

    @Override public void beforeSend(Plan.Step s) {
        if(s.block().startsWith("minecraft:"))return;
        var state=parsed.computeIfAbsent(s.block(),this::parse).f_234748_();
        var use=library.items.get(Survey.id(state)).tags().use();
        for(int x=s.x();x<=s.x2();x++)for(int z=s.z();z<=s.z2();z++)for(int y=s.y();y<=s.y2();y++){
            var pos=new BlockPos(x,y,z);
            if(!state.m_60710_(world,pos) || ((use.equals("座椅")||use.equals("桌台")||s.block().endsWith("_rug"))
                && world.m_8055_(new BlockPos(x,y-1,z)).m_60795_()))
                throw new IllegalStateException("冲突，材料需要支撑或放置条件不符 "+s.block());
        }
    }
    @Override public void send(String command) {
        var mc = Minecraft.m_91087_();
        if (mc.f_91073_ != world || mc.m_91403_() != link || !link.m_6198_()
            || mc.f_91074_ == null || !mc.f_91074_.m_6084_() || !creative()
            || !visible(command.substring(0,command.indexOf(' '))))
            throw new IllegalStateException("连接或权限有变化，已停止");
        link.m_246623_(command); // ClientPacketListener.sendCommand, no leading slash
    }
}

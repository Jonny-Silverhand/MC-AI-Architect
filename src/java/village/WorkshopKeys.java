package village;

import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=Workshop.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class WorkshopKeys {
    private static KeyMapping open;
    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        open=new KeyMapping("key.mcai_village.open",297,"key.categories.mcai_village"); // GLFW_KEY_F8
        event.register(open);
    }
    static boolean consume() { return open!=null && open.m_90859_(); }
}

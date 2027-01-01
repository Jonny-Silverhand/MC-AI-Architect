package village;

import java.util.*;
import java.util.regex.Pattern;

/** Direct instructions to the active building project. No public chat. */
final class Desk {
    record Message(String author,String text) {}
    static final List<Message> lines=new ArrayList<>();
    static Terrain terrain;
    static Field.Lot lot;
    static String input="",brief="";
    static int revision;
    static boolean ai;

    static void reset() {
        lines.clear();
        input="";brief="";ai=false;
        newSurvey(null);
        note("勘察后点两个对角框选工地。地图和选区自动保存。“调整选框”保留地图，“重选”清空本维度的勘察。");
    }
    static void add(String author, String text) {
        if(lines.size()>=80)lines.remove(0);
        lines.add(new Message(author,text));
        revision++;
    }
    static void note(String text) {add("工坊",text);}
    static void newSurvey(Terrain map) {terrain=map;lot=null;}
    static void clearSelection() {
        if(ClientCommands.busy())return;
        ClientCommands.invalidate();
        lot=null;
        if(terrain!=null)terrain.selected=-1;
    }
    static void choose(int i) {
        if(terrain==null || i<0 || i>=terrain.columns.length || terrain.columns[i]==null || ClientCommands.busy())return;
        if(lot!=null){note("当前金框已选好。要换范围，请点击“调整选框”，地图会保留。");return;}
        if(terrain.selected<0) {
            terrain.selected=i;
            ClientCommands.rememberSurvey();
            note("第一角 "+terrain.point(i)+"。再点对角，单边 3 到 49 格。");
            return;
        }
        try {
            lot=Field.Lot.select(terrain,terrain.selected,i);
            ClientCommands.rememberSurvey();
            note("拟建区域 "+lot.width()+" × "+lot.depth()+" 格。"+lot.bounds()+"。金框外仅供观察。");
        }catch(IllegalArgumentException ex){note(ex.getMessage());}
    }
    static void near() {
        if(terrain==null||ClientCommands.busy())return;
        int r=Math.min(terrain.site.radius(),12);
        int x=terrain.site.x(),z=terrain.site.z();
        int a=terrain.index(x-r,z-r),b=terrain.index(x+r,z+r);
        try {
            var center=Field.Lot.select(terrain,a,b);
            ClientCommands.invalidate();
            terrain.selected=a;
            lot=center;
            ClientCommands.rememberSurvey();
            note("已选中心区。"+lot.bounds());
        }catch(IllegalArgumentException ex){note(ex.getMessage());}
    }
    static boolean auto(){return ClientCommands.active()?ClientCommands.live.automatic():ai;}
    static void toggle() {
        if(ClientCommands.active())ClientCommands.live.control(auto()?"take":"auto");
        else {
            ai=!ai;
            note(ai?"自动设计已选。确认工地后才会向 Codex 发送要求和相对地形。":
                "桌面模式已选。确认后回到当前聊天告诉我施工要求。");
        }
    }
    private static final Pattern SCAN=Pattern.compile("(?:请|帮我|请帮我)?(?:扫描|勘察|勘测)(?:一下|周围|附近|地形)?(?:半径)?([0-9]{1,3})?格?");
    static String intent(String raw) {
        String s=raw.replaceAll("[\\s，。！？!?]","");
        var scan=SCAN.matcher(s);
        if(scan.matches())return "scan:"+(scan.group(1)==null?"48":scan.group(1));
        return switch(s) {
            case "状态","进度","查看进度","任务状态","查看状态","现在进度如何" -> "status";
            case "检查","权限","检查权限","查看权限","测试权限" -> "check";
            case "停止","停止施工","停工","停下","取消","取消任务","结束","停","别建了" -> "stop";
            case "暂停","先等等","等一下","等一等","暂停施工" -> "pause";
            case "继续","恢复","继续施工" -> "resume";
            case "开工","开始","建造","开始施工","确认施工","确认" -> "confirm";
            case "帮助","怎么用" -> "help";
            default -> "ask";
        };
    }
    static void submit(String raw) {
        String text=raw.strip();
        if(text.isBlank())return;
        add("我",text);
        if(text.equals("材料库") || text.equals("材料") || text.startsWith("材料 ")){
            ClientCommands.browse(text.startsWith("材料 ")?text.substring(3):"");
            return;
        }
        String action=intent(text);
        if(action.startsWith("scan:")) {
            int r=Integer.parseInt(action.substring(5));
            if(r<8 || r>96)note("扫描半径可选 8 到 96 格。");
            else ClientCommands.act("scan",r);
            return;
        }
        switch(action) {
            case "stop","check","status" -> ClientCommands.act(action,0);
            case "pause","resume" -> {if(ClientCommands.active())ClientCommands.live.control(action);}
            case "confirm" -> note("请点击“启用工地”核对边界。");
            case "help" -> note("勘察、点两角、说要求、启用工地。施工中发送新要求会中断原步骤，保留已建部分。");
            default -> {
                if(ClientCommands.active())ClientCommands.live.steer(text);
                else {
                    brief=text;
                    note("已记下本次要求。再次输入可替换。确认后 "+(ai?"Codex 自动分段建造。":"由桌面聊天接手。"));
                }
            }
        }
    }
}

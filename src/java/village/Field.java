package village;

import com.google.gson.Gson;
import java.util.*;

/** Fixed permit and a fresh, relative-coordinate observation for each design turn. */
final class Field {
    static final int EDGE=6;
    record Lot(Plan.Site site,int x,int y,int z,int width,int depth,int bottom,int top) {
        static Lot select(Terrain t,int a,int b) {
            return restore(t,a,b,null);
        }
        static Lot restore(Terrain t,int a,int b,Integer originalY) {
            if(t==null || a<0 || b<0 || a>=t.columns.length || b>=t.columns.length)
                throw new IllegalArgumentException("请先勘察，在地图上点施工范围的两个对角。");
            int x=Math.min(t.x(a),t.x(b)),z=Math.min(t.z(a),t.z(b));
            int w=Math.abs(t.x(a)-t.x(b))+1,d=Math.abs(t.z(a)-t.z(b))+1;
            if(w>49 || d>49 || w<3 || d<3)throw new IllegalArgumentException("每边可选 3 至 49 格，请重新框选。");
            int[] heights=new int[w*d];
            for(int i=0;i<heights.length;i++) {
                int[] c=t.columns[t.index(x+i%w,z+i/w)];
                if(c==null)throw new IllegalArgumentException("选区含未加载地形，请靠近重扫。");
                heights[i]=c[2];
            }
            var site=t.site;
            if(originalY==null)Arrays.sort(heights);
            int y=originalY==null?heights[heights.length/2]+1:originalY;
            if(y<site.minY() || y>=site.maxY())throw new IllegalArgumentException("工地高度越界。");
            int low=Math.max(site.minY(),Math.max(site.y()-64,y-10));
            int high=Math.min(site.maxY()-1,Math.min(site.y()+64,y+30));
            if(low>y || high-y<3)throw new IllegalArgumentException("请靠近地面重新勘察。");
            return new Lot(site,x,y,z,w,d,low-y,high-y);
        }
        boolean inside(int a,int h,int b) {
            return a>=0 && a<width && b>=0 && b<depth && h>=bottom && h<=top;
        }
        String bounds() {return "X "+x+"…"+(x+width-1)+"  Y "+(y+bottom)+"…"+(y+top)+"  Z "+z+"…"+(z+depth-1);}
    }
    interface Reader {
        // Return null for a missing column, and for an air cell.
        Surface surface(int worldX,int worldZ);
        String block(int worldX,int worldY,int worldZ);
    }
    record Surface(int height,String name) {}
    final Lot lot;
    final int stride;
    final Surface[] surface;
    private final String[] cells;
    private int next;
    Field(Lot lot) {
        this.lot=lot;
        stride=lot.width+2*EDGE;
        surface=new Surface[stride*(lot.depth+2*EDGE)];
        cells=new String[lot.width*lot.depth*(lot.top-lot.bottom+1)];
    }
    boolean sample(Reader reader,int limit) {
        for(int count=0;count<limit && next<surface.length;count++,next++) {
            int x=next%stride-EDGE,z=next/stride-EDGE;
            Surface s=reader.surface(lot.x+x,lot.z+z);
            surface[next]=s;
            if(x<0||z<0||x>=lot.width||z>=lot.depth)continue;
            if(s==null)throw new IllegalStateException("工地有未加载区块，请回到工地后继续。");
            for(int y=lot.bottom;y<=lot.top;y++) {
                if(lot.y+y>s.height)break;
                cells[index(x,y,z)]=reader.block(lot.x+x,lot.y+y,lot.z+z);
            }
        }
        return next==surface.length;
    }
    int index(int x,int h,int z) {return ((h-lot.bottom)*lot.depth+z)*lot.width+x;}
    String block(int x,int h,int z) {
        if(!lot.inside(x,h,z))throw new IllegalArgumentException("超出施工边界 "+x+" "+h+" "+z);
        return cells[index(x,h,z)];
    }
    Surface at(int x,int z) {return surface[(z+EDGE)*stride+x+EDGE];}
    int difference(Field old) {
        if(old==null)return 0;
        int diff=0;
        for(int i=0;i<cells.length;i++) if(!Objects.equals(old.cells[i],cells[i]))diff++;
        return diff;
    }
    void paint(Terrain terrain) {
        for(int i=0;i<surface.length;i++) {
            int x=lot.x+i%stride-EDGE,z=lot.z+i/stride-EDGE;
            int p=terrain.index(x,z);
            if(p>=0 && surface[i]!=null)terrain.update(p,surface[i].height,surface[i].name);
        }
    }
    // Palette + horizontal runs. Coordinates never include the world origin or server details.
    Map<String,Object> describe() {
        var palette=new LinkedHashMap<String,Integer>();
        var rows=new ArrayList<String>();
        Map<String,Integer> vicinity=new HashMap<>();
        for(int z=-EDGE;z<lot.depth+EDGE;z++){
            var line=new StringBuilder();
            for(int x=-EDGE;x<lot.width+EDGE;){
                var s=at(x,z);
                int end=x+1;
                while(end<lot.width+EDGE && Objects.equals(s,at(end,z)))end++;
                if(s!=null) {
                    int id=palette.computeIfAbsent(s.name,k->palette.size());
                    if(x<0||z<0||end>lot.width||z>=lot.depth)vicinity.merge(s.name,end-x,Integer::sum);
                    line.append(x).append(':').append(end-1).append(':').append(s.height-lot.y).append(':').append(id).append(' ');
                }
                x=end;
            }
            rows.add(z+" "+line.toString().trim());
        }
        // Include vertical structure, gaps under canopies and indoor spaces. Omit dense buried material.
        var runs=new ArrayList<String>();
        int truncated=0;
        for(int z=0;z<lot.depth;z++) {
            int[] start=new int[lot.width];
            for(int x=0;x<lot.width;x++) {
                int h=lot.bottom;
                while(h<=lot.top && block(x,h,z)!=null)h++;
                start[x]=Math.max(lot.bottom,h-1);
            }
            for(int y=lot.bottom;y<=lot.top;y++)for(int x=0;x<lot.width;){
                String id=block(x,y,z);
                if(id==null || y<start[x]){x++;continue;}
                int end=x+1;
                while(end<lot.width && y>=start[end] && id.equals(block(end,y,z)))end++;
                if(runs.size()<3000)runs.add(y+" "+z+" "+x+" "+(end-1)+" "+palette.computeIfAbsent(id,k->palette.size()));
                else truncated++;
                x=end;
            }
        }
        var scene=new LinkedHashMap<String,Object>();
        scene.put("limits",List.of(lot.width-1,lot.depth-1,lot.bottom,lot.top));
        scene.put("palette",palette.keySet());
        scene.put("surface",rows);
        scene.put("layers",runs);
        scene.put("omittedRuns",truncated);
        scene.put("neighbors",vicinity.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed())
            .limit(10).map(e->e.getKey()+" × "+e.getValue()).toList());
        return scene;
    }

    // Only one construction increment. Support posts follow the actual terrain rather than a guessed floor.
    Plan stage(List<String> lines) {
        return stage(lines,Materials.EMPTY);
    }
    Plan stage(List<String> lines,Materials materials) {
        if(lines.isEmpty() || lines.size()>40)throw new IllegalArgumentException("每段需要 1 到 40 项放置操作。");
        List<List<Object>> rows=new ArrayList<>();
        for(String line:lines) {
            String[] words=line.strip().split("\\s+");
            boolean post=words.length==5 && words[0].equals("post");
            if(!post && words.length!=7)throw new IllegalArgumentException("放置参数格式错误");
            int[] v=new int[6];
            for(int j=0;j<(post?3:6);j++) {
                String value=words[j+(post?1:0)];
                if(!value.matches("-?[0-9]{1,2}"))throw new IllegalArgumentException("仅接受整数相对坐标。");
                v[j]=Integer.parseInt(value);
            }
            if(!lot.inside(v[0],v[1],v[2]))throw new IllegalArgumentException("起点超出施工边界。");
            if(post) {
                v[3]=v[0];v[4]=v[1];v[5]=v[2];
                v[1]=at(v[0],v[2]).height-lot.y+1;
            }
            if(!lot.inside(v[3],v[4],v[5]) || !lot.inside(v[0],v[1],v[2]) ||
                v[3]<v[0]||v[4]<v[1]||v[5]<v[2])throw new IllegalArgumentException("终点、支撑或起点超出边界或顺序错误。");
            if((v[3]-v[0]+1)*(v[4]-v[1]+1)*(v[5]-v[2]+1)>512)throw new IllegalArgumentException("单次放置不得超过 512 格。");
            String id=words[words.length-1];
            for(int y=v[1];y<=v[4];y++)for(int z=v[2];z<=v[5];z++)for(int x=v[0];x<=v[3];x++)
                if(block(x,y,z)!=null)throw new IllegalArgumentException("相对位置 "+x+" "+y+" "+z+" 已有 "+block(x,y,z));
            rows.add(List.of(lot.x+v[0],lot.y+v[1],lot.z+v[2],lot.x+v[3],lot.y+v[4],lot.z+v[5],
                id.contains(":")?id:"minecraft:"+id));
        }
        Plan plan=Plan.parse(new Gson().toJson(Map.of("version",1,"scan",lot.site.id(),"dimension",lot.site.dimension(),"steps",rows)),lot.site,materials);
        if(plan.blocks>1024)throw new IllegalArgumentException("本段超过 1024 格。");
        return plan;
    }
}

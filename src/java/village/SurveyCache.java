package village;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static java.nio.file.StandardCopyOption.*;

/** One local survey per save/server and dimension. No commands, permits or model state. */
final class SurveyCache {
    private static final Gson JSON=new Gson();
    private static final int VERSION=2, MAX_BYTES=8*1024*1024;
    private final String key,dimension;
    private final int minY,maxY;
    private final Path dir;
    final Path file;

    record View(Terrain map, Field.Lot lot) {}
    private record Data(int version,String scope,String scan,String dimension,int[] center,
                        int radius,int[] height,String[] palette,int[][] columns,int selected,int[] lot) {}

    static String server(String address) {
        String s=address.strip().toLowerCase(Locale.ROOT);
        if(s.isEmpty())throw new IllegalArgumentException("缺少服务器标识");
        if(s.endsWith(":25565") && (s.indexOf(':')==s.lastIndexOf(':') || s.endsWith("]:25565")))
            s=s.substring(0,s.length()-6);
        return "server:"+s;
    }
    static String save(Path root) {return "save:"+root.toAbsolutePath().normalize();}
    SurveyCache(Path dir,String world,String dimension,int minY,int maxY) {
        this.dir=dir;this.dimension=dimension;this.minY=minY;this.maxY=maxY;
        try {
            var hash=MessageDigest.getInstance("SHA-256");
            key=HexFormat.of().formatHex(hash.digest((world+"\n"+dimension).getBytes(StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
        file=dir.resolve("surveys").resolve(key+".json");
    }
    static void atomic(Path file,String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"survey-",".tmp");
        try {
            Files.writeString(tmp,text);
            Files.move(tmp,file,ATOMIC_MOVE,REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }
    void store(Terrain t,Field.Lot lot) throws IOException {
        var s=t.site;
        require(s.dimension().equals(dimension) && s.minY()==minY && s.maxY()==maxY &&
            (lot==null || lot.site()==s));
        var data=new Data(VERSION,key,s.id(),dimension,new int[]{s.x(),s.y(),s.z()},s.radius(),
            new int[]{minY,maxY},t.palette,t.columns,t.selected,lot==null?null:
            new int[]{lot.x(),lot.y(),lot.z(),lot.width(),lot.depth()});
        String text=JSON.toJson(data);
        require(text.getBytes(StandardCharsets.UTF_8).length<=MAX_BYTES);
        atomic(file,text);
    }
    private static void require(boolean valid) throws IOException {
        if(!valid)throw new IOException("勘察缓存格式或世界不匹配");
    }
    View load() throws IOException {
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return null;
        require(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) && Files.size(file)<=MAX_BYTES);
        try {
            var d=JSON.fromJson(Files.readString(file),Data.class);
            require(d!=null && d.version==VERSION && key.equals(d.scope) && dimension.equals(d.dimension)
                && Arrays.equals(d.height,new int[]{minY,maxY}) && d.radius>=8 && d.radius<=96
                && d.scan!=null && !d.scan.isBlank() && d.scan.length()<=64);
            int w=d.radius*2+1;
            int[] c=d.center;
            require(c.length==3 && Math.abs((long)c[0])<=30000000 && Math.abs((long)c[2])<=30000000
                && c[1]>=minY-2048 && c[1]<=maxY+2048 && d.columns.length==w*w);
            int n=d.palette.length;
            require(n>0 && n<=w*w*3+4096);
            for(String name:d.palette)require(name!=null && !name.isBlank() && name.length()<=512);
            var seen=new BitSet(w*w);
            for(int i=0;i<d.columns.length;i++){
                var row=d.columns[i];
                if(row==null)continue;
                require(row.length==5 && row[0]>=row[2] && row[2]>=minY && row[0]<maxY &&
                    row[1]>=0 && row[1]<n && row[3]>=0 && row[3]<n && row[4]>=-1 && row[4]<n);
                seen.set(i);
            }
            require(!seen.isEmpty() && (d.selected==-1 || (d.selected>=0 && d.selected<w*w && seen.get(d.selected))));
            var site=new Plan.Site(d.scan,dimension,c[0],c[1],c[2],d.radius,minY,maxY,seen);
            var map=new Terrain(site,d.columns,d.palette);
            map.selected=d.selected;
            Field.Lot lot=null;
            if(d.lot!=null){
                int[] a=d.lot;
                require(a.length==5 && a[3]>=3 && a[3]<=49 && a[4]>=3 && a[4]<=49 &&
                    Math.abs((long)a[0]-c[0])<=d.radius && Math.abs((long)a[2]-c[2])<=d.radius);
                int first=map.index(a[0],a[2]), last=map.index(a[0]+a[3]-1,a[2]+a[4]-1);
                require(first>=0 && last>=0 && map.selected>=0 &&
                    (map.x(map.selected)==a[0] || map.x(map.selected)==a[0]+a[3]-1) &&
                    (map.z(map.selected)==a[2] || map.z(map.selected)==a[2]+a[4]-1));
                // A new roof must not shift the previously chosen build height on reconnect.
                lot=Field.Lot.restore(map,first,last,a[1]);
            }
            return new View(map,lot);
        } catch(RuntimeException e){throw new IOException("无法读取勘察缓存",e);}
    }

    /** Only called from the player's reset button. Never delete another world's legacy export. */
    void clear(Terrain map) throws IOException {
        if(map!=null){
            Path legacy=dir.resolve("scan.json");
            if(Files.isRegularFile(legacy,LinkOption.NOFOLLOW_LINKS) && Files.size(legacy)<=MAX_BYTES){
                String id=null;
                try {id=JsonParser.parseString(Files.readString(legacy)).getAsJsonObject().get("scan").getAsString();}
                catch(RuntimeException ignored){} // An unrelated export isn't ours to clear.
                if(map.site.id().equals(id))Files.deleteIfExists(legacy);
            }
        }
        Files.deleteIfExists(file);
    }
}

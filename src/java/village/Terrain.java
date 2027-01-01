package village;

import java.util.*;


/** Row-major view of a world-specific survey. */
final class Terrain {
    final Plan.Site site;
    final int width;
    final int[][] columns;
    String[] palette;
    final int[] colors;
    int selected = -1;
    boolean dirty;
    Terrain(Plan.Site site, int[][] columns, String[] palette) {
        this.site = site;
        this.columns = columns;
        this.palette = palette;
        width = 2*site.radius()+1;
        colors = new int[columns.length];
        for (int i=0;i<columns.length;i++) shade(i);
    }
    private void shade(int i) {
        var c=columns[i];
        if (c==null) { colors[i]=0xff293938; return; }
        var name=palette[c[1]];
        int color = name.contains("water") || name.contains("kelp") ? 0x44899c :
            name.contains("leaves") || name.contains("log") ? 0x32654f :
            name.contains("grass") || name.contains("fern") || name.contains("dirt") ? 0x8eab68 :
            name.contains("sand") ? 0xd1b874 : name.contains("snow") ? 0xd5e2e1 : 0xab9483;
        int shade=i>=width && columns[i-width]!=null ?
                12*Integer.signum(c[0]-columns[i-width][0]) : 0;
        colors[i]=0xff000000 | (color+shade*0x010101);
    }
    int index(int x, int z) {
        int u=x-site.x()+site.radius(), v=z-site.z()+site.radius();
        return u>=0 && u<width && v>=0 && v<width ? v*width+u : -1;
    }
    void update(int i,int height,String name) {
        String material=name.split("\\[",2)[0];
        if(columns[i]!=null && height==columns[i][0] && material.equals(palette[columns[i][1]]))return;
        int p=Arrays.asList(palette).indexOf(material);
        if(p<0){p=palette.length;palette=Arrays.copyOf(palette,p+1);palette[p]=material;}
        columns[i]=new int[]{height,p,height,p,-1};
        site.seen().set(i);
        shade(i);
        if(i+width<columns.length)shade(i+width);
        dirty=true;
    }
    int x(int i) {return site.x()-site.radius()+i%width;}
    int z(int i) {return site.z()-site.radius()+i/width;}
    String point(int i) {
        return i<0 ? "点击地图选址" : columns[i]==null ? "此处没有数据" :
            x(i)+" / "+columns[i][0]+" / "+z(i);
    }
}

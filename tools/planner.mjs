import { existsSync, readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { resolve, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { pathToFileURL } from 'node:url';

const settings = fileURLToPath(new URL('../local/game.txt',import.meta.url));
const game = existsSync(settings) ? readFileSync(settings,'utf8').trim() : join(process.env.APPDATA ?? '.', '.minecraft');
export const pack = join(game,'versions','FarmingTales_ForgeⅡ v1.5.2','mcai');
export const root = fileURLToPath(new URL('../', import.meta.url));
const key = (x,y,z) => [x,y,z].join(',');
function ensure(ok, message) { if (!ok) throw new Error(message); }
const integer = Number.isSafeInteger;

export class Plot {
  constructor(scan) {
    const {center, radius, columns, palette, scan:id, dimension, height} = scan;
    const width = 2*radius+1;
    ensure(scan.version===1 && integer(radius) && radius>=8 && radius<=96 &&
      center.length===3 && center.every(integer) && columns.length===width*width &&
      Array.isArray(palette) && palette.every(k=>typeof k==='string') &&
      typeof id==='string' && typeof dimension==='string' && height.length===2 && height.every(integer), '无效的勘察文件');
    for (const c of columns) {
      if (c===null) continue;
      ensure(c.length===5 && c.every(integer) && c[0]>=c[2] && c[2]>=height[0] && c[0]<height[1] &&
        palette[c[1]] && palette[c[3]] && (c[4]===-1 || palette[c[4]]), '勘察列数据不完整');
    }
    this.scan=scan;
    this.width=width;
    this.cells=new Map();
    this.minX=center[0]-radius;
    this.minZ=center[2]-radius;
  }
  at(x,z) {
    const i=x-this.minX, j=z-this.minZ;
    if(i<0||j<0||i>=this.width||j>=this.width) return null;
    const c=this.scan.columns[j*this.width+i], p=this.scan.palette;
    return c && {top:c[0], surface:p[c[1]], y:c[2], ground:p[c[3]], below:p[c[4]]};
  }
  block(x,y,z,block) {
    ensure([x,y,z].every(integer),'坐标必须是整数');
    const c=this.at(x,z), pos=key(x,y,z);
    ensure(c,'未勘察位置 '+pos);
    ensure(y>c.top && y>=this.scan.height[0] && y<this.scan.height[1] &&
      Math.abs(y-this.scan.center[1])<=64,'地表冲突或超出高度限制 '+pos);
    ensure(!this.cells.has(pos),'重复坐标 '+pos);
    ensure(/^(?:minecraft:)?[a-z_]+(?:\[[a-z_]+=[a-z_0-9]+(?:,[a-z_]+=[a-z_0-9]+)*\])?$/.test(block),
      '无效的方块格式 '+block);
    ensure(this.cells.size<32768,'单张蓝图超过 32768 格，请分区');
    this.cells.set(pos,{x,y,z,block:block.startsWith('minecraft:')?block:'minecraft:'+block});
  }
  box(x,y,z,x2,y2,z2,block) {
    ensure([x,y,z,x2,y2,z2].every(integer) && x2>=x && y2>=y && z2>=z, '无效范围');
    for(let j=y;j<=y2;j++)for(let k=z;k<=z2;k++)for(let i=x;i<=x2;i++)this.block(i,j,k,block);
  }
  compile() {
    // Merge identical, disjoint rectangles per layer. Keep bottom-up placement order.
    const todo=new Map(this.cells), steps=[];
    for (const {x,y,z,block} of [...todo.values()].sort((a,b)=>a.y-b.y||a.z-b.z||a.x-b.x)) {
      if(!todo.has(key(x,y,z)))continue;
      const same=(i,k)=>todo.get(key(i,y,k))?.block===block;
      let end=x, back=z;
      while(same(end+1,z)) end++;
      rows: while((end-x+1)*(back-z+2)<=512) {
        for(let i=x;i<=end;i++) if(!same(i,back+1)) break rows;
        back++;
      }
      for(let k=z;k<=back;k++)for(let i=x;i<=end;i++)todo.delete(key(i,y,k));
      steps.push([x,y,z,end,y,back,block]);
    }
    ensure(steps.length>0 && steps.length<=8192 && !todo.size,'蓝图为空或超过批次上限');
    return {version:1,scan:this.scan.scan,dimension:this.scan.dimension,steps};
  }
}

function tint(name,y,ref) {
  if(/water|ice|kelp|seagrass/.test(name)) return '#5599ae';
  if(/lava|magma/.test(name)) return '#dc633c';
  if(/leaves|log|stem/.test(name)) return '#285d48';
  if(/sand|gravel/.test(name)) return '#dfc689';
  if(!/grass|dirt|fern|flower|poppy|moss|stone$|granite|andesite|diorite/.test(name)) return '#8d7969';
  const a=Math.max(0,Math.min(1,(y-ref+9)/19));
  return 'rgb('+[88+130*a,131+80*a,93+50*a].map(Math.round).join(',')+')';
}

export function mapSvg(plot) {
  const w=plot.width, size=640/w, [cx,cy,cz]=plot.scan.center;
  const projected=new Set([...plot.cells.values()].map(c=>key(c.x,0,c.z)));
  const top=plot.scan.columns.filter(Boolean).map(c=>c[0]);
  ensure(top.length,'没有地形数据');
  const ref=plot.at(cx,cz)?.y??cy;
  let svg=`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 780" width="1000" height="780">
  <rect width="100%" height="100%" fill="#faf7ed"/>
  <g font-family="Microsoft YaHei, sans-serif" fill="#17382f">
  <text x="36" y="58" font-size="29" font-weight="bold">村落工坊　/　地形勘察</text>
  <text x="674" text-anchor="end" y="57" font-size="16">北 ↑　　东 →</text>
  <g transform="translate(36 88) scale(${size})" shape-rendering="crispEdges">
  <rect width="${w}" height="${w}" fill="#d7d9d2"/>`;
  for(let z=0;z<w;z++)for(let x=0;x<w;x++){
    const gx=plot.minX+x,gz=plot.minZ+z,c=plot.at(gx,gz);
    if(!c)continue;
    const fill=projected.has(key(gx,0,gz))?'#b34726':tint(c.surface,c.top,ref);
    const label=c.surface.replace(/[^a-z0-9_:\-./]/gi,'');
    svg+=`<rect x="${x}" y="${z}" width="1" height="1" fill="${fill}"><title>${gx}, ${c.top}, ${gz} · ${label}</title></rect>`;
  }
  for(let n=0;n<w;n++){
    if((plot.minX+n)%16===0)svg+=`<path d="M${n} 0v${w}" stroke="#163c38" opacity=".27" stroke-width="${1/size}"/>`;
    if((plot.minZ+n)%16===0)svg+=`<path d="M0 ${n}h${w}" stroke="#163c38" opacity=".27" stroke-width="${1/size}"/>`;
  }
  svg+=`</g><circle cx="356" cy="408" r="6" fill="#1e453c" stroke="white" stroke-width="2"/>
  <g transform="translate(714 106)">
  <text y="10" font-size="22" font-weight="bold">${plot.scan.scan==='DEMO'?'模拟地形 · 离线测试':'本地勘察记录'}</text>
  <g font-size="17"><text y="58">中心　${cx} / ${cy} / ${cz}</text>
  <text y="94">范围　${w} × ${w} 格</text><text y="130">地表　Y ${Math.min(...top)} 至 ${Math.max(...top)}</text>
  <text y="166">覆盖　${top.length} / ${w*w} 列</text>
  <text y="202">蓝图　${plot.cells.size} 个方块</text></g>
  <path d="M0 239H248" stroke="#cccbbb"/>`;
  for(const [i,[color,name]] of [['#b34726','蓝图占地'],['#5599ae','水域或冰面'],['#285d48','林木'],['#94a96e','草地及岩土'],['#dfc689','沙砾'],['#8d7969','其他地表'],['#d7d9d2','无数据']].entries())
    svg+=`<rect y="${271+i*42}" width="20" height="20" rx="3" fill="${color}"/><text x="34" y="${287+i*42}" font-size="16">${name}</text>`;
  return svg+'<text y="603" font-size="14">网格为区块边界，颜色为估算。</text></g></g></svg>';
}

export function readPlot(path=join(pack,'scan.json')) {
  return new Plot(JSON.parse(readFileSync(path,'utf8')));
}
if (process.argv[1] && import.meta.url===pathToFileURL(resolve(process.argv[1])).href) {
  const plot=readPlot(process.argv[2]);
  const dir=join(root,'local');
  mkdirSync(dir,{recursive:true});
  writeFileSync(join(dir,'terrain.svg'),mapSvg(plot));
  console.log(plot.scan.dimension,plot.scan.center,plot.scan.access,join(dir,'terrain.svg'));
}

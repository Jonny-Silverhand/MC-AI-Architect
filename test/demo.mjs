import assert from 'node:assert/strict';
import { mkdirSync,writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Plot, mapSvg, root } from '../tools/planner.mjs';

const dir=join(root,'build','demo');
mkdirSync(dir,{recursive:true});
const scan={version:1,scan:'DEMO',dimension:'minecraft:overworld',center:[0,65,0],
  radius:24,height:[-64,320],access:'模拟',palette:['grass_block','dirt','water','sand','oak_leaves','oak_log']
    .map(id=>'minecraft:'+id),columns:[]};
for(let z=-24;z<=24;z++)for(let x=-24;x<=24;x++){
  const d=x+13-4*Math.sin(z/7);
  const y=64+Math.max(0,Math.floor((x-16-z*0.4)/3));
  if(x>19&&z>14)scan.columns.push(null);
  else if(Math.abs(d)<3.3)scan.columns.push([63,2,63,2,2]);
  else if(Math.abs(d)<4.5)scan.columns.push([63,3,63,3,1]);
  else if([[15,11],[16,-14],[4,-17],[-19,8],[-4,15],[18,8],[3,17]].some(([a,b])=>(x-a)**2+(z-b)**2<9))
    scan.columns.push([y+5,4,y+5,4,4]);
  else scan.columns.push([y,0,y,0,1]);
}

const p=new Plot(scan);
assert.throws(()=>p.block(1,63,1,'spruce_planks'),/地表冲突/);
assert.throws(()=>p.block(20,65,20,'spruce_planks'),/未勘察/);
assert.throws(()=>p.block(0,65,0,'oak_planks destroy'),/无效/);
// Open market shelter with a stepped roof and a pair of lamps. Never exported to the game.
p.box(3,65,-4,9,65,2,'stone_bricks');
p.box(5,65,3,7,65,3,'stone_brick_stairs[facing=north]');
for(const x of [3,9]) for(const z of [-4,2]) p.box(x,66,z,x,69,z,'stripped_spruce_log[axis=y]');
p.box(3,70,-4,9,70,-4,'dark_oak_log[axis=x]');
p.box(3,70,2,9,70,2,'dark_oak_log[axis=x]');
for(const x of [3,9])p.box(x,70,-3,x,70,1,'dark_oak_log[axis=z]');
for(let h=0;h<4;h++){
  p.box(2+h,71+h,-5,2+h,71+h,3,'spruce_stairs[facing=east]');
  p.box(10-h,71+h,-5,10-h,71+h,3,'spruce_stairs[facing=west]');
}
p.box(6,75,-5,6,75,3,'dark_oak_slab[type=bottom]');
for(const x of [4,8])p.block(x,66,2,'lantern[hanging=false]');
p.box(4,66,-3,8,66,-3,'oak_stairs[facing=north]');
assert.throws(()=>p.block(3,66,2,'oak_planks'),/重复/);
const plan=p.compile();
const replay=new Map();
for (const [x,y,z,x2,y2,z2,id] of plan.steps) {
  assert.ok((x2-x+1)*(y2-y+1)*(z2-z+1)<=512);
  for(let i=x;i<=x2;i++)for(let j=y;j<=y2;j++)for(let k=z;k<=z2;k++){
    const key=[i,j,k].join(',');
    assert.equal(replay.has(key),false);
    replay.set(key,{x:i,y:j,z:k,block:id});
  }
}
assert.deepEqual(replay,p.cells);
writeFileSync(join(dir,'scan.json'),JSON.stringify(scan));
writeFileSync(join(dir,'plan.json'),JSON.stringify(plan));
writeFileSync(join(dir,'terrain.svg'),mapSvg(p));
console.log('PASS: simulated survey + blueprint round trip',p.cells.size,'blocks,',plan.steps.length,'batches');

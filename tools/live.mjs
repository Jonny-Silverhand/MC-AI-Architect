/**
 * Desktop side of the current F8 authorization. No sockets, no server credentials.
 * A reply is bound to the same session AND revision that produced its scene.
 */
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {readFileSync,writeFileSync,linkSync,unlinkSync} from 'node:fs';
import {randomUUID} from 'node:crypto';

const location=fileURLToPath(new URL('../local/live/',import.meta.url));
const read=f=>JSON.parse(readFileSync(f,'utf8').replace(/^\uFEFF/,''));
function assert(ok,why){if(!ok)throw new Error(why);}
export function live(dir,op,arg){
  const state=read(join(dir,'state.json'));
  const active=Date.now()-state.updated<12000 && state.phase!=='CLOSED' && Date.now()<state.expires;
  if(op==='status')return {...state,active};
  assert(active,'没有活动工地，或客户端暂时没有响应。');
  if(op==='materials'){
    const data=read(join(dir,'materials.json'));
    assert(data.session===state.session,'材料库不属于当前工地。');
    return data.items.filter(item=>!arg || JSON.stringify(item).includes(arg));
  }
  const packet={session:state.session,revision:state.revision,op};
  if(op==='scene'){
    const data=read(join(dir,'scene.json'));
    assert(data.session===state.session && data.revision===state.revision,'等待当前轮现场采集完成。');
    return data;
  }
  if(op==='reply'){
    assert(state.phase==='DESKTOP' && state.mode==='desktop','需要先接手并等待现场更新。');
    const data=read(resolve(arg));
    assert(data.session===state.session && data.revision===state.revision,'已过期，重新读取现场再设计。');
    assert(['build','ask','done'].includes(data.action) && typeof data.message==='string' &&
      data.message.length>0 && data.message.length<=1600 && Array.isArray(data.boxes) &&
      data.boxes.length<=40 && (data.action==='build')===(data.boxes.length>0) &&
      data.boxes.every(line=>typeof line==='string' && line.length<=180),'当前施工段格式错误。');
    packet.reply={action:data.action,message:data.message,boxes:data.boxes};
  } else if(op==='steer'){
    assert(arg && arg.length<=512,'请提供简短要求。');packet.text=arg;
  } else {
    assert(['take','observe','pause','resume','stop','auto'].includes(op),'操作无效。');
    if(op==='auto')assert(state.canAuto,'本次仅授权本地桌面接手。');
  }
  const temp=join(dir,randomUUID()+'.part');
  writeFileSync(temp,JSON.stringify(packet),{flag:'wx'});
  try {linkSync(temp,join(dir,'next.json'));} finally {unlinkSync(temp);}
  return {queued:op,revision:state.revision,verification:'等待客户端回读，不代表已经完成。'};
}
if(process.argv[1] && resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try {console.log(JSON.stringify(live(location,process.argv[2]??'status',process.argv[3]),null,2));}
  catch(e) {console.error(e.code==='ENOENT'?'找不到工地状态或指定文件。请确认已在 F8 启用工地。':e.message);process.exitCode=1;}
}

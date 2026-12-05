import fs from 'node:fs';
import {setTimeout as delay} from 'node:timers/promises';
import {pathToFileURL} from 'node:url';
const {calculatePlayingTime}=await import(pathToFileURL('C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker Web/basketball-stats-web/src/utils/playingTime.js'));
const base='https://basketball-tracker-api.onrender.com',id='de48e494-d0cf-412a-ab21-45bfe5922ff8';
const target=new URL('./public-observations.jsonl',import.meta.url);
let previous=null, samples=0, lastPrinted=0;
while(true){
 try {
  const response=await fetch(base+'/games/'+id,{signal:AbortSignal.timeout(15000)});
  if(!response.ok)throw new Error('HTTP '+response.status);
  const detail=await response.json();const g=detail.game;
  const timing=calculatePlayingTime(detail);
  const shotTypes=new Set(['TWO_MADE','TWO_MISS','THREE_MADE','THREE_MISS','FT_MADE','FT_MISS','OPP_TWO_MADE','OPP_TWO_MISS','OPP_THREE_MADE','OPP_THREE_MISS','OPP_FT_MADE','OPP_FT_MISS']);
  const visibleEvents=[...new Map([...detail.events,...detail.shots].map(e=>[String(e.id),e])).values()];
  const record={at:new Date().toISOString(),status:g.status,period:g.current_period,clock:g.clock_sec_remaining,running:g.is_clock_running,anchor:g.clock_anchor_at,score:[g.team_score,g.opponent_score],events:detail.events.length,shots:visibleEvents.filter(e=>shotTypes.has(e.type)).length,onCourt:timing.onCourt,newTypes:previous?visibleEvents.filter(e=>!previous.has(String(e.id))).map(e=>e.type):[]};
  fs.appendFileSync(target,JSON.stringify(record)+'\n');samples++;
  fs.writeFileSync(new URL('./latest-public.json',import.meta.url),JSON.stringify(detail,null,2));
  previous=new Set(visibleEvents.map(e=>String(e.id)));
  if(Date.now()-lastPrinted>25000||g.status==='FINISHED'){console.log(JSON.stringify(record));lastPrinted=Date.now();}
  if(g.status==='FINISHED'){fs.writeFileSync(new URL('./final-cloud.json',import.meta.url),JSON.stringify(detail,null,2));console.log('MONITOR COMPLETE samples='+samples);break;}
 } catch(error){console.log('MONITOR RETRY '+error.message);}
 await delay(2500);
}


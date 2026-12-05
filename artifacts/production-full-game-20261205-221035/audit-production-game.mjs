import assert from 'node:assert/strict';
import fs from 'node:fs';
import {pathToFileURL} from 'node:url';
const {calculatePlayingTime}=await import(pathToFileURL('C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker Web/basketball-stats-web/src/utils/playingTime.js'));
const {calculatePlusMinus}=await import(pathToFileURL('C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker Web/basketball-stats-web/src/utils/plusMinus.js'));
const base='https://basketball-tracker-api.onrender.com',id='de48e494-d0cf-412a-ab21-45bfe5922ff8';
const get=async path=>{const r=await fetch(base+path,{signal:AbortSignal.timeout(30000)});assert.equal(r.status,200,path);return r.json();};
const snapshot=await get('/sync/snapshot'),detail=await get('/games/'+id);
const game=snapshot.games.find(g=>g.id===id);assert.ok(game);
const events=snapshot.events.filter(e=>e.game_remote_id===id&&!e.is_deleted);
const deleted=snapshot.events.filter(e=>e.game_remote_id===id&&e.is_deleted);
assert.equal(game.status,'FINISHED');assert.equal(detail.game.status,'FINISHED');
const weights={TWO_MADE:2,THREE_MADE:3,FT_MADE:1};
const total=ev=>[ev.reduce((n,e)=>n+(weights[e.type]||0),0),ev.reduce((n,e)=>n+(e.type.startsWith('OPP_')?(weights[e.type.slice(4)]||0):0),0)];
const score=total(events);
assert.deepEqual(score,[game.team_score,game.opponent_score]);
assert.deepEqual(score,[detail.game.team_score,detail.game.opponent_score]);
assert.equal(detail.players.reduce((n,p)=>n+Number(p.points),0),score[0]);
assert.equal(new Set(events.map(e=>e.id)).size,events.length);
assert.equal(new Set(events.map(e=>e.sync_key)).size,events.length);
for(const [side,points]of [['afeka',score[0]],['opponent',score[1]]]){
 const s=detail.teamStats[side];assert.equal(s.points,points);assert.equal(s.two.made*2+s.three.made*3+s.ft.made,points);
 assert.equal(s.fg.attempts,s.two.attempts+s.three.attempts);assert.equal(s.rebounds,s.defensive_rebounds+s.offensive_rebounds);
}
const shots=events.filter(e=>['TWO_MADE','TWO_MISS','THREE_MADE','THREE_MISS'].includes(e.type.replace(/^OPP_/,'')));
assert.equal(shots.length,detail.shots.length);assert.ok(shots.length>=100);
for(const shot of shots){assert.ok(Number.isFinite(shot.shot_x)&&Number.isFinite(shot.shot_y));assert.ok(shot.shot_x>=0&&shot.shot_x<=15);assert.ok(shot.shot_y>=0&&shot.shot_y<=14);}
assert.ok(events.every(e=>Number(e.clock_sec_remaining)>=0&&Number(e.clock_sec_remaining)<=600));
const timing=calculatePlayingTime(detail),plusMinus=calculatePlusMinus(detail);
assert.equal(Object.values(timing.seconds).reduce((a,b)=>a+b,0),12000);
assert.equal(Object.values(plusMinus).reduce((a,b)=>a+b,0),5*(score[0]-score[1]));
assert.deepEqual(timing.onCourt,[]);
const live=await get('/games/live');assert.ok(!live.some(g=>g.id===id));
const counts=Object.fromEntries([...new Set(events.map(e=>e.type))].sort().map(type=>[type,events.filter(e=>e.type===type).length]));
const supplementalCoverage=JSON.parse(fs.readFileSync(new URL('./deletion-report.json',import.meta.url),'utf8'));
assert.equal(supplementalCoverage.visibleBeforeDelete,true);assert.equal(supplementalCoverage.visibleAfterDelete,false);assert.equal(supplementalCoverage.serverTombstone,true);
const freeThrowCoverage=new Set(supplementalCoverage.freeThrowCoverage);
const supplementedTypes=[];
for(const type of ['TWO_MADE','TWO_MISS','THREE_MADE','THREE_MISS','FT_MADE','FT_MISS','OPP_TWO_MADE','OPP_TWO_MISS','OPP_THREE_MADE','OPP_THREE_MISS','OPP_FT_MADE','OPP_FT_MISS','AST','OPP_AST','SUB_IN','SUB_OUT','PF','OPP_PF','TOV','OPP_TOV']){assert.ok(counts[type]>0||freeThrowCoverage.has(type),type+' coverage');if(!counts[type])supplementedTypes.push(type);}
const periods=Array.from({length:4},(_,i)=>({period:i+1,score:total(events.filter(e=>e.period===i+1))}));
const report={at:new Date().toISOString(),gameId:id,name:game.opponent_name,status:game.status,score,periods,eventCount:events.length,deletedEventCount:deleted.length,fieldGoalAttempts:shots.length,roster:detail.players.length,playerSeconds:12000,eventTypes:counts,supplementedTypes,supplementalCoverage,checks:['hosted API and public detail scores','player point totals','shooting arithmetic','rebound arithmetic','unique event IDs and sync keys','shot coordinates','valid clocks','200 team minutes','plus/minus total','empty final on-court set','removed from live feed','both teams make/miss and free-throw coverage including supplemental disposable game','tablet deletion removes game from hosted live feed']};
fs.writeFileSync(new URL('./audit.json',import.meta.url),JSON.stringify(report,null,2));
fs.writeFileSync(new URL('./final-game-events.json',import.meta.url),JSON.stringify({game,events,deleted},null,2));
fs.writeFileSync(new URL('./final-cloud.json',import.meta.url),JSON.stringify(detail,null,2));
console.log(JSON.stringify(report,null,2));


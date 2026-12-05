import assert from 'node:assert/strict';
import fs from 'node:fs';
const base='https://basketball-tracker-api.onrender.com',id='de48e494-d0cf-412a-ab21-45bfe5922ff8';
const snapshot=await(await fetch(base+'/sync/snapshot')).json();
const game=snapshot.games.find(g=>g.id===id);
assert.equal(game.sync_key,'production-full-game-20261205-221035');
assert.equal(game.status,'FINISHED');
assert.equal(game.is_deleted,false);
const name=game.opponent_name.replaceAll('%20',' ');
if(name===game.opponent_name){console.log('Simulation label already normalized');process.exit(0);}
const body={opponentName:name,isHomeGame:game.is_home_game,roundNumber:game.round_number,isPlayoff:game.is_playoff,playoffStage:game.playoff_stage,playoffGameNumber:game.playoff_game_number,gameDateEpoch:game.game_date_epoch,createdAt:game.created_at,quarterLengthSec:game.quarter_length_sec,quartersCount:game.quarters_count,teamScore:game.team_score,opponentScore:game.opponent_score,status:game.status,currentPeriod:game.current_period,clockSecRemaining:game.clock_sec_remaining,isClockRunning:game.is_clock_running,lastClockStartedAt:game.last_clock_started_at,season:game.season,clientRevision:Number(game.client_revision)+1,expectedServerVersion:Number(game.server_version),mutationKey:'normalize-label-production-full-game-20261205-221035'};
const response=await fetch(base+'/games/'+id,{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
assert.equal(response.status,200);const acknowledgment=await response.json();
const detail=await(await fetch(base+'/games/'+id)).json();
assert.equal(detail.game.opponent_name,name);assert.equal(detail.game.status,'FINISHED');
assert.deepEqual([detail.game.team_score,detail.game.opponent_score],[game.team_score,game.opponent_score]);
const result={gameId:id,previous:game.opponent_name,name,acknowledgment};
fs.writeFileSync(new URL('./label-normalized.json',import.meta.url),JSON.stringify(result,null,2));console.log(JSON.stringify(result,null,2));


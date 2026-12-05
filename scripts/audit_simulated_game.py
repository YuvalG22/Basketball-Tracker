"""Read-only consistency audit for a recorded simulation."""
import argparse, collections, json, urllib.request
from pathlib import Path
p=argparse.ArgumentParser(); p.add_argument('game_id'); p.add_argument('output'); a=p.parse_args()
base='https://basketball-tracker-api.onrender.com/'
def get(path):
    with urllib.request.urlopen(base+path,timeout=60) as r: return json.load(r)
snapshot=get('sync/snapshot'); detail=get('games/'+a.game_id)
game=next(g for g in snapshot['games'] if g['id']==a.game_id)
events=[e for e in snapshot['events'] if e['game_remote_id']==a.game_id and not e.get('is_deleted')]
deleted=[e for e in snapshot['events'] if e['game_remote_id']==a.game_id and e.get('is_deleted')]
weights={'TWO_MADE':2,'THREE_MADE':3,'FT_MADE':1}
home=sum(weights.get(e['type'],0) for e in events)
away=sum(weights.get(e['type'].removeprefix('OPP_'),0) for e in events if e['type'].startswith('OPP_'))
assert (home,away)==(game['team_score'],game['opponent_score'])
assert (home,away)==(detail['game']['team_score'],detail['game']['opponent_score'])
assert sum(int(p['points']) for p in detail['players'])==home
assert len({e['id'] for e in events})==len(events)
assert len({e['sync_key'] for e in events})==len(events)
for side,points in [('afeka',home),('opponent',away)]:
    s=detail['teamStats'][side]
    assert s['points']==points==s['two']['made']*2+s['three']['made']*3+s['ft']['made']
    assert s['fg']['attempts']==s['two']['attempts']+s['three']['attempts']
    assert s['rebounds']==s['offensive_rebounds']+s['defensive_rebounds']
shots=[e for e in events if e['type'].removeprefix('OPP_') in {'TWO_MADE','TWO_MISS','THREE_MADE','THREE_MISS'}]
assert len(shots)==len(detail['shots'])
assert all(e.get('shot_x') is not None and e.get('shot_y') is not None for e in shots)
assert all(0<=e['clock_sec_remaining']<=600 for e in events)
periods={str(q):[sum(weights.get(e['type'],0) for e in events if e['period']==q),sum(weights.get(e['type'].removeprefix('OPP_'),0) for e in events if e['period']==q and e['type'].startswith('OPP_'))] for q in sorted({e['period'] for e in events})}
report={'status':game['status'],'score':[home,away],'periods':periods,'active_events':len(events),'deleted_events':len(deleted),'event_types':dict(collections.Counter(e['type'] for e in events)),'checks':'scores, player points, shooting arithmetic, rebounds, shot coordinates, event uniqueness, valid clocks'}
out=Path(a.output); out.mkdir(parents=True,exist_ok=True)
(out/'audit.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
(out/'game-events.json').write_text(json.dumps({'game':game,'events':events,'deleted':deleted},indent=2),encoding='utf-8')
print(json.dumps(report,indent=2))

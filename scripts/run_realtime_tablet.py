"""Play an opt-in full game through the foreground Android UI at real speed.

Start on the recording screen of a NEW test game. The default preserves real
clock time. --fast explicitly opts into visible clock adjustments. Never writes
databases or calls recording APIs. Read-only API snapshots verify cloud sync.
"""
import argparse, json, random, re, time, traceback, urllib.request
from pathlib import Path
import tablet_ui as u

p=argparse.ArgumentParser()
p.add_argument('--game-id',required=True)
p.add_argument('--artifacts',required=True)
p.add_argument('--fast',action='store_true',help='Explicit opt-in: use visible clock controls to skip between possessions')
a=p.parse_args()
out=Path(a.artifacts); out.mkdir(parents=True,exist_ok=True)
rng=random.Random(20261205)
api='https://basketball-tracker-api.onrender.com/games/'+a.game_id
def log(msg):
    line=time.strftime('%Y-%m-%d %H:%M:%S')+' '+msg
    print(line,flush=True)
    with (out/'progress.txt').open('a',encoding='utf-8') as f: f.write(line+'\n')
def observe():
    root=u.snapshot()
    (out/'last-ui.xml').write_bytes(__import__('xml.etree.ElementTree',fromlist=['']).tostring(root))
    texts=[n.get('text','') for n in root.iter('node')]
    if any('Could not' in t for t in texts): raise RuntimeError('Recording error visible')
    return root
def texts(root): return [n.get('text','') for n in root.iter('node')]
def press(text):
    root=observe(); u.tapnode(u.find(root,text))
def player_choices(root):
    return [n for n in root.iter('node') if re.match(r'^(Shoot with )?#\d+\s+\S',n.get('text',''))]
def select_player():
    root=observe()
    # The substitute button is in the same player row as the selectable name.
    buttons=[n for n in root.iter('node') if n.get('content-desc','').startswith('Substitute ')]
    for _ in range(4):
        if len(buttons)==5: break
        if 'On court: 5/5' not in texts(root): break
        u.adb('shell','input','swipe',300,550,300,1450,450)
        root=observe()
        buttons=[n for n in root.iter('node') if n.get('content-desc','').startswith('Substitute ')]
    if len(buttons)!=5: raise RuntimeError('Expected five visible on-court players')
    n=rng.choice(buttons); x,y,rr,b=u.bounds(n)
    # The name occupies the row immediately to the left of the observed button.
    u.adb('shell','input','tap',x-130,(y+b)//2)
def resolve():
    for _ in range(12):
        root=observe(); ts=texts(root); choices=player_choices(root)
        if 'Assist?' in ts:
            if choices and rng.random()<.67: u.tapnode(rng.choice(choices))
            else: u.tapnode(u.find(root,'No assist'))
        elif 'Assisted?' in ts: u.tapnode(u.find(root,'Yes' if rng.random()<.55 else 'No'))
        elif 'Shooting foul' in ts:
            u.tapnode(u.find(root,'Shooting foul' if rng.random()<.65 else 'Normal foul'))
        elif 'Skip player' in ts:
            u.tapnode(rng.choice(choices) if choices else u.find(root,'Skip player'))
        elif '2 free throws' in ts:
            u.tapnode(u.find(root,'2 free throws'))
        elif '1 free throw' in ts:
            u.tapnode(u.find(root,'1 free throw'))
        elif 'Made' in ts and 'Missed' in ts:
            u.tapnode(u.find(root,'Made' if rng.random()<.76 else 'Missed'))
        elif 'Opponent player' in ts:
            u.tapnode(u.find(root,'Coach'))
        elif 'Opponent offensive rebound' in ts or 'Opponent defensive rebound' in ts:
            # Mix defensive/offensive rebounds and occasional blocked shots.
            if 'Block' in ts and rng.random()<.10: u.tapnode(u.find(root,'Block'))
            elif choices and rng.random()<(.76 if 'Defensive rebound' in ts else .24): u.tapnode(rng.choice(choices))
            else: u.tapnode(u.find(root,'Opponent offensive rebound' if 'Opponent offensive rebound' in ts else 'Opponent defensive rebound'))
        elif 'Out of bounds' in ts and 'Other' in ts:
            u.tapnode(u.find(root,'Steal' if rng.random()<.65 else 'Out of bounds'))
        elif choices: u.tapnode(rng.choice(choices))
        elif 'Cancel remaining steps' in ts:
            raise RuntimeError('Unrecognized foul dialog: '+str(ts))
        else:
            u.find(root,'Full court: our team left, opponent right')
            return root
    raise RuntimeError('Dialog flow did not settle')
def clock(root):
    for n in root.iter('node'):
        t=n.get('text','')
        if re.fullmatch(r'\d+:\d\d',t) and u.bounds(n)[1]<100:
            m,s=map(int,t.split(':')); return 60*m+s
    raise RuntimeError('Clock not found')
def score(root):
    ns=[n for n in root.iter('node') if n.get('text','').isdigit() and u.bounds(n)[1]<100]
    if len(ns)!=2: raise RuntimeError('Score not found')
    return tuple(int(n.get('text')) for n in ns)
def snapshot(label):
    root=observe()
    (out/(label+'.png')).write_bytes(u.adb('exec-out','screencap','-p'))
    for attempt in range(8):
        try:
            with urllib.request.urlopen(api,timeout=20) as response: data=json.load(response)
            (out/(label+'-cloud.json')).write_text(json.dumps(data,indent=2),encoding='utf-8')
            g=data.get('game',data)
            if (g.get('team_score'),g.get('opponent_score'))==score(root):
                log(f'VERIFIED {label} score={score(root)}'); return
        except Exception as e: log('Cloud check retry: '+str(e))
        time.sleep(5)
    raise RuntimeError('Cloud scores did not match tablet')
def resume():
    root=observe()
    if 'Start clock' in texts(root): u.tapnode(u.find(root,'Start clock'))
def lineup():
    for _ in range(5):
        root=observe()
        if 'On court: 5/5' in texts(root): return
        adds=[n for n in root.iter('node') if n.get('text')=='Add' and n.get('enabled')=='true']
        if not adds: raise RuntimeError('No visible players to add for next quarter')
        u.tapnode(rng.choice(adds[:4]))
    if 'On court: 5/5' not in texts(observe()): raise RuntimeError('Lineup incomplete')
def substitute():
    select_player()  # Also brings the on-court rows back into view.
    root=observe()
    buttons=[n for n in root.iter('node') if n.get('content-desc','').startswith('Substitute ')]
    u.tapnode(rng.choice(buttons))
    root=observe(); choices=player_choices(root)
    if not choices: raise RuntimeError('No bench choices: '+str(texts(root)))
    u.tapnode(rng.choice(choices)); resolve(); log('SUBSTITUTION')
def shot(opponent):
    select_player()
    root=observe(); x,y,rr,b=u.bounds(u.find(root,'Full court: our team left, opponent right'))
    three=rng.random()<.34
    # Coordinates are metres on the full 28 x 15 court, mapped to observed bounds.
    if three:
        angle=rng.uniform(-.8,.8); distance=rng.uniform(7.0,8.4)
        import math
        cx=1.575+distance*math.cos(angle); cy=7.5+distance*math.sin(angle)
    else: cx=rng.uniform(1.2,5.5); cy=rng.uniform(4.7,10.3)
    if opponent: cx=28-cx
    px=int(x+(rr-x)*cx/28); py=int(y+(b-y)*cy/15)
    made=rng.random()<(.34 if three else .52)
    if made: u.adb('shell','input','swipe',px,py,px,py,700)
    else: u.adb('shell','input','tap',px,py)
    resolve(); log(f'SHOT opponent={opponent} three={three} made={made}')

def correction():
    # The shipped UI exposes event deletion rather than the ViewModel-only Undo.
    select_player(); press('Opponent Turnover'); resolve()
    root=observe()
    edits=[n for n in root.iter('node') if n.get('content-desc','').startswith('Edit event ')]
    u.tapnode(edits[0]); press('Delete event'); press('Delete'); resolve()
    log('CORRECTION deleted deliberately recorded extra turnover through UI')

def advance_fast():
    root=observe()
    if clock(root)==0: return
    if 'Pause clock' in texts(root): u.tapnode(u.find(root,'Pause clock'))
    root=observe()
    n=next(n for n in root.iter('node') if re.fullmatch(r'\d+:\d\d',n.get('text','')) and u.bounds(n)[1]<100)
    u.tapnode(n); press('- 1 min'); press('DONE')
    log('FAST clock advanced by visible - 1 min control (user authorized)')
    if clock(observe())>0: resume()

try:
    log('START '+('accelerated UI simulation (user authorized)' if a.fast else 'real-time UI simulation; clock adjustments prohibited'))
    resolve(); root=observe()
    period=int(next(re.match(r'Q(\d+) \|',t).group(1) for t in texts(root) if re.match(r'Q(\d+) \|',t)))
    rng.seed(20261205+period)
    lineup(); snapshot(f'Q{period}-resume'); resume()
    while True:
        possessions=0; rotated=False; timeout=False; technical=False
        while True:
            root=observe(); remaining=clock(root)
            if remaining==0: break
            if remaining<360 and not rotated:
                press('Pause clock'); substitute(); resume(); rotated=True
            if remaining<180 and not timeout:
                press('Pause clock'); log('TIMEOUT '+('3 seconds (accelerated)' if a.fast else '60 seconds'))
                time.sleep(3 if a.fast else 60); resume(); timeout=True
            if period==2 and remaining<280 and not technical:
                press('Pause clock'); correction(); resume(); technical=True
            if period==3 and remaining<280 and not technical:
                select_player(); press('Opponent Technical Foul'); resolve(); resume(); technical=True
            # Possessions include input/dialog time; wait only the remaining natural interval.
            start=time.monotonic()
            opponent=(possessions%2==0)
            if rng.random()<.13:
                select_player(); press('Opponent Turnover' if opponent else 'Turnover'); resolve(); log('TURNOVER')
            elif rng.random()<.16:
                select_player(); press('Personal Foul' if opponent else 'Opponent Foul'); resolve(); resume(); log('FOUL')
            else: shot(opponent)
            possessions+=1
            if a.fast: advance_fast()
            else: time.sleep(max(0,rng.uniform(16,23)-(time.monotonic()-start)))
            root=observe(); log(f'PROGRESS period={period} remaining={clock(root)} score={score(root)}')
            if 'Start clock' in texts(root) and clock(root)>0: resume()
        snapshot(f'Q{period}-end')
        root=observe(); home,away=score(root)
        if period>=4 and home!=away: break
        rest=3 if a.fast else (300 if period==2 else 90)
        log(f'PERIOD_BREAK {rest} seconds')
        time.sleep(rest)
        press('Next period'); period+=1; lineup(); resume()
    press('Scoreboard menu'); press('End Game'); press('End')
    time.sleep(10)
    (out/'final.png').write_bytes(u.adb('exec-out','screencap','-p'))
    with urllib.request.urlopen(api,timeout=30) as response: final=json.load(response)
    (out/'final-cloud.json').write_text(json.dumps(final,indent=2),encoding='utf-8')
    g=final.get('game',final)
    if g.get('status')!='FINISHED': raise RuntimeError('Cloud not FINISHED')
    log(f'COMPLETE final={g.get("team_score")}-{g.get("opponent_score")}')
except BaseException:
    log('STOPPED '+traceback.format_exc())
    try:
        root=observe()
        if 'Pause clock' in texts(root): u.tapnode(u.find(root,'Pause clock'))
        (out/'failure.png').write_bytes(u.adb('exec-out','screencap','-p'))
    except Exception: pass
    raise

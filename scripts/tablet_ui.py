"""Real touch-input helpers. No database writes or clock adjustment."""
import os, subprocess, re, time, xml.etree.ElementTree as ET
from pathlib import Path
ADB = str(Path(os.environ['LOCALAPPDATA']) / 'Android/Sdk/platform-tools/adb.exe')
DEVICE = os.environ.get('TABLET_TRANSPORT', '9')
def adb(*args):
    return subprocess.check_output([ADB, '-t', DEVICE, *map(str,args)], timeout=30)
def snapshot():
    adb('shell','uiautomator','dump','/sdcard/simulation-ui.xml')
    raw = adb('shell','cat','/sdcard/simulation-ui.xml')
    return ET.fromstring(raw)
def bounds(n): return list(map(int,re.findall(r'\d+',n.get('bounds'))))
def tapnode(n):
    x,y,r,b=bounds(n); adb('shell','input','tap',(x+r)//2,(y+b)//2)
def find(root,text):
    matches=[n for n in root.iter('node') if text in (n.get('text'),n.get('content-desc')) and n.get('enabled')=='true']
    if len(matches)!=1: raise RuntimeError(f'Expected unique {text!r}, found {len(matches)}')
    return matches[0]
def click(text): tapnode(find(snapshot(),text))
def show():
    root=snapshot()
    for n in root.iter('node'):
        if n.get('text') or n.get('content-desc') or n.get('class')=='android.widget.EditText':
            print(n.get('text'),n.get('content-desc'),n.get('class'),n.get('bounds'),n.get('checked'),flush=True)
if __name__=='__main__':
    import sys
    if len(sys.argv)>1: click(sys.argv[1])
    show()

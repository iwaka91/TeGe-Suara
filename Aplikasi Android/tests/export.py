"""Exercise the actual signed Android package using a model-free audio fixture."""
import re, subprocess, time, wave, io, xml.etree.ElementTree as ET
def adb(*args):
    return subprocess.check_output(['adb',*args],timeout=30)
def nodes():
    adb('shell','uiautomator','dump','/sdcard/ui.xml')
    return list(ET.fromstring(adb('exec-out','cat','/sdcard/ui.xml')).iter('node'))
def tap(label):
    candidates=nodes()
    for n in candidates:
        if n.get('text','').lower()==label.lower():
            x,y,r,b=map(int,re.findall(r'\d+',n.get('bounds')))
            adb('shell','input','tap',str((x+r)//2),str((y+b)//2))
            time.sleep(2)
            return
    raise AssertionError([n.get('text') for n in candidates])
tap('Uji simpan')
labels=[n.get('text','') for n in nodes()]
print(labels)
assert any('48044 byte' in x for x in labels)
assert 'Berkas tersimpan' in labels
path=adb('shell','ls /sdcard/Download/TeGe-Suara/Uji-TeGe-*.wav').decode().strip()
b=adb('exec-out','cat',path)
assert len(b)==48044
with wave.open(io.BytesIO(b)) as w:
    assert w.getframerate()==24000 and w.getnframes()==24000 and w.getsampwidth()==2
print('Verified WAV externally from public Downloads, 48044 bytes')

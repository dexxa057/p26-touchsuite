"""Generate one offline index. Pass the CLDR 48 common/ directory.
The input can also be the flat export {annotations,annotationsDerived}-LANG.xml.
CLDR data © Unicode, Inc. Unicode-3.0, see android/assets/UNICODE-LICENSE.txt.
"""
from pathlib import Path
import collections
import hashlib
import re
import struct
import sys
import unicodedata
import xml.etree.ElementTree as ET

assets = Path(__file__).resolve().parents[1] / "android/assets"
langs = "fr en tr de es it zh ko ja".split()
aliases = {
    '😂':'mdr ptdr lol lmao rire haha', '❤️':'coeur heart love xin kokoro sarang',
    '👍':'ok super pouce like', '🙏':'merci thanks', '☕':'cafe coffee',
    '🌞':'soleil sun', '🌅':'soleil sun', '🌤️':'soleil sun',
    '☀️':'soleil sun gunes sonne sole sol taiyang taiyou taeyang xodid',
    '🎂':'anniv anniversaire birthday', '👋':'salut hello', '😎':'cool',
    '✨':'paillettes', '🌙':'lune moon yueliang tsuki dal', '🔥':'feu fire huo hi bul',
    '🐱':'chat cat mao neko goyangi', '🐶':'chien dog gou inu gangaji'
}

def norm(term):
    text = term.casefold().replace('œ','oe').replace('æ','ae').replace('ı','i')
    text = re.sub('[\u0300-\u036f]', '', unicodedata.normalize("NFD",text))
    return ' '.join(re.findall(r'[^\W_]+', unicodedata.normalize('NFC',text)))

def generate(root):
    data = (assets/'emoji.txt').read_bytes()
    families = [row.split()[1] for row in data.decode().splitlines()]
    assert len(families) < 2048
    index = collections.defaultdict(dict)
    for lang in langs:
        annotations = collections.defaultdict(dict)
        for part in ('annotations', 'annotationsDerived'):
            file = root/part/(lang+'.xml')
            if not file.exists():
                file = root/(part+'-'+lang+'.xml')
            for entry in ET.parse(file).iter('annotation'):
                if entry.text and entry.text.strip() not in ('↑↑↑','∅∅∅'):
                    key = entry.attrib['cp'].replace('\ufe0f','')
                    annotations[key][entry.get('type','keys')] = entry.text.strip()
        readings = collections.defaultdict(set)
        if lang in ('zh','ko','ja'):
            for line in (assets/f'dict_{lang}.tsv').read_text().splitlines():
                fields = line.split('\t')
                if len(fields)>2 and re.fullmatch('[a-zA-Z]{2,36}',fields[2]):
                    readings[fields[0]].add(fields[2].lower())
        for fid,emoji in enumerate(families):
            info = annotations[emoji.replace('\ufe0f','')]
            def push(term,priority):
                if term:
                    index[term][fid] = max(priority,index[term].get(fid,0))
            def add(text,priority):
                term = norm(text)
                push(term,priority)
                for word in term.split():
                    if len(word)>=2:
                        push(word,priority-1)
                    for spelling in readings.get(word,()):
                        push(spelling,priority-1)
            add(info.get('tts',''),4)
            for tag in info.get('keys','').split('|'):
                add(tag,2)
            if lang=='en':
                for alias in aliases.get(emoji,'').split():
                    push(alias,5 if emoji=='☀️' else 3)
    output=bytearray(struct.pack('>4sII',b'EM84',len(families),len(index)))
    for term,results in sorted(index.items(),key=lambda x:x[0].encode("utf-16be")):
        key=term.encode()
        output.extend(struct.pack('>HH',len(key),len(results))+key)
        for fid,weight in sorted(results.items()):
            output.extend(struct.pack('>H',fid+weight*2048))
    (assets/'emoji_search.dat').write_bytes(output)
    print(len(families),len(index),len(output),hashlib.sha256(output).hexdigest())

if __name__ == '__main__':
    generate(Path(sys.argv[1]))

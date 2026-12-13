"""Scores OCR results: python score_ocr.py dataset.json results-folder name...
Per kind of picture, how many expected event codes (and gate, sector and seat) are in the text read."""
import json, re, statistics as st, sys
data = json.load(open(sys.argv[1], encoding='utf-8'))
by = {t['id'][:3]: t for t in data}
norm = lambda s: re.sub(r'[^A-Z0-9]', '', s.upper().replace('O', '0'))
for name in sys.argv[3:]:
    r = json.load(open(f'{sys.argv[2]}/{name}.json', encoding='utf-8'))
    print('==', name, 'load', r.get('_load'))
    for kind in ['clean', 'angled', 'cropped', 'blurred']:
        hit = tot = 0; fields = ftot = 0; times = []
        for k, v in r.items():
            if k.startswith('_') or not k.split('.')[0].endswith(kind): continue
            t = by[k[:3]]; times.append(v['s']); text = norm(v['text'])
            code = t['expected'].get('eventCode')
            if code:
                pos = t['text'].upper().find(code.upper()) / max(1, len(t['text']))
                if kind == 'cropped' and pos < 0.4: pass
                else:
                    tot += 1; hit += norm(code) in text
            for f in ('gate', 'sector', 'seat'):
                e = t['expected'].get(f)
                if e and not (kind == 'cropped'):
                    ftot += 1; fields += norm(str(e)) in text
        print(f'{kind:8} code {hit}/{tot}  fields {fields}/{ftot}  s median {st.median(times):.2f} max {max(times):.2f}')
    print('peak RSS MB', max(v['rssMB'] for v in r.values()))

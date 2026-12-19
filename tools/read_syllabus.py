"""Read the published CET syllabus by column and baseline. Requires PyMuPDF."""
import pymupdf, unicodedata, collections, re, hashlib, json, sys
from pathlib import Path

def syllabus(file):
    assert hashlib.sha256(Path(file).read_bytes()).hexdigest() == '9166d3c03b7bc43abd9d9df91bd2ef8085b4419286f1e5ca100dea68f3cfd1f1'
    doc=pymupdf.open(file)
    rows=[]
    for i in range(20,149):
        words=[(x,y,unicodedata.normalize('NFKC',w).strip()) for x,y,_,_,w,*_ in doc[i].get_text('words') if 60<y<680 and 67<x<493]
        main=[(x,y,w) for x,y,w in words if x<90 and not w.isnumeric()]
        assert len(main)==(42 if i<148 else 1)
        for j,(x,y,w) in enumerate(main):
            cells=['']*5
            for a,b,t in words:
                if abs(b-y)>6: continue
                col=sum(a>=c for c in (158,243,325,409))
                cells[col]+=t
            assert cells[0].startswith(w)
            rows.append(dict(id=len(rows)+1,page=i-4,row=j+1,level=6 if w.startswith('★') else 4,
                             raw=cells[0].lstrip('★'),related=[v for v in cells[1:] if v]))
    assert len(rows)==5377 and sum(t['level']==6 for t in rows)==1263
    return rows

if __name__=='__main__':
    rows=syllabus(sys.argv[1])
    print(json.dumps(rows, ensure_ascii=False,indent=1))

"""Offline word bank builder and verifier. Usage: python tools/build_lexicon.py [--verify] [--pdf file]"""
import csv,sqlite3,re,hashlib,math,unicodedata,argparse,collections,tempfile,os
from pathlib import Path
if __package__:
    from .words import expand
    from . import pronunciation
else:
    from words import expand
    import pronunciation
BASE=Path(__file__).resolve().parents[1]
SRC=BASE/'tools/lexicon.tsv'
EXAMPLES=BASE/'tools/examples.tsv'
EXTRA_EXAMPLES=BASE/'tools/extra_examples.tsv'
BOOKS=BASE/'tools/books.tsv'
TAGS=('gk','ky','ielts','toefl')
MORPHOLOGY=BASE/'tools/morphology.tsv'
ASSOCIATIONS=BASE/'tools/associations.tsv'
FOCUS=BASE/'tools/focus.tsv'
EXTENSION_FOCUS=BASE/'tools/extension_focus.tsv'
TOEFL_FOCUS=BASE/'tools/toefl_focus.tsv'
TOEFL_SELECTION='588b5bf056b076caa0135385ec59921a50b884e19bb52353ab94745024fb7e8a'
COMMON_FOCUS=BASE/'tools/common_focus.tsv'
COMMON_SELECTION='8ae9343039236b0fa0f16622497cf8722aaf1e79da10de21779b97d173483113'
FREQUENT_FOCUS=BASE/'tools/frequent_focus.tsv'
FREQUENT_SELECTION='c506ea120154ebefeff16a26b2b1dbbc04ce577c68229f9cf1263204d273792f'
EXTRA_RANK=BASE/'tools/extra_rank.tsv'
OUT=BASE/'app/src/main/assets/cet.sqlite'
# v1 identified a syllabus sense by its numbered source row, even for homographs.
V1_KEYS='c60f80d80c8a023356a07bb7394d6e3b25c70dfe4c0bdc5201363271a693f03e'
def require(ok,message):
    if not ok: raise ValueError(message)
def norm(s):
    return re.sub(r"[\s\-’‐']+",' ',unicodedata.normalize('NFKC',s).casefold()).strip()
def validate_clue(r):
    lines=[re.sub(r'^(?:(?:[a-z]+\.)+|情态动词|[a-z]+(?: [a-z]+)*)\s+', '', line)
           for line in r['meaning'].split('　')]
    first=lines[0]
    term=re.split('[，；（ ]',first)[0]
    prefix=term[:min(2,len(term)//2)]
    clue=r['clue']
    require(clue==clue.strip() and len(clue)<=24,r['word']+' invalid clue')
    require(re.search('[一-龥]',clue or prefix),r['word']+' missing Chinese clue')
    if clue:
        # The example may use a later sense. Check each complete translation, not just the first.
        answers=[part.split('（',1)[0].strip() for line in lines for part in re.split('[，；、]',line)]
        require(len(clue)>=3 and not any(answer and answer in clue for answer in answers)
                and clue not in r['meaning'],
                r['word']+' clue gives away the answer')

def validate(entries,pdf=None):
    require(len(entries)==5377,'Expected 5377 printed headword rows')
    frozen=''.join('\t'.join(r[k] for k in ('id','page','row','raw','word'))+'\n' for r in entries)
    require(hashlib.sha256(frozen.encode()).hexdigest()==V1_KEYS,'Permanent syllabus card identities changed')
    order=[int(r['display_order']) for r in entries]
    require(min(order)>0 and len(set(order))==len(entries),'Duplicate or invalid display order')
    require(all(r['active'] in ('0','1') for r in entries),'Invalid availability')
    orig=None
    if pdf:
        from read_syllabus import syllabus
        orig=syllabus(pdf)
    examples=set()
    for i,r in enumerate(entries):
        key=r['word']
        req=['word','meaning','example','ipa','raw']
        require(all(r[k].strip() for k in req),key+' missing content')
        require(int(r['id'])==i+1 and int(r['page'])==16+i//42 and int(r['row'])==1+i%42,key+' missing row')
        require(r['level'] in ('4','6'),key+' invalid level')
        head,*aliases=expand(r['raw'])
        family=dict.fromkeys(word for related in r['related'].split(' / ') if related for word in expand(related))
        require(head==key and r['aliases']==' / '.join(aliases),key+' missing or misassigned variant')
        require(r['family']==' / '.join(family),key+' missing or misassigned derivative')
        require((r['license']=='原创') == (not r['sentence_id'] and not r['author']),key+' invalid source fields')
        require(bool(re.search('[一-龥]',r['meaning'])) and not re.search('暂无|待补|释义缺失|例句缺失|占位符|TODO',str(r)), key+' invalid definition')
        validate_clue(r)
        require(bool(re.fullmatch('[a-zɑæɒɔəɛɜʌɪʊθðʃʒŋɡɐɚɝˈˌː ,ʤʧ]+',r['ipa'])),key+' invalid IPA '+r['ipa'])
        require(re.search(r'(?<!\w)'+re.escape(norm(key))+r'(?!\w)',norm(r['example'])),key+' usage not found in '+r['example'])
        require(re.search(r'(?<!\w)'+re.escape(key)+r'(?!\w)', r['example'], re.I),key+' missing inline highlight')
        require(not re.search('文件分配表|寻找指定的字符串|批处理文件的流程|硬盘分区|国别设定|命令处理器|输出设备',r['meaning']),key+' check technical notes')
        require(all(p.count('ˈ')<=1 for p in r['ipa'].split(', ')),key+' check IPA stress')
        require(norm(r['example']) not in examples,key+' repeated sentence')
        examples.add(norm(r['example']))
        require(r['license']=='原创' or (r['sentence_id'].isnumeric() and r['author'] and r['license'] in ('CC0','CC BY 2.0 FR')),key+' missing credit')
        if orig:
            actual=orig[i]
            for field in ['raw','related','level','page','row','id']:
                expected=actual[field] if field!='related' else ' / '.join(actual[field])
                require(str(expected)==r[field],key+' changed '+field)
    require(sum(r['level']=='6' for r in entries)==1263,'CET-6 count')
    for key,n in collections.Counter(norm(r['word']) for r in entries).items():
        if n>1:
            require(len({r['meaning'] for r in entries if norm(r['word'])==key})==n,'duplicate sense '+key)
# Editorial upper bounds for phrases, inflections and regional spellings that
# are absent or seriously underrepresented in one or both frequency lists.
# These are scoring parameters only. Original BNC/FRQ values stay in the TSV.
RANK_CAPS={
    'according to':500, 'ought to':850, 'email':1300, 'cell phone':1500,
    'living room':1600, 'ice cream':1900, 'well-known':1900, 'smartphone':2100,
    'hot dog':2800, 'air conditioning':3000, 'kilometer':2700, 'kilogram':3000,
    'liter':3300, 'millimeter':4300, 'Celsius':3400, 'centigrade':4700,
    'chopstick':3500, 'grandchild':3000, 'customs':3500, 'preposition':5300,
    'X-ray':3500, 'upload':4100, 'podcast':4500, 'bestseller':5400
}

def score(r):
    ranks=[int(r[k]) for k in ('frq','bnc') if int(r[k])>0]
    if len(ranks)==2:
        # Cap a disagreement at twice the more frequent rank. In particular,
        # BNC 46,212 vs FRQ 59 should not make "them" a legendary word.
        rank=min(2*min(ranks),math.sqrt(ranks[0]*ranks[1]))
    elif ranks:
        rank=min(ranks[0],9600 if r['level']=='4' else 23000)
    else:
        rank=3200 if r['level']=='4' else 8900
    rank=min(rank,RANK_CAPS.get(r['word'],rank))
    freq=min(1,math.log10(1+rank)/5)
    spelling=sum(letter.isalpha() for letter in r['word'])
    difficulty=55*freq+3*(r['level']=='6')+11*min(1,spelling/13)
    value=1.5*int(r['oxford'])+.6*int(r['collins'])+min(3,r['family'].count(' / ')+int(bool(r['family'])))
    return round(difficulty+value,4)
def draw_keys(entries):
    """One in-pack key for matching headings, accents, and alternative spellings.
    Keep every row's ID for progress and collecting. 'tyre/tire' may overlap
    'tire', and the printed 'resume' and 'résumé' should not share one pack.
    """
    def key(s):
        return ''.join(c for c in unicodedata.normalize("NFD", norm(s))
                       if not unicodedata.combining(c))

    parent = {}
    def find(k):
        parent.setdefault(k,k)
        while parent[k]!=k:
            parent[k]=parent[parent[k]]
            k=parent[k]
        return k
    for r in entries:
        main=key(r["word"])
        for alternative in r["aliases"].split(" / "):
            if alternative:
                parent[find(key(alternative))]=find(main)
    result={r["id"]:find(key(r["word"])) for r in entries}
    check={}
    for r in entries:
        for text in [r["word"]]+r["aliases"].split(" / "):
            if text:
                group=result[r["id"]]
                require(check.setdefault(key(text),group)==group, "Unmerged spelling "+text)
    return result

def payload(pdf=None):
    with SRC.open(encoding='utf8',newline='') as stream:
        entries=list(csv.DictReader(stream,delimiter='\t'))
    entries.sort(key=lambda r:int(r['id']))
    validate(entries,pdf)
    rarity={r['id']:sum(j>=round(len(entries)*t) for t in (.60,.87,.97)) for j,r in enumerate(sorted(entries,key=lambda r:(score(r),int(r['id']))))}
    require(all(rarity[r['id']]==0 for r in entries if r['word'] in
                {'them','queen','the','me','I','according to','apple','kilometer'}),
            'Unexpected score for a common term')
    require(all(rarity[r['id']]>=2 for r in entries if r['word'] in
                {'petrochemical','metabolism','encyclopedia','prerequisite'}),
            'Unexpected score for a specialist term')
    groups=draw_keys(entries)
    for level in ('4','6'):
        pool={groups[r['id']] for r in entries if r['level']==level and r['active']=='1'}
        require(len(pool)>=5,'Not enough distinct active spellings for CET-'+level)
    return [(int(r['id']),r['word'],groups[r['id']],r['ipa'],r['meaning'],r['example'],int(r['level']),
             rarity[r['id']],r['aliases'],r['family'],r['sentence_id'],r['author'],r['license'],score(r),
             int(r['display_order']),int(r['active']),r['clue']) for r in entries]
def morphology(rows, source=None, *, extended=False):
    names={r[0]:r[1] for r in rows}
    with (source or MORPHOLOGY).open(encoding='utf8',newline='') as stream:
        data=list(csv.DictReader(stream,delimiter='\t'))
    meanings=set()
    ids=set()
    result=[]
    for r in data:
        card=int(r['card'])
        word=r['word']
        require(card not in ids and names.get(card)==word,
                f'morphology identity mismatch: {card} {word}')
        ids.add(card)
        parts,types,glosses=(r[k].split('|') for k in ('parts','types','meanings'))
        require(2<=len(parts)<=4 and len(parts)==len(types)==len(glosses)
                and ''.join(x.strip('-') for x in parts)==word,word+' morphology segments')
        for i,(part,kind,gloss) in enumerate(zip(parts,types,glosses)):
            require(kind in ('基础词','词干','词根','前缀','后缀','构词成分')
                    and re.fullmatch(r'-?[a-zA-Z]+-?',part) and (part.startswith('-')==(kind=='后缀'))
                    and (part.endswith('-')==(kind=='前缀')) and (kind!='前缀' or i==0)
                    and (kind!='后缀' or i>0),word+' morphology role')
            require(re.search('[一-龥]',gloss) and gloss==gloss.strip() and len(gloss)<=16,word+' morphology gloss')
        hint=r['hint']
        require(hint not in meanings and hint==hint.strip() and re.search('[一-龥]',hint)
                and 6<=len(hint)<=80 and not re.search('TODO|待补|暂无',hint),word+' morphology hint')
        meanings.add(hint)
        result.append((card,r['parts'],r['types'],r['meanings'],hint))
    if extended:
        require(len(result)>=200,'insufficient extra morphology coverage')
    else:
        require(len(result)>=1600 and {rows[i-1][6] for i in ids}=={4,6},'insufficient morphology coverage')
    return sorted(result)

def frequency(rows):
    bank={}
    with (BASE/'tools/frequency.tsv').open(encoding='utf8',newline='') as f:
        for r in csv.DictReader(f,delimiter='\t'):
            key=r['word']
            a,b,m,y=(int(r[k]) for k in ('reading4','occurrences6','months6','years6'))
            require(key not in bank and (a==0 or a>=12) and (a or b) and
                    ((b,m,y)==(0,0,0) or (b>=4 and 2<=y<=min(m,6) and m<=min(b,13))),
                    'invalid frequency '+key)
            bank[key]=a,b,m,y
    require(set(bank)<={r[1].casefold() for r in rows},'unknown frequency word')
    return [(r[0],*bank.get(r[1].casefold(),(0,0,0,0))) for r in rows]

def bilingual(r):
    translation=r['translation']
    require(3<=len(translation)<=100 and translation==translation.strip()
            and re.search('[一-龥]',translation) and translation[-1] in '。？！…”'
            and not re.search(r'[\r\t\n|]|待补|<think>|原文：|译文：',translation),f"bad translation {r['card']}")
    return (translation,pronunciation.sentence(r['uk_phones'],'uk'),pronunciation.sentence(r['us_phones'],'us'))

def examples(rows):
    with EXAMPLES.open(encoding='utf8',newline='') as stream:
        records=list(csv.DictReader(stream,delimiter='\t'))
    require(len(records)==len(rows),'incomplete bilingual examples')
    result=[]
    for r,word in zip(records,rows):
        card=int(r['card'])
        require((card,r['word'],r['example'])==(word[0],word[1],word[5]),f'example mismatch {card}')
        result.append((card,*bilingual(r)))
    for i in (2,3):
        require(len(set(e[i] for e in result))==len(rows),'repeated example speech')
    return result

def focus_cards(rows,extra,members):
    # Pin the editorial selection by sense. Adding a hint must never cause
    # the next build to select a different batch of previously unserved words.
    names={r[0]:r[1] for r in rows+extra}
    books=collections.defaultdict(set)
    for book,card in members:
        books[card].add(TAGS[book-1])
    focus=set()
    with FOCUS.open(encoding='utf8',newline='') as stream:
        for r in csv.DictReader(stream,delimiter='\t'):
            card=int(r['card'])
            require(card not in focus and names.get(card)==r['word'] and
                    ((r['book']=='cet' and card<=len(rows)) or
                     (r['book']=='toefl' and card>100000 and books[card]=={'toefl'})),
                    f'invalid focus card {card}')
            focus.add(card)
    require(len(focus)==300 and sum(n>100000 for n in focus)==200,'incomplete focus list')
    return focus

def single_book_focus(path, label, extra, members, counts, frequent=None):
    names={r[0]:r[1] for r in extra}
    books=collections.defaultdict(list)
    for book,card in members:
        books[card].append(TAGS[book-1])
    focus=set()
    found=collections.Counter()
    text=path.read_text(encoding='utf8')
    data=csv.reader(text.splitlines(),delimiter='\t')
    require(next(data,None)==['card','word','book'],f'invalid {label} header')
    for line in data:
        require(len(line)==3 and line[0].isdigit(),f'invalid {label} fields')
        card,word,book=int(line[0]),line[1],line[2]
        require(card not in focus and names.get(card)==word and books[card]==[book]
                and (frequent is None or card in frequent),f'invalid {label} card {card}')
        found[book]+=1
        focus.add(card)
    require(found==counts,f'incomplete {label} list')
    if frequent is not None:
        require(hashlib.sha256(text.encode()).hexdigest()==COMMON_SELECTION,f'{label} identities changed')
    return focus

def extension_focus(extra,members):
    return single_book_focus(EXTENSION_FOCUS,'extension focus',extra,members,dict(zip(TAGS,(46,25,55,286))))

def common_focus(extra,members,frequent):
    return single_book_focus(COMMON_FOCUS,'common focus',extra,members,{'gk':144,'ky':102,'ielts':185},frequent)

def frequent_focus(members):
    """Pin the additions while guarding existing coverage across both rank bands."""
    eligible={}
    for source,field,limit in ((SRC,'id',3000),(EXTRA_RANK,'card',12000)):
        with source.open(encoding='utf8',newline='') as stream:
            for row in csv.DictReader(stream,delimiter='\t'):
                if any(0<int(row[key])<=limit for key in ('bnc','frq')):
                    eligible[int(row[field])]=row['word']
    books=collections.defaultdict(list)
    for book,card in members:
        books[card].append(TAGS[book-1])
    text=FREQUENT_FOCUS.read_text(encoding='utf8')
    require(hashlib.sha256(text.encode()).hexdigest()==FREQUENT_SELECTION,'frequent focus identities changed')
    for row in csv.DictReader(text.splitlines(),delimiter='\t'):
        card=int(row['card'])
        tags=(['cet'] if card<=5377 else [])+books[card]
        require(eligible.get(card)==row['word'] and row['books']==','.join(tags),
                f'frequent focus rank or book mismatch {card}')
    return set(eligible)

def toefl_focus(rows,extra,members,frequent):
    """Keep the 1.15 selection fixed even after every selected card has a hint."""
    names={r[0]:r[1] for r in rows+extra}
    books=collections.defaultdict(set)
    for book,card in members:
        books[card].add(TAGS[book-1])
    focus=set()
    counts=collections.Counter()
    frozen=[]
    with TOEFL_FOCUS.open(encoding='utf8',newline='') as stream:
        data=csv.reader(stream,delimiter='\t')
        require(next(data,None)==['card','word','group'],'invalid TOEFL focus header')
        for line in data:
            require(len(line)==3 and re.fullmatch('[1-9][0-9]{0,7}',line[0]),'invalid TOEFL focus fields')
            card,word,group=int(line[0]),line[1],line[2]
            require(card not in focus and names.get(card)==word and
                    ((group=='cet' and card<=len(rows) and 'toefl' in books[card]) or
                     (group=='toefl' and card in frequent and books[card]=={'toefl'})),
                    f'invalid TOEFL focus card {card}')
            focus.add(card)
            counts[group]+=1
            frozen.append('\t'.join(line)+'\n')
    require(counts=={'cet':353,'toefl':338},'incomplete TOEFL focus list')
    require(hashlib.sha256(''.join(frozen).encode()).hexdigest()==TOEFL_SELECTION,
            'TOEFL focus identities changed')
    return focus

def extra_examples(extra,members,rows,sentences):
    # Every multi-book extension needs a sentence. Single-book examples are
    # permitted too, with coverage of the selected TOEFL cards checked in run.
    required={c for c,n in collections.Counter(c for _,c in members).items() if c>100000 and n>=2}
    expected={x[0]:x for x in extra}
    english={norm(w[5]) for w in rows}
    used=[{s[i] for s in sentences} for i in (2,3)]
    result=[]
    with EXTRA_EXAMPLES.open(encoding='utf8',newline='') as stream:
        for r in csv.DictReader(stream,delimiter='\t'):
            card,word,line=int(r['card']),r['word'],r['example']
            entry=expected.pop(card,None)
            require(entry and entry[1]==word,f'unknown or duplicate extra example {card}')
            require(line==line.strip() and line.endswith(('.','!','?')) and not re.search(r'[\r\t\n|]',line)
                    and re.search(r'(?<!\w)'+re.escape(word)+r'(?!\w)',line,re.I)
                    and norm(line) not in english,f'invalid or repeated extra example {card}')
            english.add(norm(line))
            translation,uk,us=bilingual(r)
            for seen,tokens,reading in zip(used,(uk,us),entry[5:7]):
                # Isolated words can have a trailing pause or omit a primary
                # stress mark (e.g. UK reed). Compare the phones in context.
                stress=bytes([pronunciation.VOCAB['ˈ']])
                pauses=bytes(pronunciation.BOUNDARIES.values())+bytes([pronunciation.VOCAB[' ']])
                spoken=reading.rstrip(pauses)
                line_tokens=tokens if stress in spoken else tokens.replace(stress,b'')
                require(tokens not in seen and spoken and spoken in line_tokens and line_tokens!=spoken,
                        f'wrong or repeated extra example speech {card}')
                seen.add(tokens)
            result.append((card,line,translation,uk,us))
    missing=required.intersection(expected)
    require(not missing,'missing shared examples '+str(sorted(missing)[:3]))
    return sorted(result)

def books(rows):
    extra=[]
    members=[]
    used=set()
    with BOOKS.open(encoding='utf8',newline='') as stream:
        for r in csv.DictReader(stream,delimiter='\t'):
            card,word=int(r['card']),r['word']
            tags=r['books'].split(',')
            require(card not in used and word and word.strip()==word and set(tags)<=set(TAGS)
                    and len(set(tags))==len(tags),'invalid book entry '+word)
            used.add(card)
            if 1<=card<=len(rows):
                require(rows[card-1][1]==word and not any(r[k] for k in ('meaning','uk_phones','us_phones')),
                        'stale book reference '+word)
            else:
                meaning=r['meaning']
                require(card==100001+len(extra) and re.search('[一-龥]',meaning)
                        and not re.search('[\t\r\n]|待补|暂无',meaning) and len(meaning)<=500,'invalid extension '+word)
                readings=[]
                for accent,mapping in (('uk',pronunciation.UK),('us',pronunciation.US)):
                    phones=r[accent+'_phones']
                    require(phones.strip()==phones and not set(phones).difference(pronunciation.VOCAB)
                            and re.search('[AIQWOYæɛəɪʊuʌɜɑɔiɒaᵊᵻ]',phones)
                            and not set(phones).intersection('Oæɾᵻ' if accent=='uk' else 'Qaɒː'),
                            'bad extension pronunciation '+word)
                    ipa=''.join(mapping.get(c,c) for c in phones).replace('eː','eə')
                    readings.append((ipa,pronunciation.standalone(phones,accent=='uk')))
                (uk,uk_tokens),(us,us_tokens)=readings
                extra.append((card,word,meaning,uk,us,uk_tokens,us_tokens))
            members.extend((TAGS.index(tag)+1,card) for tag in tags)
    digest=hashlib.sha256(''.join(f'{r[0]}\t{r[1]}\n' for r in extra[:5845]).encode()).hexdigest()
    require(digest=='74768bf80a061127e4b2852cf5b0ef7f7c45a246851c083349bc3bc879128ceb',
            'extension identities changed')
    require([sum(b==i for b,_ in members) for i in range(1,5)]==[3741,4844,5094,7027],
            'book membership changed')
    return extra,sorted(members)

def extra_rank(extra):
    scores={}
    frequent=set()
    names={r[0]:r[1] for r in extra}
    with EXTRA_RANK.open(encoding='utf8',newline='') as stream:
        for row in csv.DictReader(stream,delimiter='\t'):
            n=int(row['card'])
            require(n not in scores and names.get(n)==row['word'] and
                    all(row[k].isdigit() for k in ('bnc','frq','oxford','collins')), 'extra word rank mismatch '+str(n))
            # No CET difficulty bonus for entries outside the syllabus.
            scores[n]=score(dict(row,level='4',family=''))
            if any(0<int(row[k])<=10000 for k in ('bnc','frq')):
                frequent.add(n)
    require(names.keys()==scores.keys(),'missing frequency ranks')
    ranks=sorted((card,sum(i>=round(len(extra)*t) for t in (.60,.87,.97)),scores[card])
                 for i,card in enumerate(sorted(scores,key=lambda n:(scores[n],n))))
    return ranks,frequent

def associations(rows,extra):
    names={r[0]:r[1] for r in rows+extra}
    edges=set()
    with ASSOCIATIONS.open(encoding='utf8',newline='') as stream:
        for r in csv.DictReader(stream,delimiter='\t'):
            card,other=int(r['card']),int(r['other'])
            kind,note,phrase=r['kind'],r['note'],r['example']
            require(names.get(card)==r['word'] and card!=other and kind in ('近义词','反义词','同根词','易混词','搭配')
                    and re.search('[一-龥]',note) and len(note)<=160 and note.strip()==note,
                    'invalid association '+str(r))
            if kind=='搭配':
                require(other==0 and not r['related'] and re.search(r'(?i)(?<![a-z])'+re.escape(r['word'])+r'(?![a-z])',phrase),
                        'invalid phrase '+str(r))
            else:
                require(not phrase and names.get(other)==r['related'],'association target mismatch '+str(r))
            x=card,kind,other,phrase,note
            require(x not in edges,'duplicate association '+str(x))
            edges.add(x)
    require(len({x[0] for x in edges})>=500,'insufficient associations')
    require(all(not b or (b,k,a,p,n) in edges for a,k,b,p,n in edges),'missing reverse association')
    return sorted(edges)

def run(verify=False,pdf=None):
    rows=payload(pdf)
    speech=pronunciation.readings(rows)
    notes=morphology(rows)
    counts=frequency(rows)
    sentences=examples(rows)
    extra,members=books(rows)
    shared=extra_examples(extra,members,rows,sentences)
    parts=morphology(extra,BASE/'tools/extra_parts.tsv',extended=True)
    high={c for c,a,b,*_ in counts if a or b}
    covered=len(high & {n[0] for n in notes})
    require(covered>=420,'insufficient high-frequency morphology coverage')
    ranks,frequent=extra_rank(extra)
    links=associations(rows,extra)
    aids={r[0] for r in notes+parts+links}
    missing=high-aids
    require(not missing,'high frequency cards without memory aids '+str(sorted(missing)[:5]))
    # CET membership itself counts as one book. Homographs keep separate IDs.
    common={c for c,n in collections.Counter(c for book,c in members).items() if n+int(c<=len(rows))>=4}
    missing=common-aids
    require(not missing,'shared cards without memory aids '+str(sorted(missing)[:8]))
    focus=focus_cards(rows,extra,members)
    extended={s[0] for s in shared}
    selected=extension_focus(extra,members)
    require(not selected.intersection(focus),'extension focus overlaps prior selection')
    missing=selected-(extended & {p[0] for p in parts})
    require(not missing,'extension focus lacks example or parts '+str(sorted(missing)[:8]))
    missing={n for n in focus if n>100000}-extended
    require(not missing,'missing TOEFL examples '+str(sorted(missing)[:8]))
    missing=(extended|focus)-aids
    require(not missing,'selected cards without memory aids '+str(sorted(missing)[:8]))
    toefl=toefl_focus(rows,extra,members,frequent)
    require(not toefl.intersection(focus|selected),'TOEFL focus overlaps prior selection')
    missing=toefl-aids
    require(not missing,'TOEFL focus lacks hints '+str(sorted(missing)[:8]))
    missing={n for n in toefl if n>100000}-extended
    require(not missing,'TOEFL focus lacks examples '+str(sorted(missing)[:8]))
    # Also protect earlier coverage for the same cohorts. The 1.15 list only
    # contains previously uncovered cards, not those served in older releases.
    membership=collections.Counter(c for _,c in members)
    eligible={c for b,c in members if b==4 and (c<=len(rows) or c in frequent and membership[c]==1)}
    missing=eligible-aids
    require(not missing,'TOEFL cohort lacks hints '+str(sorted(missing)[:8]))
    batch=common_focus(extra,members,frequent)
    require(not batch.intersection(focus|selected|toefl),'common focus overlaps prior selection')
    missing=batch-(aids & extended)
    require(not missing,'common focus lacks hints or examples '+str(sorted(missing)[:8]))
    require(len(batch & {p[0] for p in parts})>=174,'common focus lacks word parts')
    eligible=frequent_focus(members)
    missing=eligible-aids
    require(not missing,'frequent cards without hints '+str(sorted(missing)[:8]))
    missing=eligible-extended-{s[0] for s in sentences}
    require(not missing,'frequent cards without examples '+str(sorted(missing)[:8]))
    require(len(notes)+len(parts)>=3932 and len(aids)>=8272 and len(shared)>=3433,
            'insufficient vocabulary hints or examples')
    print('Distinct cards with memory aids:',len(aids),'shared by four or more books:',len(common))
    if not verify:
        OUT.parent.mkdir(exist_ok=True,parents=True)
        with tempfile.TemporaryDirectory(dir=OUT.parent) as temp:
            tmp=Path(temp)/'new.db'
            c=sqlite3.connect(tmp)
            c.executescript("""PRAGMA page_size=4096;
              PRAGMA user_version=7;
              CREATE TABLE extra_rank(card INTEGER PRIMARY KEY REFERENCES extra(id),rarity INTEGER NOT NULL,difficulty REAL NOT NULL);
              CREATE TABLE extra_parts(card INTEGER PRIMARY KEY REFERENCES extra(id),
                parts TEXT NOT NULL,types TEXT NOT NULL,meanings TEXT NOT NULL,hint TEXT NOT NULL);
              CREATE TABLE associations(card INTEGER NOT NULL,kind TEXT NOT NULL,other INTEGER NOT NULL,
                example TEXT NOT NULL,note TEXT NOT NULL,PRIMARY KEY(card,kind,other,example)) WITHOUT ROWID;
              CREATE TABLE words(id INTEGER PRIMARY KEY,word TEXT NOT NULL,spell TEXT NOT NULL,
              ipa TEXT NOT NULL,meaning TEXT NOT NULL,example TEXT NOT NULL,level INTEGER NOT NULL,
              rarity INTEGER NOT NULL,aliases TEXT NOT NULL,family TEXT NOT NULL,sentence_id TEXT NOT NULL,
              author TEXT NOT NULL,license TEXT NOT NULL,difficulty REAL NOT NULL,
              display_order INTEGER UNIQUE NOT NULL,active INTEGER NOT NULL CHECK(active IN(0,1)),clue TEXT NOT NULL);
              CREATE TABLE pronunciation(
                card INTEGER NOT NULL REFERENCES words(id), reading INTEGER NOT NULL,
                label TEXT NOT NULL, is_primary INTEGER NOT NULL CHECK(is_primary IN (0,1)),
                uk_ipa TEXT NOT NULL, us_ipa TEXT NOT NULL, uk_tokens BLOB NOT NULL, us_tokens BLOB NOT NULL,
                PRIMARY KEY(card,reading)) WITHOUT ROWID;
              CREATE TABLE examples(card INTEGER PRIMARY KEY REFERENCES words(id),translation TEXT NOT NULL,
                uk_tokens BLOB NOT NULL,us_tokens BLOB NOT NULL);
              CREATE TABLE extra(id INTEGER PRIMARY KEY CHECK(id>100000),word TEXT UNIQUE NOT NULL,
                meaning TEXT NOT NULL,uk_ipa TEXT NOT NULL,us_ipa TEXT NOT NULL,uk_tokens BLOB NOT NULL,us_tokens BLOB NOT NULL);
              CREATE TABLE extra_examples(card INTEGER PRIMARY KEY REFERENCES extra(id),example TEXT NOT NULL,
                translation TEXT NOT NULL,uk_tokens BLOB NOT NULL,us_tokens BLOB NOT NULL);
              CREATE TABLE book_cards(book INTEGER NOT NULL CHECK(book BETWEEN 1 AND 4),card INTEGER NOT NULL,
                PRIMARY KEY(book,card)) WITHOUT ROWID;
              CREATE TABLE frequency(card INTEGER PRIMARY KEY REFERENCES words(id),reading4 INTEGER NOT NULL,
                occurrences6 INTEGER NOT NULL,months6 INTEGER NOT NULL,years6 INTEGER NOT NULL);
              CREATE TABLE morphology(card INTEGER PRIMARY KEY REFERENCES words(id),
                parts TEXT NOT NULL,types TEXT NOT NULL,meanings TEXT NOT NULL,hint TEXT NOT NULL);
            """)
            c.executemany("INSERT INTO words VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",rows)
            c.executemany("INSERT INTO pronunciation VALUES(?,?,?,?,?,?,?,?)",speech)
            c.executemany("INSERT INTO morphology VALUES(?,?,?,?,?)",notes)
            c.executemany("INSERT INTO frequency VALUES(?,?,?,?,?)",counts)
            c.executemany("INSERT INTO examples VALUES(?,?,?,?)",sentences)
            c.executemany("INSERT INTO extra VALUES(?,?,?,?,?,?,?)",extra)
            c.executemany("INSERT INTO extra_examples VALUES(?,?,?,?,?)",shared)
            c.executemany("INSERT INTO extra_parts VALUES(?,?,?,?,?)",parts)
            c.executemany("INSERT INTO extra_rank VALUES(?,?,?)",ranks)
            c.executemany("INSERT INTO associations VALUES(?,?,?,?,?)",links)
            c.executemany("INSERT INTO book_cards VALUES(?,?)",members)
            c.commit()
            c.close()
            os.replace(tmp,OUT)
    db=sqlite3.connect(OUT.resolve().as_uri()+'?mode=ro',uri=True)
    require(db.execute('PRAGMA integrity_check').fetchone()[0]=='ok','broken database')
    require(db.execute('PRAGMA user_version').fetchone()[0]==7,'Expected v7 lexicon')
    require(db.execute('SELECT * FROM extra_examples ORDER BY card').fetchall()==shared,'shared examples differ')
    for table,sort,actual in [('extra_rank','card',ranks),('extra_parts','card',parts),('associations','card,kind,other,example',links)]:
        require(db.execute(f'SELECT * FROM {table} ORDER BY {sort}').fetchall()==actual,table+' data differs')
    print('Extra morphology:',len(parts),'high frequency:',covered,'linked cards:',len({r[0] for r in links}),'links:',len(links))
    require(db.execute('SELECT * FROM frequency ORDER BY card').fetchall()==counts,'frequency data differs')
    require(db.execute('SELECT * FROM examples ORDER BY card').fetchall()==sentences,'example data differs')
    print('Translated examples: CET',len(sentences),'extended',len(shared),'UK/US sentence readings:',(len(sentences)+len(shared))*2)
    require(db.execute('SELECT * FROM extra ORDER BY id').fetchall()==extra,'extra data differs')
    require(db.execute('SELECT * FROM book_cards ORDER BY book,card').fetchall()==members,'books differ')
    print('Extra words:',len(extra),'book memberships:',len(members))
    print('Frequency: CET4 reading',sum(r[1]>0 for r in counts),'CET6',sum(r[2]>0 for r in counts))
    require(db.execute('SELECT * FROM morphology ORDER BY card').fetchall()==notes,'morphology data differs')
    require(not db.execute('PRAGMA foreign_key_check').fetchall(),'dangling library references')
    require(db.execute('SELECT * FROM pronunciation ORDER BY card,reading').fetchall()==speech,'pronunciation data differs')
    require(db.execute('SELECT * FROM words ORDER BY id').fetchall()==rows,'assets and sources differ')
    stats=db.execute('select rarity,count(*),sum(level=4),sum(level=6),round(avg(difficulty),2) from words group by rarity order by rarity').fetchall()
    require(len(stats)==4 and all(b[4]>a[4] and b[3]/b[1]>a[3]/a[1]
                                   for a,b in zip(stats,stats[1:])), 'rarity order or CET-6 share')
    db.close()
    digest=hashlib.sha256(OUT.read_bytes()).hexdigest()
    if not verify: OUT.with_suffix('.sha256').write_bytes((digest+'\n').encode())
    require(OUT.with_suffix('.sha256').read_text().strip()==digest,'checksum mismatch')
    print('Validated all rows and %s unique sentences. SHA-256 %s'%(len(sentences)+len(shared),digest))
    print('Active cards:',sum(r[-2] for r in rows),'Context clues:',sum(bool(r[-1]) for r in rows))
    print('Readings:',len(speech),'UK and US pronunciations:',len(speech)*2)
    print('Morphology cards:',len(notes),'CET-4:',sum(rows[n[0]-1][6]==4 for n in notes),
          'CET-6:',sum(rows[n[0]-1][6]==6 for n in notes))
    print('Rarity, count, CET4, CET6, mean score:',stats)
if __name__=='__main__':
    args=argparse.ArgumentParser()
    args.add_argument('--verify',action='store_true')
    args.add_argument('--pdf')
    run(**vars(args.parse_args()))

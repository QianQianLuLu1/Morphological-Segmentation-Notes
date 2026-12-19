"""Normalize notation in the 2016 syllabus while retaining the printed forms."""
import re

SPECIAL = {'babyboom':'baby boom/babyboom','babyboomer':'baby boomer','hotdog':'hot dog/hotdog',
           'jetlag':'jet lag/jetlag','knowhow':'know-how/knowhow','oughtto':'ought to',
           'accordingto':'according to','ice-cream':'ice cream','living-room':'living room',
           'cell-phone':'cell phone','x-ray':'X-ray','air-conditioning':'air conditioning',
           'air-conditioner':'air conditioner','best-seller':'bestseller',
           'best-selling':'bestselling',"coup(d'état)":"coup/coup d'état",
           'catalog(ue)':'catalog/catalogue','cigaret(te)':'cigarette/cigaret',
           'instal(l)':'install/instal','instal(l)ation':'installation','instal(l)ment':'installment/instalment',
           'ax(e)':'axe/ax','appal(l)':'appall/appal','fulfil(l)':'fulfill/fulfil',
           'fulfil(l)ment':'fulfillment/fulfilment','distil(l)':'distill/distil',
           'enrol(l)':'enroll/enrol','enrol(l)ment':'enrollment/enrolment','skil(l)ful':'skillful/skilful',
           'sober/-re':'sober/sobre','jewel(l)ery':'jewelry/jewellery','Celsius/-cius':'Celsius/Celcius',
           'practise/-ice':'practise/practice','stor(e)y':'story/storey','connection/-xion':'connection/connexion',
           'ag(e)ing':'aging/ageing','math(ematics)':'math/mathematics','glamo(u)rous':'glamorous/glamourous',
           'humo(u)rous':'humorous/humourous','hono(u)rary':'honorary/honourary','marvel(l)ous':'marvelous/marvellous',
           'wool(l)en':'woolen/woollen','council(l)or':'councilor/councillor','counsel(l)or':'counselor/counsellor'}
def expand(raw):
    t=re.sub('[123]','',raw).replace('G','-').replace('\U001001b3',"'")
    t=SPECIAL.get(t,t)
    if '/-' in t:
        root,suffix=t.split('/-')
        t=root+'/'+root[:-len(suffix)]+suffix
    out=[]
    for s in t.split('/'):
        if '(' in s: out+= [re.sub(r'\(.*?\)','',s),re.sub('[()]','',s)]
        else: out.append(s)
    return list(dict.fromkeys(out))

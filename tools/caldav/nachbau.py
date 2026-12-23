# Nachgebauter CalDAV-Server zum Testen des Kalenders: nur im Speicher, nur erfundene Termine.
# Aufruf: python3 tools/caldav/nachbau.py 8099 (im Emulator http://10.0.2.2:8099, Anmeldung test@example.org / test); /_reset, /_set?drop=1, /_sub?p=…
import http.server,json,re,sys,base64,threading,time,urllib.parse
from xml.sax.saxutils import escape
AUTH='Basic '+base64.b64encode(b'test@example.org:test').decode()
K={'/k/privat/':['Privat',True],'/k/arbeit/':['Arbeit',True],'/k/ferien/':['Ferien',False]}
D={}; LOG=[]; M={'noetag':0,'drop':0,'delay':0,'race':0}; N=[100]
def put(p,t): N[0]+=1; D[p]=['"e%d"'%N[0],t]
def ev(uid,*z,pre=()): return '\r\n'.join(['BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Test//DE',*pre,'BEGIN:VEVENT','UID:'+uid,'DTSTAMP:20261201T100000Z',*z,'END:VEVENT','END:VCALENDAR',''])
BER=['BEGIN:VTIMEZONE','TZID:Europe/Berlin','BEGIN:STANDARD','DTSTART:20261025T030000','TZOFFSETFROM:+0200','TZOFFSETTO:+0100','END:STANDARD','END:VTIMEZONE']
def anfang():
    D.clear()
    put('/k/privat/kino.ics',ev('kino','DTSTART;TZID=Europe/Berlin:20261222T200000','DTEND;TZID=Europe/Berlin:20261222T223000','SUMMARY:Kino mit Lena','LOCATION:Zeise Kinos\\, Hamburg','X-APPLE-STRUCTURED-LOCATION;VALUE=URI;X-TITLE="Zeise Kinos":geo:53.55,9.93','DESCRIPTION:Karten an der Abendkasse\\nEinlass 19:30','SEQUENCE:2','X-EIGEN;X-A="b:c;d":bleibt','BEGIN:VALARM','UID:a1','ACTION:DISPLAY','TRIGGER:-PT15M','END:VALARM','BEGIN:VALARM','UID:a2','ACTION:DISPLAY','TRIGGER:-P1D','END:VALARM',pre=BER))
    put('/k/privat/yoga.ics',ev('yoga','DTSTART;TZID=Europe/Berlin:20261222T180000','DTEND;TZID=Europe/Berlin:20261222T190000','RRULE:FREQ=WEEKLY','SUMMARY:Yoga',pre=BER))
    put('/k/arbeit/team.ics',ev('team','DTSTART:20261222T090000Z','DTEND:20261222T100000Z','SUMMARY:Teamrunde','ORGANIZER:mailto:a@example.org','ATTENDEE;CN=B:mailto:b@example.org'))
    put('/k/privat/reise.ics',ev('reise','DTSTART;TZID=America/New_York:20261223T100000','DURATION:PT2H','SUMMARY:Anruf New York'))
    put('/k/privat/urlaub.ics',ev('urlaub','DTSTART;VALUE=DATE:20261224','DTEND;VALUE=DATE:20261227','SUMMARY:Bei den Eltern'))
    put('/k/ferien/fer.ics',ev('fer','DTSTART;VALUE=DATE:20261222','DTEND;VALUE=DATE:20261223','SUMMARY:Ferienbeginn'))
anfang()
def pruefe(p,t):
    f=[]
    if '\n' in t.replace('\r\n',''): f.append('kein CRLF')
    for z in t.split('\r\n'):
        if len(z.encode())>75: f.append('Zeile zu lang')
    u=re.sub('\r\n[ \t]','',t).split('\r\n')
    if u.count('BEGIN:VEVENT')!=1: f.append('VEVENT')
    for n in('UID','DTSTAMP','DTSTART','SUMMARY'):
        a=u.index('BEGIN:VEVENT'); tiefe=0;k=0
        for z in u[a+1:]:
            if z.startswith('BEGIN:'):tiefe+=1
            if z.startswith('END:'):tiefe-=1
            if tiefe==0 and re.match(n+'[:;]',z):k+=1
        if k!=1: f.append('%s %dx'%(n,k))
    for z in re.findall(r'^DT\w+;TZID=([^:]+):',"\n".join(u),re.M):
        if 'TZID:'+z not in u: f.append('Zone fehlt '+z)
    return f
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a): pass
    def aus(s,code,b='',**h):
        b=b.encode(); s.send_response(code)
        for k,v in h.items(): s.send_header(k.replace('_','-'),v)
        s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    def alles(s):
        n=int(s.headers.get('Content-Length') or 0); body=s.rfile.read(n).decode(); p=s.path; m=s.command
        if p.startswith('/_'):
            u=urllib.parse.urlparse(p); q=dict(urllib.parse.parse_qsl(u.query))
            if u.path=='/_reset': anfang(); LOG.clear(); [M.__setitem__(k,0) for k in M]
            elif u.path=='/_set': [M.__setitem__(k,int(v)) for k,v in q.items()]
            elif u.path=='/_put': put(q['p'],body)
            elif u.path=='/_sub': put(q['p'],D[q['p']][1].replace(q['a'],q['b']))
            elif u.path=='/_del': D.pop(q['p'],None)
            return s.aus(200,json.dumps({'d':D,'log':LOG,'m':M},ensure_ascii=False,indent=1))
        LOG.append([m,p,s.headers.get('If-Match'),s.headers.get('If-None-Match')])
        if s.headers.get('Authorization')!=AUTH: return s.aus(401)
        if M['delay']: time.sleep(M['delay'])
        r=lambda h,x:'<d:response><d:href>%s</d:href><d:propstat><d:prop>%s</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>'%(h,x)
        ms=lambda x:s.aus(207,'<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">'+x+'</d:multistatus>',Content_Type='application/xml')
        if m=='PROPFIND':
            if p=='/': return ms(r('/','<d:current-user-principal><d:href>/p/</d:href></d:current-user-principal>'))
            if p=='/p/': return ms(r('/p/','<c:calendar-home-set><d:href>/k/</d:href></c:calendar-home-set>'))
            if p=='/k/': return ms(r('/k/','<d:resourcetype><d:collection/></d:resourcetype>')+''.join(r(k,'<d:displayname>%s</d:displayname><d:resourcetype><d:collection/><c:calendar/></d:resourcetype><c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set><d:current-user-privilege-set><d:privilege><d:read/></d:privilege>%s</d:current-user-privilege-set>'%(v[0],'<d:privilege><d:write/></d:privilege>' if v[1] else '')) for k,v in K.items()))
            if p in D: return ms(r(p,'<d:getetag>%s</d:getetag>'%escape(D[p][0])))
            return s.aus(404)
        if m=='REPORT':
            def ex(t): return t.replace('RRULE:FREQ=WEEKLY\r\n','') # Server loest Serien auf; erste Folge sieht aus wie ein einzelner Termin
            return ms(''.join(r(k,'<c:calendar-data>%s</c:calendar-data>'%escape(ex(v[1]))) for k,v in D.items() if k.startswith(p)))
        kal=p[:p.rfind('/')+1]; E={} if M['noetag'] else {'ETag':D[p][0]} if p in D else {}
        if m=='GET': return s.aus(200,D[p][1],**E) if p in D else s.aus(404)
        if m in('PUT','DELETE'):
            if M['race'] and p in D: M['race']=0; put(p,D[p][1].replace('SUMMARY:','SUMMARY:!'))
            if not K.get(kal,[0,0])[1]: return s.aus(403)
            if s.headers.get('If-None-Match')=='*' and p in D: return s.aus(412)
            im=s.headers.get('If-Match')
            if im and (p not in D or im!=D[p][0]): return s.aus(412)
            if m=='DELETE':
                if p not in D: return s.aus(404)
                del D[p]; return s.aus(204)
            if not im and not s.headers.get('If-None-Match'): LOG.append(['FEHLER','PUT ohne Bedingung'])
            f=pruefe(p,body)
            if f: LOG.append(['FEHLER',f]); 
            put(p,body)
            if M['drop']: M['drop']=0; s.close_connection=True; s.connection.close(); return
            return s.aus(201)
        s.aus(405)
    do_GET=do_PUT=do_DELETE=do_PROPFIND=do_REPORT=do_POST=alles
http.server.ThreadingHTTPServer(('127.0.0.1',int(sys.argv[1])),H).serve_forever()

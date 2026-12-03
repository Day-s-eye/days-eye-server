"""공통 규칙(1단계) 준수 검사: openapi.yaml이 16개 규칙을 지키는지 규칙별로 확인"""
import sys, re, yaml
spec = yaml.safe_load(open(sys.argv[1]))
res = {}  # 규칙번호 -> [위반 목록]
def bad(n, msg): res.setdefault(n, []).append(msg)

def ref(node):
    while isinstance(node, dict) and '$ref' in node:
        cur = spec
        for p in node['$ref'].lstrip('#/').split('/'): cur = cur[p]
        node = cur
    return node
def norm(s):
    """OpenAPI 3.1 표기(type: [X, 'null'], anyOf: [ref, {type: null}])를 검사용으로 정리: 기본 타입 + nullable 표시"""
    if not isinstance(s, dict): return s
    s = dict(s)
    t = s.get('type')
    if isinstance(t, list):
        nn = [x for x in t if x != 'null']
        s['type'] = nn[0] if len(nn) == 1 else nn
        if 'null' in t: s['nullable'] = True
    for key in ('anyOf', 'oneOf'):
        subs = s.get(key)
        if isinstance(subs, list):
            nonnull = [x for x in subs if not (isinstance(x, dict) and x.get('type') == 'null')]
            if len(nonnull) == 1 and len(nonnull) < len(subs):
                rest = {k: v for k, v in s.items() if k != key}
                base = merged(nonnull[0]) if 'merged' in globals() else ref(nonnull[0])
                s = {**base, **rest, 'nullable': True}
    return s

def merged(s):
    s = norm(ref(s))
    if 'allOf' in s:
        props, req, out = {}, [], {k: v for k, v in s.items() if k != 'allOf'}
        for x in s['allOf']:
            m = merged(x); props.update(m.get('properties', {})); req += m.get('required', [])
            if 'type' in m and 'type' not in out: out['type'] = m['type']
        out['properties'] = {**props, **s.get('properties', {})}; out['required'] = req + s.get('required', [])
        return out
    return s
def walk(s, path, fn, seen=None):
    seen = seen or set(); raw = ref(s)
    if id(raw) in seen: return              # 원본 객체로 방문 여부 판단
    seen.add(id(raw)); s = merged(raw); fn(s, path)
    for k, v in (s.get('properties') or {}).items(): walk(v, f'{path}.{k}', fn, seen)
    if 'items' in s: walk(s['items'], f'{path}[]', fn, seen)

ops = [(m.upper(), p, op, item) for p, item in spec['paths'].items() for m, op in item.items() if m in ('get','post','put','patch','delete')]
gsec = spec.get('security', [])

# 1. 기본 경로
if [s['url'] for s in spec.get('servers', [])] != ['/api/v1']: bad(1, f'servers = {spec.get("servers")}')
# 2. 경로 규칙
for m, p, op, _ in ops:
    if not re.match(r'^/(auth|users|projects|books|pages|catalog|admin|health)(/|$)', p): bad(2, f'{m} {p}: 영역 접두어 아님')
    for seg in p.strip('/').split('/'):
        if seg.startswith('{'):
            if not re.fullmatch(r'\{[a-z][A-Za-z]*\}', seg): bad(2, f'{m} {p}: 경로 변수 {seg}')
        elif not re.fullmatch(r'[a-z][a-z0-9-]*', seg): bad(2, f'{m} {p}: "{seg}" kebab-case 아님')
# 3. 인증 방식
sch = spec['components'].get('securitySchemes', {}).get('bearerAuth', {})
if not (sch.get('type') == 'http' and sch.get('scheme') == 'bearer'): bad(3, 'bearerAuth 정의 이상')
if gsec != [{'bearerAuth': []}]: bad(3, '전역 security가 bearerAuth가 아님')
# 4. 권한·승인 게이트
for m, p, op, _ in ops:
    public = op.get('security', gsec) == []
    codes = set(op['responses'])
    if not public and '401' not in codes: bad(4, f'{m} {p}: 401 없음')
    if not public and not op.get('x-allow-unapproved') and '403' not in codes: bad(4, f'{m} {p}: 승인 필요인데 403 없음')
    if public and op.get('x-allow-unapproved'): bad(4, f'{m} {p}: 비회원 API에 미승인 허용 표시')
# 5. 성공 응답 최상위는 객체
for m, p, op, _ in ops:
    for st, r in op['responses'].items():
        if not str(st).startswith('2'): continue
        c = (ref(r).get('content') or {}).get('application/json')
        if c and merged(c['schema']).get('type') not in ('object', None):
            bad(5, f'{m} {p} {st}: 최상위가 {merged(c["schema"]).get("type")}')
        if c and merged(c['schema']).get('type') is None and 'properties' not in merged(c['schema']):
            bad(5, f'{m} {p} {st}: 최상위 타입 불명')
        if str(st) == '204' and ref(r).get('content'): bad(5, f'{m} {p}: 204인데 본문 있음')
# 6. 실패 응답은 ErrorResponse 계열
for m, p, op, _ in ops:
    for st, r in op['responses'].items():
        if str(st)[0] in '23': continue  # 3xx(애플 결과 전달 303)는 본문 없는 이동
        c = (ref(r).get('content') or {}).get('application/json')
        if not c: bad(6, f'{m} {p} {st}: 오류 본문 없음'); continue
        sch = ref(c['schema'])
        alts = sch.get('oneOf') or sch.get('anyOf') or [sch]
        for alt in alts:
            props = set(merged(alt).get('properties', {}))
            if not {'code', 'message', 'fields'} <= props: bad(6, f'{m} {p} {st}: code/message/fields 형식 아님')
# 7. 오류 코드 이름
for code in spec.get('x-error-codes', {}):
    if not re.fullmatch(r'[A-Z][A-Z0-9]*(_[A-Z0-9]+)*', code): bad(7, f'오류 코드 이름 {code}')
# 8. JSON 이름·id·null 규칙
resp_schemas = set()
def collect(s, path):
    for k, v in (s.get('properties') or {}).items():
        if not re.fullmatch(r'[a-z][A-Za-z0-9]*', k) and not s.get('x-db-keys') and not s.get('x-external-names'): bad(8, f'{path}.{k}: camelCase 아님')
        v2 = merged(v)
        if (k == 'id' or k.endswith('Id')) and not v2.get('x-not-entity-id') and not (v2.get('type') == 'integer' and v2.get('format') == 'int64'):
            bad(8, f'{path}.{k}: id인데 integer(int64) 아님')
def null_rule(s, path):
    props = s.get('properties') or {}
    if not props or s.get('x-db-keys'): return
    req = set(s.get('required', []))
    for k, v in props.items():
        v2 = merged(v)
        if k not in req: bad(8, f'{path}.{k}: 응답 필드인데 required 아님 (값이 없으면 null로 항상 포함해야 함)')
        if v2.get('type') == 'array' and v2.get('nullable'): bad(8, f'{path}.{k}: 배열이 null 허용 (빈 목록은 [])')
for m, p, op, item in ops:
    for prm in (item.get('parameters', []) + op.get('parameters', [])):
        prm = ref(prm)
        if not re.fullmatch(r'[a-z][A-Za-z0-9]*', prm['name']): bad(8, f'{m} {p}: 파라미터 {prm["name"]}')
        s2 = ref(prm['schema'])
        if prm['name'].endswith('Id') and not (s2.get('type') == 'integer' and s2.get('format') == 'int64'): bad(8, f'{m} {p}: {prm["name"]} int64 아님')
    rb = op.get('requestBody')
    if rb:
        for ct, c in rb['content'].items(): walk(c['schema'], f'{m} {p} 요청', collect)
    for st, r in op['responses'].items():
        c = (ref(r).get('content') or {}).get('application/json')
        if c:
            walk(c['schema'], f'{m} {p} {st}', collect)
            if str(st).startswith('2'): walk(c['schema'], f'{m} {p} {st}', null_rule)
# 9. 시각 형식
ISO = re.compile(r'^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?([+-]\d{2}:\d{2}|Z)$')
def time_rule(s, path):
    for k, v in (s.get('properties') or {}).items():
        v2 = merged(v)
        if k.endswith('At') and v2.get('format') != 'date-time': bad(9, f'{path}.{k}: date-time 형식 아님')
def scan_examples(node, path=''):
    if isinstance(node, dict):
        for k, v in node.items():
            if isinstance(v, str) and k.endswith('At') and not ISO.match(v): bad(9, f'예시 {path}.{k}={v}: 시간대 포함 ISO-8601 아님')
            scan_examples(v, f'{path}.{k}')
    elif isinstance(node, list):
        for x in node: scan_examples(x, path)
for name, s in spec['components']['schemas'].items(): walk(s, name, time_rule)
scan_examples(spec['paths'], 'paths'); scan_examples(spec['components'], 'components')
# 10. 목록 페이징
for m, p, op, item in ops:
    names = [ref(x)['name'] for x in op.get('parameters', [])]
    if 'page' in names or 'size' in names:
        c = ref(op['responses']['200'])['content']['application/json']
        props = set(merged(c['schema']).get('properties', {}))
        if not {'items', 'page', 'size', 'totalCount'} <= props: bad(10, f'{m} {p}: 목록 응답에 items/page/size/totalCount 없음')
# 11. 파일 업로드
def has_binary(s):
    found = []
    walk(s, '', lambda x, pth: found.append(1) if x.get('format') == 'binary' else None)
    return bool(found)
for m, p, op, _ in ops:
    rb = op.get('requestBody')
    if not rb: continue
    for ct, c in rb['content'].items():
        if has_binary(c['schema']) and ct != 'multipart/form-data': bad(11, f'{m} {p}: 파일인데 multipart 아님')
        if ct == 'multipart/form-data' and 'jpg' not in (op.get('description', '') + str(merged(c['schema']))): bad(11, f'{m} {p}: 허용 형식(jpg/png) 설명 없음')
# 12. 이미지 URL
def url_rule(s, path):
    for k, v in (s.get('properties') or {}).items():
        if k.endswith('Url') and merged(v).get('format') != 'uri': bad(12, f'{path}.{k}: format uri 아님')
for name, s in spec['components']['schemas'].items(): walk(s, name, url_rule)
# 13. PATCH는 부분 수정
for m, p, op, _ in ops:
    if m != 'PATCH': continue
    c = (op.get('requestBody') or {}).get('content', {}).get('application/json')
    if c and merged(c['schema']).get('required'): bad(13, f'{m} {p}: PATCH인데 필수 필드 {merged(c["schema"])["required"]} (부분 수정 아님)')
# 14. 동시 수정 충돌
for m, p, op, _ in ops:
    c = (op.get('requestBody') or {}).get('content', {}).get('application/json')
    if c and 'baseVersion' in merged(c['schema']).get('properties', {}) and '409' not in op['responses']:
        bad(14, f'{m} {p}: baseVersion이 있는데 409 없음')
# 15. 상태는 수정 API로 못 바꿈
for m, p, op, _ in ops:
    if m not in ('PATCH', 'PUT'): continue
    c = (op.get('requestBody') or {}).get('content', {}).get('application/json')
    if c and 'status' in merged(c['schema']).get('properties', {}): bad(15, f'{m} {p}: 수정 요청에 status 포함')
# 16. 워커 API 없음
for m, p, op, _ in ops:
    if p.startswith('/worker'): bad(16, f'{m} {p}: 워커 API')

TITLES = {1:'기본 경로',2:'경로 규칙',3:'인증 방식',4:'권한·승인 게이트',5:'성공 응답 최상위 객체',6:'실패 응답 형식',7:'오류 코드 이름',
          8:'JSON 이름·id·null',9:'시각 형식',10:'목록 페이징',11:'파일 업로드',12:'이미지 URL',13:'PATCH는 부분 수정',14:'동시 수정 충돌',15:'상태 변경 제한',16:'워커 API 없음'}
print(f'검사 대상: 엔드포인트 {len(ops)}개')
for n in range(1, 17):
    v = res.get(n, [])
    print(f'{"✓" if not v else "✗"} {n:2}. {TITLES[n]}' + (f'  ({len(v)}건)' if v else ''))
    for x in v[:40]: print(f'      - {x}')
# 추가 검사: 설명 문장 안에 적힌 "메서드 경로"가 실제 명세에 있는지 (바뀐 API가 설명에 옛 모습으로 남는 것 방지)
ref_bad = []
def texts(node, path=''):
    if isinstance(node, dict):
        for k, v in node.items():
            if k in ('description', 'summary') and isinstance(v, str): yield path, v
            else: yield from texts(v, f'{path}.{k}')
    elif isinstance(node, list):
        for x in node: yield from texts(x, path)
real = {(m.upper(), p) for p, item in spec['paths'].items() for m in item if m in ('get','post','put','patch','delete')}
pat = re.compile(r'\b(GET|POST|PUT|PATCH|DELETE) (/[A-Za-z0-9_{}/.-]*[A-Za-z0-9_}])')
for where, t in texts(spec):
    for m, pth in pat.findall(t):
        if (m, pth) not in real: ref_bad.append(f'{where or "info"}: "{m} {pth}"가 명세에 없음')
print(f'{"✓" if not ref_bad else "✗"} 추가. 설명 속 API 참조' + (f'  ({len(ref_bad)}건)' if ref_bad else ''))
for x in ref_bad: print(f'      - {x}')
if ref_bad: sys.exit(1)
sys.exit(1 if res else 0)

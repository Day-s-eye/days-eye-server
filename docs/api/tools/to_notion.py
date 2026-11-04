"""openapi.yaml + endpoints.yaml → 노션용 파일 (간결 버전)
- notion/pages/<Name>.md  : API별 상세 페이지. 코드 블록 주석은 영어로 최소한만
- notion/D_paste_as_table.md, notion/api_database.csv : 노션 표
- notion/ALL_APIS.md : 공통 규칙 + 오류 코드 + 전체 목록 + 상세를 한 문서로
명세가 바뀌면 다시 실행해서 새로 만든다. 노션 쪽을 손으로 고치지 않는다."""
import sys, os, csv, yaml

spec = yaml.safe_load(open(sys.argv[1])); ep = yaml.safe_load(open(sys.argv[2])); out = sys.argv[3]
base = spec['servers'][0]['url']; codes = spec.get('x-error-codes', {}); SCH = spec['components']['schemas']
CLIENT = {'APP': 'APP', 'WEB': 'WEB'}

# 공통 부품(문자열 규칙)의 형식 주석
COMP_HINT = {'LoginId': 'a-z, 0-9', 'Password': 'letters, digits, symbols'}

# 이름만 보고는 뜻이 모호한 필드에만 붙이는 짧은 영어 주석
HINT = {
    'accessTokenExpiresIn': 'seconds', 'refreshTokenExpiresIn': 'seconds', 'expiresIn': 'seconds',
    'percent': '0-100', 'confidence': '0-1', 'seq': 'capture order',
    'url': 'presigned, 5 min', 'thumbUrl': 'presigned, 5 min', 'coverUrl': 'presigned, 5 min', 'downloadUrl': 'presigned, 5 min',
    'baseVersion': 'version you started editing from', 'bookFileVersion': 'version you reviewed',
    'signupToken': 'valid 10 min', 'maskedLoginId': 'e.g. hon****', 'updatedSince': 'returns changed pages only',
    'serverTime': 'send as updatedSince next time', 'detectedPageNo': 'printed page number',
    'processing': 'job in progress or last failed', 'latestText': 'use its version as baseVersion',
    'prevPageId': 'previous page by seq', 'nextPageId': 'next page by seq',
}

def ref(node):
    while isinstance(node, dict) and '$ref' in node:
        cur = spec
        for p in node['$ref'].lstrip('#/').split('/'): cur = cur[p]
        node = cur
    return node

def ref_name(node):
    """$ref, anyOf[$ref, null], array of $ref 에서 컴포넌트 이름을 꺼낸다"""
    if not isinstance(node, dict): return None, False
    if '$ref' in node: return node['$ref'].split('/')[-1], False
    for key in ('anyOf', 'oneOf'):
        subs = node.get(key) or []
        refs = [s for s in subs if isinstance(s, dict) and '$ref' in s]
        if len(refs) == 1 and len(subs) == 2 and any(s.get('type') == 'null' for s in subs if isinstance(s, dict)):
            return refs[0]['$ref'].split('/')[-1], True
    return None, False

def norm(s):
    s = dict(ref(s)) if isinstance(s, dict) else s
    if not isinstance(s, dict): return s
    t = s.get('type')
    if isinstance(t, list):
        s['type'] = [x for x in t if x != 'null'][0]; s['nullable'] = 'null' in t
    if 'allOf' in s:
        props, req = {}, []
        for x in s['allOf']:
            m = norm(x); props.update(m.get('properties', {})); req += m.get('required', [])
            if 'type' in m: s.setdefault('type', m['type'])
        s['properties'] = {**props, **s.get('properties', {})}; s['required'] = req + s.get('required', [])
    return s

def inline_fields(c):
    return ', '.join(f'"{k}": {scalar_type(norm(v))}' + (' | null' if norm(v).get('nullable') else '') for k, v in c['properties'].items())

def is_small(name):
    """필드 3개 이하, 전부 단순 타입, 한 줄로 써도 짧으면 이름 대신 펼쳐서 보여준다"""
    c = norm(SCH[name]); props = c.get('properties') or {}
    simple = 0 < len(props) <= 3 and all(norm(p).get('type') in ('string', 'integer', 'number', 'boolean') and not ref_name(p)[0] for p in props.values())
    return simple and len(inline_fields(c)) <= 50

def jlit(v):
    if isinstance(v, bool): return 'true' if v else 'false'
    if isinstance(v, (int, float)): return str(v)
    return f'"{v}"'

def scalar_type(s):
    t, f = s.get('type'), s.get('format')
    if 'enum' in s:
        vals = [v for v in s['enum'] if v is not None]
        return ' | '.join(jlit(v) for v in vals)
    return {'integer': 'number', 'number': 'number', 'boolean': 'boolean'}.get(t) or \
        {'date-time': 'string(datetime)', 'date': 'string(date)', 'uri': 'string(url)', 'binary': 'file', 'email': 'string(email)'}.get(f, t or 'any')

def comment(name, s, required, is_request):
    bits = []
    if is_request and not required: bits.append('optional')
    if 'minLength' in s and 'maxLength' in s and s['minLength'] > 1: bits.append(f'{s["minLength"]}-{s["maxLength"]} chars')
    elif 'maxLength' in s and is_request: bits.append(f'max {s["maxLength"]}')
    if 'minimum' in s and 'maximum' in s and name not in HINT: bits.append(f'{s["minimum"]}-{s["maximum"]}')
    if name in HINT: bits.append(HINT[name])
    return f'  // {", ".join(bits)}' if bits else ''

def type_expr(name, p, used, depth, is_request):
    """한 필드의 타입 표현. 큰 객체·상태값은 이름으로, 작은 객체는 펼쳐서"""
    rn, nullable_ref = ref_name(p)
    if rn and not norm(SCH[rn]).get('properties') and 'enum' not in norm(SCH[rn]):
        return scalar_type(norm(SCH[rn])) + (' | null' if nullable_ref or norm(SCH[rn]).get('nullable') else ''), []
    if rn:
        c = norm(SCH[rn])
        if is_small(rn):
            return '{ ' + inline_fields(c) + ' }' + (' | null' if nullable_ref else ''), []
        used.append(rn)
        return rn + (' | null' if nullable_ref else ''), []
    s = norm(p)
    nul = ' | null' if s.get('nullable') else ''
    if s.get('type') == 'array':
        it = s.get('items', {})
        irn, _ = ref_name(it)
        if irn:
            if is_small(irn): t, _ = type_expr(name, it, used, depth, is_request); return f'({t})[]{nul}', []
            used.append(irn); return f'{irn}[]{nul}', []
        inner = scalar_type(norm(it))
        return (f'({inner})[]' if '|' in inner else f'{inner}[]') + nul, []
    if s.get('type') == 'object' and s.get('properties'):
        return None, render_lines(s, depth + 1, used, is_request)
    return scalar_type(s) + nul, []

def render_lines(s, depth, used, is_request):
    s = norm(s); pad = '  ' * depth; lines = []; req = set(s.get('required', []))
    for k, p in (s.get('properties') or {}).items():
        t, nested = type_expr(k, p, used, depth, is_request)
        cm = comment(k, norm(p), k in req, is_request)
        rn0, _ = ref_name(p)
        if is_request and rn0 in COMP_HINT: cm = (cm + ', ' if cm else '  // ') + COMP_HINT[rn0]
        if nested:
            nul = ' | null' if norm(p).get('nullable') else ''
            lines.append(f'{pad}"{k}": {{' + cm); lines += nested; lines.append(f'{pad}}}{nul},')
        else:
            lines.append(f'{pad}"{k}": {t},' + cm)
    return lines

def block(s, used, is_request=False):
    return ['```json', '{'] + render_lines(s, 1, used, is_request) + ['}', '```']

def types_section(used):
    """본문에서 이름으로만 쓴 타입을 페이지 아래에서 한 번씩 정의"""
    out_, seen, queue = [], set(), list(dict.fromkeys(used))
    while queue:
        n = queue.pop(0)
        if n in seen: continue
        seen.add(n); c = norm(SCH[n])
        if 'enum' in c:
            vals = [v for v in c['enum'] if v is not None]
            if len(vals) <= 4: out_.append(f'{n} = {scalar_type(c)}')
            else: out_ += [f'{n} ='] + [f'  | {jlit(v)}' for v in vals]
        else:
            more = []
            body = render_lines(c, 1, more, False)
            out_ += [f'{n} {{'] + body + ['}']
            queue += [m for m in more if m not in seen]
        out_.append('')
    return (['', '## Types', '```'] + out_[:-1] + ['```']) if out_ else []

def errors(op):
    rows_ = {}
    for st, r in op['responses'].items():
        if str(st).startswith('2'): continue
        shared = isinstance(r, dict) and '$ref' in r
        r = ref(r); c = (r.get('content') or {}).get('application/json') or {}
        exs = [c['example']] if 'example' in c else [ref(e).get('value') for e in (c.get('examples') or {}).values()]
        for e in exs:
            if not isinstance(e, dict) or 'code' not in e: continue
            why = '' if shared else '; '.join(f['reason'] for f in (e.get('fields') or []))
            rows_.setdefault(str(st), []).append((e['code'], why))
    lines = ['| Status | Code | 설명 |', '| --- | --- | --- |']
    for st, items in rows_.items():
        seen_codes = list(dict.fromkeys(c for c, _ in items))
        if len(seen_codes) > 1 and all(not w for _, w in items) and st in ('401', '403'):
            lines.append(f'| {st} | {", ".join(seen_codes)} | 인증·권한 공통 |'); continue
        for code in seen_codes:
            whys = [w for c, w in items if c == code and w]
            msg = codes.get(code, {}).get('message', '')
            lines.append(f'| {st} | {code} | {msg}' + (f' ({" / ".join(dict.fromkeys(whys))})' if whys else '') + ' |')
    return lines

def memo(op):
    items, cur = [], ''
    for l in str(op.get('description', '')).strip().split('\n'):
        l = l.strip()
        if not l: continue
        if l.startswith('- '):
            if cur: items.append(cur)
            cur = l[2:]; continue
        if cur and cur.endswith(('.', '다', ')', ':')): items.append(cur); cur = l
        else: cur = (cur + ' ' + l).strip() if cur else l
    if cur: items.append(cur)
    return ['', '## Memo'] + [f'- {x}' for x in items] if items else []

os.makedirs(f'{out}/pages', exist_ok=True)
rows = []
for g in ep['groups']:
    for e in g['endpoints']:
        method, path = e['method'], e['path']
        op = (spec['paths'].get(path) or {}).get(method.lower())
        auth = ', '.join(str(e['auth']).split(','))
        clients = ', '.join(CLIENT[c] for c in e['clients'])
        rows.append({'Name': e['name'], 'Method': method, 'URL Patterns': base + path, 'Auth': auth, '웹/앱': clients,
                     'Description': e['desc'], '그룹': g['name'], '요구사항': ', '.join(map(str, e['reqs'])),
                     '작성': 'Yes' if op else 'No', '검토': 'No', '구현': 'No', '비고': ''})
        md = [f'# {e["name"]}', '', f'`{method} {base}{path}`', '', e['desc'], '',
              f'- **Auth**: {auth}', f'- **Client**: {clients}', f'- **Requirements**: {", ".join(map(str, e["reqs"]))}']
        if not op:
            md += ['', '> 상세 작성 전입니다.']; open(f'{out}/pages/{e["name"]}.md', 'w').write('\n'.join(md) + '\n'); continue
        used = []
        params = [ref(p) for p in (spec['paths'][path].get('parameters', []) + op.get('parameters', []))]
        for title, where in (('URL Params', 'path'), ('Query Strings', 'query')):
            ps = [p for p in params if p['in'] == where]
            md += ['', f'## {title}']
            if not ps: md.append('None'); continue
            for p in ps:
                t, _ = type_expr(p['name'], p['schema'], used, 0, True)
                s2 = norm(p['schema']); extra = []
                if 'default' in s2: extra.append(f'default {s2["default"]}')
                if p['name'] in HINT: extra.append(HINT[p['name']])
                md.append(f'- `{p["name"]}`: {t}' + (f' ({", ".join(extra)})' if extra else ''))
        md += ['', '## Body']
        rb = op.get('requestBody')
        if rb:
            ct, c = next(iter(rb['content'].items()))
            if ct != 'application/json': md.append(f'`{ct}`')
            md += block(c['schema'], used, True)
        else: md.append('None')
        md += ['', '## Success Response']
        for st, r in op['responses'].items():
            if not str(st).startswith('2'): continue
            r = ref(r); c = (r.get('content') or {}).get('application/json')
            md.append(f'**{st}** {r.get("description", "")}')
            if c:
                rn, _ = ref_name(c['schema'])
                target = SCH[rn] if rn else c['schema']
                md += block(target, used)
        md += ['', '## Error Response'] + errors(op)
        md += memo(op)
        md += types_section(used)
        open(f'{out}/pages/{e["name"]}.md', 'w').write('\n'.join(md) + '\n')

with open(f'{out}/api_database.csv', 'w', newline='', encoding='utf-8') as f:
    w = csv.DictWriter(f, fieldnames=list(rows[0].keys()), lineterminator='\n'); w.writeheader(); w.writerows(rows)
order = list(rows[0].keys())
tbl = ['| ' + ' | '.join(order) + ' |', '|' + ' --- |' * len(order)]
tbl += ['| ' + ' | '.join(str(r[k]).replace('|', '\\|') for k in order) + ' |' for r in rows]
open(f'{out}/D_paste_as_table.md', 'w', encoding='utf-8').write('\n'.join(tbl) + '\n')

def shift(text, n):
    res, code = [], False
    for line in text.split('\n'):
        if line.startswith('```'): code = not code
        res.append(('#' * n + line) if (not code and line.startswith('#')) else line)
    return '\n'.join(res)
doc = [f'# {spec["info"]["title"]} 명세 v{spec["info"]["version"]} (전체 {len(rows)}개)', '',
       f'- 형식: OpenAPI {spec["openapi"]} / 기본 경로: `{base}`',
       '- openapi.yaml에서 자동 생성된 문서. 직접 고치지 말고 명세를 고친 뒤 다시 생성할 것', '']
desc = str(spec['info'].get('description', ''))
doc += ['## 1. 공통 규칙', '', desc[desc.find('## 공통 규칙'):].replace('## 공통 규칙', '').strip(), '']
doc += ['## 2. 오류 코드', '', '| Status | Code | 메시지 |', '| --- | --- | --- |'] + [f'| {v["status"]} | {k} | {v["message"]} |' for k, v in codes.items()]
doc += ['', '## 3. 전체 목록', '']
groups = list(dict.fromkeys(r['그룹'] for r in rows))
for gname in groups:
    grs = [r for r in rows if r['그룹'] == gname]
    doc += [f'### {gname} ({len(grs)}개)', '', '| Name | Method | Path | Auth | Client | 설명 |', '| --- | --- | --- | --- | --- | --- |']
    doc += [f'| {r["Name"]} | {r["Method"]} | `{r["URL Patterns"]}` | {r["Auth"]} | {r["웹/앱"]} | {r["Description"]} |' for r in grs] + ['']
doc += ['## 4. 상세', '']
for gname in groups:
    doc += [f'### {gname}', '']
    for r in [r for r in rows if r['그룹'] == gname]:
        doc += [shift(open(f'{out}/pages/{r["Name"]}.md').read(), 3).strip(), '', '---', '']
open(f'{out}/ALL_APIS.md', 'w', encoding='utf-8').write('\n'.join(doc) + '\n')
print(f'노션 파일 생성: 표 {len(rows)}행, 상세 페이지 {len(rows)}개, ALL_APIS.md')

# 자체 점검
import glob, re
problems = []
for f in glob.glob(f'{out}/pages/*.md'):
    t = open(f).read()
    for m in re.finditer(r'^(\w+) \{\n\}', t, re.M): problems.append(f'{os.path.basename(f)}: 빈 타입 정의 {m.group(1)}')
    for m in re.finditer(r'"(True|False|None)"', t): problems.append(f'{os.path.basename(f)}: 잘못된 값 표기 {m.group(0)}')
if problems:
    print('변환 결과 점검 실패:'); [print('  -', x) for x in problems]; sys.exit(1)
print('변환 결과 점검 통과 (빈 타입 정의 0, 잘못된 값 표기 0)')

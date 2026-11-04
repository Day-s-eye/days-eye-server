"""API 명세 검사: ERD 대조, 오류 코드, 요구사항, 인증 규칙.
사용법: python3 check_api.py openapi.yaml dbschema.json [검사할 요구사항들, 쉼표 구분]"""
import sys, json, yaml

spec = yaml.safe_load(open(sys.argv[1]))
db = json.load(open(sys.argv[2]))
expected_reqs = sys.argv[3].split(',') if len(sys.argv) > 3 else []
errors, warns, oks = [], [], []
catalog = spec.get('x-error-codes', {})

def resolve(node):
    while isinstance(node, dict) and '$ref' in node:
        cur = spec
        for part in node['$ref'].lstrip('#/').split('/'):
            cur = cur[part]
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
                base = norm(resolve(nonnull[0]))
                s = {**base, **rest, 'nullable': True}
    return s

# 1. x-db 대조: 컬럼 존재, 길이, enum, NULL
def walk_schema(name, sch, seen=None):
    seen = seen or set()
    raw = resolve(sch)                      # 원본 객체로 방문 여부를 판단 (임시 객체 주소는 재사용될 수 있음)
    if not isinstance(raw, dict) or id(raw) in seen: return
    seen.add(id(raw))
    sch = norm(raw)
    if 'x-db' in sch:
        check_db(name, sch)
    if 'x-db-keys' in sch:
        checked_keys.append(name)
        tbl, col = sch['x-db-keys'].split('.')
        dbenum = set((db.get(tbl, {}).get(col) or {}).get('enum') or [])
        keys = set((sch.get('properties') or {}).keys())
        if keys != dbenum:
            errors.append(f'[ERD] {name}: 상태별 키 불일치 API={sorted(keys)} DB={sorted(dbenum)}')
    for k, v in (sch.get('properties') or {}).items():
        walk_schema(f'{name}.{k}', v, seen)
    if 'items' in sch: walk_schema(f'{name}[]', sch['items'], seen)
    for key in ('allOf', 'oneOf', 'anyOf'):
        for sub in sch.get(key, []):
            if isinstance(sub, dict) and sub.get('type') == 'null': continue
            walk_schema(name, sub, seen)

checked_db = 0
checked_keys = []
def check_db(name, sch):
    global checked_db
    checked_db += 1
    tbl, col = sch['x-db'].split('.')
    if tbl not in db or col not in db[tbl]:
        errors.append(f'[ERD] {name}: {sch["x-db"]} 컬럼이 ERD에 없음'); return
    c = db[tbl][col]
    ml = sch.get('maxLength')
    if c['maxLength'] and ml and ml > c['maxLength']:
        errors.append(f'[ERD] {name}: API maxLength {ml} > DB {c["type"]}')
    if c['maxLength'] and sch.get('type') == 'string' and not ml and 'enum' not in sch and sch.get('format') != 'date-time':
        warns.append(f'[ERD] {name}: DB는 {c["type"]}인데 API에 maxLength 없음')
    if c['enum'] and 'enum' in sch:
        api = {v for v in sch['enum'] if v is not None}
        if sch.get('x-db-enum-subset'):
            if not api <= set(c['enum']):
                errors.append(f'[ERD] {name}: DB에 없는 값 {sorted(api - set(c["enum"]))} (DB={c["enum"]})')
        elif api != set(c['enum']):
            errors.append(f'[ERD] {name}: enum 불일치 API={sorted(api)} DB={c["enum"]}')
    if c['enum'] and 'enum' not in sch and sch.get('type') == 'string':
        warns.append(f'[ERD] {name}: DB는 enum({c["enum"]})인데 API에 enum 없음')

for sname, sch in spec['components']['schemas'].items():
    walk_schema(sname, sch)
for pname, prm in spec['components'].get('parameters', {}).items():
    walk_schema(f'param:{pname}', prm.get('schema', {}))
for path, item in spec['paths'].items():
    for method, op in item.items():
        if not isinstance(op, dict): continue
        for prm in op.get('parameters', []) if method != 'parameters' else []:
            prm = resolve(prm)
            walk_schema(f'{method.upper()} {path} ?{prm["name"]}', prm.get('schema', {}))

# 2. 오류 코드: 예시의 code가 목록에 있고, HTTP 상태와 일치하는지
def examples_of(content):
    out = []
    if 'example' in content: out.append(content['example'])
    for ex in (content.get('examples') or {}).values(): out.append(resolve(ex).get('value'))
    return out

ops, used_codes = [], set()
for path, item in spec['paths'].items():
    for method, op in item.items():
        if method not in ('get', 'post', 'put', 'patch', 'delete'): continue
        ops.append((method.upper(), path, op))
        for status, resp in op.get('responses', {}).items():
            resp = resolve(resp)
            content = (resp.get('content') or {}).get('application/json')
            if not content or not str(status).startswith(('4', '5')): continue
            for ex in examples_of(content):
                code = (ex or {}).get('code')
                used_codes.add(code)
                if code not in catalog:
                    errors.append(f'[오류코드] {method.upper()} {path} {status}: {code} 가 목록에 없음')
                elif str(catalog[code]['status']) != str(status):
                    errors.append(f'[오류코드] {method.upper()} {path}: {code}는 {catalog[code]["status"]}인데 {status} 응답에 있음')
                elif ex.get('message') != catalog[code]['message']:
                    warns.append(f'[오류코드] {method.upper()} {path}: {code} 메시지가 목록과 다름')

# 3. 인증·승인 규칙
global_sec = spec.get('security', [])
for m, p, op in ops:
    public = op.get('security', global_sec) == []
    codes = set(op.get('responses', {}).keys())
    if not op.get('x-requirements'):
        errors.append(f'[요구사항] {m} {p}: x-requirements 없음')
    if not public and '401' not in codes:
        errors.append(f'[인증] {m} {p}: 로그인 필요한 API인데 401 응답 없음')
    if not public and not op.get('x-allow-unapproved') and '403' not in codes:
        errors.append(f'[인증] {m} {p}: 승인 필요한 API인데 403 응답 없음')

ids = [op.get('operationId') for _, _, op in ops]
for d in {i for i in ids if ids.count(i) > 1}:
    errors.append(f'[명세] operationId 중복: {d}')

# 4. 요구사항 커버리지
covered = {}
for m, p, op in ops:
    for r in op.get('x-requirements', []): covered.setdefault(r, []).append(f'{m} {p}')
missing = [r for r in expected_reqs if r not in covered]

print(f'엔드포인트 {len(ops)}개 / ERD 대조 필드 {checked_db}개 / 상태별 키 검사 {len(checked_keys)}개 / 사용한 오류 코드 {len(used_codes)}개')
print('\n[요구사항 커버리지]')
for r in expected_reqs:
    print(f'  {r}: ' + (', '.join(covered[r]) if r in covered else '❌ 없음'))
unused = sorted(set(catalog) - used_codes)
if unused: print(f'\n[참고] 목록에 있지만 아직 안 쓴 오류 코드: {", ".join(unused)}')
print(f'\n오류 {len(errors)}건')
for e in errors: print('  ✗', e)
print(f'경고 {len(warns)}건')
for w in warns: print('  △', w)
sys.exit(1 if errors or missing else 0)

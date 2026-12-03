"""2단계 엔드포인트 목록 검사: 요구사항 커버리지, 경로 규칙, 중복, 권한 표기, openapi.yaml과의 일치"""
import sys, re, yaml
ep = yaml.safe_load(open(sys.argv[1]))
oas = yaml.safe_load(open(sys.argv[2])) if len(sys.argv) > 2 else None

# 명세서(요구사항명세서 v1.0)에서 서버 API가 필요한 요구사항 목록
EXPECTED = [f'SVR-{i:03d}' for i in range(1, 22)] + [f'APP-{i:03d}' for i in range(1, 10)] + [f'WEB-{i:03d}' for i in range(1, 17)]
PREFIXES = ['/auth', '/users', '/projects', '/books', '/pages', '/catalog', '/admin', '/health']
AUTHS = {'NONE', 'LOGIN', 'APPROVED', 'PRODUCER', 'ADMIN'}
errors, rows = [], []
for g in ep['groups']:
    for e in g['endpoints']:
        rows.append((g['name'], e))

seen, names, covered = set(), set(), {}
ALLOWED_KEYS = {'name', 'method', 'path', 'auth', 'clients', 'desc', 'reqs'}
for gname, e in rows:
    extra = set(e) - ALLOWED_KEYS
    if extra: errors.append(f'[형식] {e.get("name")}: 알 수 없는 항목 {sorted(map(str, extra))} (설명에 쉼표가 있으면 따옴표로 감쌀 것)')
    key = (e['method'], e['path']); tag = f"{e['method']} {e['path']}"
    if key in seen: errors.append(f'[중복] {tag}')
    seen.add(key)
    if e['name'] in names: errors.append(f'[중복] 이름 {e["name"]}')
    names.add(e['name'])
    if not any(e['path'] == p or e['path'].startswith(p + '/') for p in PREFIXES):
        errors.append(f'[경로] {tag}: 영역 접두어({", ".join(PREFIXES)})로 시작하지 않음')
    for seg in e['path'].strip('/').split('/'):
        if seg.startswith('{'):
            if not re.fullmatch(r'\{[a-z][A-Za-z]*\}', seg): errors.append(f'[경로] {tag}: 경로 변수 {seg} 이름 규칙 위반 (camelCase)')
        elif not re.fullmatch(r'[a-z][a-z0-9-]*', seg): errors.append(f'[경로] {tag}: 경로 조각 "{seg}"가 kebab-case 아님')
    if e['path'].endswith('/'): errors.append(f'[경로] {tag}: 끝에 / 있음')
    if e['method'] == 'GET' and any(w in e['path'] for w in ['/create', '/delete', '/update']):
        errors.append(f'[경로] {tag}: GET에 변경 동작 이름')
    for a in str(e['auth']).split(','):
        if a not in AUTHS: errors.append(f'[권한] {tag}: 알 수 없는 권한 {a}')
    if not set(e['clients']) <= {'APP', 'WEB'}: errors.append(f'[사용처] {tag}: {e["clients"]}')
    if not e.get('reqs'): errors.append(f'[요구사항] {tag}: 연결된 요구사항 없음')
    for r in e.get('reqs', []):
        if not re.fullmatch(r'(SVR|APP|WEB|INF|AI)-\d{3}|\d+(\.\d+)+', str(r)): errors.append(f'[요구사항] {tag}: 형식 이상 {r}')
        covered.setdefault(str(r), []).append(tag)

not_api = {k.split('-quality')[0].split('-settings')[0].split('-preview')[0] for k in (ep.get('not_api') or {})}
missing = [r for r in EXPECTED if r not in covered and r not in not_api]

# openapi.yaml과 비교 (3단계부터 의미 있음)
diff = []
if oas:
    oas_ops = {(m.upper(), p) for p, item in (oas.get('paths') or {}).items() for m in item if m in ('get','post','put','patch','delete')}
    extra = oas_ops - seen
    for m, p in sorted(extra): diff.append(f'[불일치] 명세에는 있는데 목록에 없음: {m} {p}')
    listed = {(e['method'], e['path']): e for _, e in rows}
    gsec = oas.get('security', [])
    for p, item in (oas.get('paths') or {}).items():
        for m, op in item.items():
            if m not in ('get','post','put','patch','delete'): continue
            e = listed.get((m.upper(), p))
            if not e: continue
            if op.get('operationId') != e['name']:
                diff.append(f'[불일치] {m.upper()} {p}: 이름 목록={e["name"]} 명세={op.get("operationId")}')
            public = op.get('security', gsec) == []
            if (e['auth'] == 'NONE') != public:
                diff.append(f'[불일치] {m.upper()} {p}: 권한 목록={e["auth"]}인데 명세는 {"인증 없음" if public else "인증 필요"}')
            if (e['auth'] == 'LOGIN') != bool(op.get('x-allow-unapproved')):
                diff.append(f'[불일치] {m.upper()} {p}: 미승인 허용 여부가 목록({e["auth"]})과 다름')
            if sorted(op.get('x-requirements', [])) and not set(op['x-requirements']) <= set(map(str, e['reqs'])) | {'SVR-017'}:
                diff.append(f'[불일치] {m.upper()} {p}: 요구사항 목록={e["reqs"]} 명세={op["x-requirements"]}')

by_group = {}
for g, e in rows: by_group[g] = by_group.get(g, 0) + 1
print(f'엔드포인트 {len(rows)}개: ' + ', '.join(f'{g} {n}' for g, n in by_group.items()))
print(f'요구사항 {len(EXPECTED)}개 중 API 연결 {sum(1 for r in EXPECTED if r in covered)}개, API 아님(사유 기록) {sum(1 for r in EXPECTED if r not in covered and r in not_api)}개, 누락 {len(missing)}개')
if missing: print('  누락:', ', '.join(missing))
if oas:
    done = sum(1 for item in (oas.get('paths') or {}).values() for m in item if m in ('get','post','put','patch','delete'))
    print(f'상세 작성 진행: {done} / {len(rows)}개')
print(f'오류 {len(errors) + len(diff)}건')
for x in errors + diff: print('  ✗', x)
sys.exit(1 if errors or missing or diff else 0)

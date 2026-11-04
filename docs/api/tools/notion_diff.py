"""Notion 내보내기 ↔ 저장소 생성본(docs/api/notion) 비교 → Notion에서 고칠 행 목록
사용: Notion API 데이터베이스를 "Markdown & CSV, 하위 페이지 포함"으로 내보내 api_notion/에 풀고
      npm run api:notion  (저장소 생성본을 최신으로)
      npm run api:notion-diff
원본은 저장소다. Notion에만 있는 내용이 나오면 openapi.yaml·endpoints.yaml로 옮길지 먼저 정한다."""
import csv, difflib, glob, os, re, sys, unicodedata

exp, gen = sys.argv[1], sys.argv[2]
nfc = lambda s: unicodedata.normalize('NFC', s)  # macOS 파일 이름은 한글이 분리(NFD)되어 있을 수 있음

csvs = [p for p in glob.glob(f'{exp}/**/*_all.csv', recursive=True)]
if not csvs:
    sys.exit(f'{exp}/ 아래에서 Notion 내보내기(*_all.csv)를 찾지 못했습니다')
db_csv = csvs[0]
pages_dir = db_csv[:-len('_all.csv')].rsplit(' ', 1)[0]  # "API 명세 <id>_all.csv" → "API 명세" 폴더


def load(path):
    with open(path, encoding='utf-8-sig') as f:
        return {nfc(r['Name']): {nfc(k): nfc(v or '') for k, v in r.items()} for r in csv.DictReader(f) if r.get('Name')}


N, G = load(db_csv), load(f'{gen}/api_database.csv')
CLIENT = {'APP': '앱', 'WEB': '웹'}
GROUP = {'인증': 'Auth', '사용자': 'User', '프로젝트': 'Project', '페이지': 'Page', '검수': 'Review',
         '제작': 'Production', '공통': 'Common', '관리자': 'Admin'}
items = lambda s: {x.strip() for x in s.split(',') if x.strip()}

print(f'== 행: Notion {len(N)}개 / 저장소 {len(G)}개')
for name in sorted(set(G) - set(N)): print(f'  + Notion에 추가할 행: {name}')
for name in sorted(set(N) - set(G)): print(f'  - 저장소에 없는 행 (삭제 또는 이름 확인): {name}')

print('\n== 속성 (표의 열)')
prop_cnt = 0
for name in [n for n in G if n in N]:
    n, g, out = N[name], G[name], []
    for key in ('Method', 'URL Patterns', 'Description'):
        if n.get(key, '') != g.get(key, ''): out.append(f'{key}: Notion "{n.get(key, "")}" → 저장소 "{g.get(key, "")}"')
    if items(n.get('Auth', '')) != items(g['Auth']): out.append(f'Auth: Notion "{n.get("Auth", "")}" → 저장소 "{g["Auth"]}"')
    if items(n.get('웹/앱', '')) != {CLIENT.get(x, x) for x in items(g['웹/앱'])}:
        out.append(f'웹/앱: Notion "{n.get("웹/앱", "")}" → 저장소 "{g["웹/앱"]}"')
    if n.get('그룹', '') != GROUP.get(g['그룹'], g['그룹']): out.append(f'그룹: Notion "{n.get("그룹", "")}" → 저장소 "{g["그룹"]}"')
    rn, rg = items(n.get('요구사항', '')), items(g['요구사항'])
    if rn != rg:
        out.append(f'요구사항: Notion에만 {sorted(rn - rg) or "-"} / 저장소에만 {sorted(rg - rn) or "-"} → 저장소 "{g["요구사항"]}"')
    if out:
        prop_cnt += 1
        print(f'- {name}'); [print(f'    {o}') for o in out]
print(f'속성이 다른 행 {prop_cnt}개')

print('\n== 본문 (행을 열었을 때의 내용)')
norm = lambda t: [l.rstrip() for l in t.splitlines() if l.strip()]
same, changed = 0, []
for p in sorted(glob.glob(f'{pages_dir}/*.md')):
    text = nfc(open(p, encoding='utf-8').read())
    title = text.splitlines()[0][2:].strip() if text.startswith('# ') else ''
    if not title or title == '제목 없음':
        continue
    parts = re.split(r'(?m)^# ' + re.escape(title) + r'\s*$', text)  # 0: 앞, 1: 속성, 2: 본문
    body = '# ' + title + parts[2] if len(parts) >= 3 else ''
    gp = f'{gen}/pages/{title}.md'
    if not os.path.exists(gp):
        continue
    a, b = norm(body), norm(open(gp, encoding='utf-8').read())
    if a == b:
        same += 1
        continue
    changed.append(title)
    print(f'- {title}: pages/{title}.md 내용으로 본문 교체')
    for line in difflib.unified_diff(a, b, 'Notion', '저장소', lineterm='', n=0):
        if not line.startswith(('---', '+++', '@@')): print(f'    {line[:160]}')
print(f'본문 같음 {same}개, 교체할 본문 {len(changed)}개')

// DBML → ERDCloud 가져오기용 SQL (ERDCloud 내보내기와 같은 형식)
// - CREATE TABLE에는 컬럼만, 기본키·유니크·외래키는 뒤쪽 ALTER TABLE로
// - enum 컬럼은 VARCHAR(30) + 주석 앞에 허용 값 [A|B|C]
// - Flyway에서만 추가하는 제약(복합 외래키, 생성 컬럼, CHECK)과 일반 인덱스는 넣지 않음 (ERD Note 참고)
// 사용: npm run erd:sql  (docs/erd/days_eye_erd_erdcloud.sql을 다시 만든다. 이 파일을 손으로 고치지 않는다)
const { Parser } = require('@dbml/core');
const fs = require('fs');

const src = fs.readFileSync(process.argv[2], 'utf8');
const schema = Parser.parse(src, 'dbml').export().schemas[0];
const enums = Object.fromEntries(schema.enums.map(e => [e.name, e.values.map(v => v.name)]));

const q = s => String(s).replace(/'/g, "''");
const sqlType = t => (enums[t] ? 'VARCHAR(30)' : t.toUpperCase());

function defaultOf(f) {
  const d = f.dbdefault;
  if (!d) return null;
  if (d.type === 'string') return `'${q(d.value)}'`;
  return String(d.value); // number, boolean, expression(CURRENT_TIMESTAMP)
}

function commentOf(f) {
  const t = f.type.type_name;
  const note = f.note ? String(f.note).trim() : '';
  if (enums[t]) return `[${enums[t].join('|')}]` + (note ? ` ${note}` : '');
  return note || null;
}

const out = ['-- Days eye ERD (ERDCloud 가져오기용, ERDCloud 내보내기 형식)', ''];

for (const t of schema.tables) {
  out.push(`CREATE TABLE \`${t.name}\` (`);
  t.fields.forEach((f, i) => {
    let line = `\t\`${f.name}\`\t${sqlType(f.type.type_name)}\t${f.not_null || f.pk ? 'NOT NULL' : 'NULL'}`;
    const d = defaultOf(f);
    if (d !== null) line += `\tDEFAULT ${d}`;
    const c = commentOf(f);
    if (c) line += `\tCOMMENT '${q(c)}'`;
    out.push(line + (i < t.fields.length - 1 ? ',' : ''));
  });
  out.push(');', '');
}

for (const t of schema.tables) {
  const pk = t.fields.filter(f => f.pk).map(f => `\`${f.name}\``);
  if (pk.length) out.push(`ALTER TABLE \`${t.name}\` ADD CONSTRAINT \`PK_${t.name.toUpperCase()}\` PRIMARY KEY (${pk.join(', ')});`);
}
out.push('');

for (const t of schema.tables) {
  const uniques = [
    ...t.fields.filter(f => f.unique && !f.pk).map(f => [f.name]),
    ...t.indexes.filter(ix => ix.unique && !ix.pk).map(ix => ix.columns.map(c => c.value)),
  ];
  uniques.forEach((cols, i) =>
    out.push(`ALTER TABLE \`${t.name}\` ADD CONSTRAINT \`UQ_${t.name}_${i + 1}\` UNIQUE (${cols.map(c => `\`${c}\``).join(', ')});`));
}
out.push('');

// 외래키: 다(*) 쪽 컬럼이 외래키를 가진다. 1:1(-)은 파서가 참조 대상을 먼저 주므로 두 번째 끝점(ref를 적은 컬럼)이 가진다
const fkByTable = {};
for (const r of schema.refs) {
  const [a, b] = r.endpoints;
  const [from, to] = a.relation === '*' ? [a, b] : [b, a];
  (fkByTable[from.tableName] ||= []).push({ from, to });
}
for (const t of schema.tables) {
  const fks = (fkByTable[t.name] || []).sort((x, y) =>
    t.fields.findIndex(f => f.name === x.from.fieldNames[0]) - t.fields.findIndex(f => f.name === y.from.fieldNames[0]));
  const seq = {};
  for (const { from, to } of fks) {
    const n = (seq[to.tableName] = (seq[to.tableName] || 0) + 1);
    out.push(`ALTER TABLE \`${t.name}\` ADD CONSTRAINT \`FK_${to.tableName}_TO_${t.name}_${n}\` FOREIGN KEY (${from.fieldNames.map(c => `\`${c}\``).join(', ')}) REFERENCES \`${to.tableName}\` (${to.fieldNames.map(c => `\`${c}\``).join(', ')});`);
  }
}

const sql = out.join('\n') + '\n';
// --check <파일>: 저장소의 SQL이 dbml과 같은지만 확인 (npm run api:check에서 사용)
if (process.argv[3] === '--check') {
  const current = fs.existsSync(process.argv[4]) ? fs.readFileSync(process.argv[4], 'utf8') : '';
  if (current !== sql) {
    console.error(`✗ ${process.argv[4]}이 dbml과 다릅니다. npm run erd:sql로 다시 만드세요`);
    process.exit(1);
  }
  console.log('✓ ERDCloud SQL이 dbml과 같음');
} else {
  process.stdout.write(sql);
}

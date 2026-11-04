// DBML → JSON (테이블, 컬럼 타입, NULL 여부, enum 값) : API 검사용
const {Parser}=require('@dbml/core');const fs=require('fs');
const src=fs.readFileSync(process.argv[2],'utf8');
const s=Parser.parse(src,'dbml').export().schemas[0];
const enums={};for(const e of s.enums) enums[e.name]=e.values.map(v=>v.name);
const out={};
for(const t of s.tables){out[t.name]={};
 for(const f of t.fields){const tn=f.type.type_name;const m=/varchar\((\d+)\)/i.exec(tn);
  out[t.name][f.name]={type:tn,notNull:!!(f.not_null||f.pk),maxLength:m?+m[1]:null,enum:enums[tn]||null};}}
process.stdout.write(JSON.stringify(out,null,1));

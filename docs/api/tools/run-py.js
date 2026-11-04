// 맥·리눅스는 python3, 윈도우는 python으로 실행 (있는 쪽을 자동 선택)
const { spawnSync } = require('child_process');
const args = process.argv.slice(2);
for (const cmd of ['python3', 'python', 'py']) {
  const r = spawnSync(cmd, args, { stdio: 'inherit', shell: process.platform === 'win32' });
  if (r.error && r.error.code === 'ENOENT') continue;
  if (r.status === 9009) continue;
  process.exit(r.status ?? 1);
}
console.error('Python을 찾을 수 없습니다.'); process.exit(1);

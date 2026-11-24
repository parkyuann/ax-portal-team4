// 프론트 실행 의존성(npm ci --omit=dev로 설치한 node_modules)의 라이선스를 package.json에서 읽는다.
// 출력: 이름<TAB>버전<TAB>라이선스 줄. 개발 도구(devDependencies)는 화면 번들에 들어가지 않아 뺀다.
const fs = require('fs');
const path = require('path');

const rows = new Set();

function license(pkg) {
  if (typeof pkg.license === 'string') return pkg.license;
  if (pkg.license && pkg.license.type) return pkg.license.type;
  if (Array.isArray(pkg.licenses)) return pkg.licenses.map(l => l.type || l).join(' / ');
  return '확인 필요';
}

function walk(dir) {
  for (const name of fs.readdirSync(dir)) {
    if (name.startsWith('.')) continue;
    const full = path.join(dir, name);
    if (name.startsWith('@')) { walk(full); continue; }  // @scope/패키지
    const manifest = path.join(full, 'package.json');
    if (fs.existsSync(manifest)) {
      const pkg = JSON.parse(fs.readFileSync(manifest, 'utf8'));
      rows.add(`${pkg.name}\t${pkg.version}\t${license(pkg)}`);
    }
    const nested = path.join(full, 'node_modules');  // 버전이 달라 따로 깔린 의존성
    if (fs.existsSync(nested)) walk(nested);
  }
}

walk(process.argv[2] || 'node_modules');
console.log([...rows].sort().join('\n'));

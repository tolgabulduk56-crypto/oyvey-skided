// Converts Lucide icons (ISC) and Colin M.L. Burnett's chess pieces (BSD / CC BY-SA 3.0) into the
// compact text format read by VectorImage: absolute M/L/C/Z commands only.
//
//   node tools/extract_vectors.mjs <lucide-static dir> <react-chessboard dir> > vectors.txt
import { readFileSync } from 'fs';

const [lucide, boardPkg] = process.argv.slice(2);
const ICONS = `swords globe crown scan-search graduation-cap puzzle book-open library trophy chart-column settings
monitor-play chevron-left chevron-right chevron-up chevron-down chevrons-left chevrons-right play pause x check plus
minus rotate-ccw refresh-cw flag handshake lightbulb eye eye-off undo-2 download upload trash-2 pencil copy
clipboard-paste user users user-plus clock timer zap rocket hourglass search star target brain cpu info triangle-alert
circle-check circle-x arrow-right arrow-left server wifi wifi-off lock volume-2 volume-x palette monitor sun sparkles
map-pin move armchair bot calendar list layout-grid shuffle history trending-up trending-down shield sword dices
hard-drive keyboard message-circle send bell log-in log-out house award gauge activity box flip-vertical-2 repeat
dumbbell flame image layers circle square link newspaper`.split(/\s+/);

function normalise(d, [a, b, c, e, tx, ty] = [1, 0, 0, 1, 0, 0]) {
  const tokens = d.match(/[a-zA-Z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:e[-+]?\d+)?/g) ?? [];
  let i = 0, x = 0, y = 0, sx = 0, sy = 0, px = 0, py = 0, cmd = '', last = '', cqx = 0, cqy = 0;
  const out = [];
  const fmt = v => String(Math.round(v * 100) / 100);
  const pt = (X, Y) => fmt(a * X + c * Y + tx) + ',' + fmt(b * X + e * Y + ty);
  // Arc flags may be written without separators ("a2 2 0 01-2 2"), so they are split by hand.
  let rest = '';
  const num = () => { if (rest) { const r = rest; rest = ''; return parseFloat(r); } return parseFloat(tokens[i++]); };
  const flag = () => { const t = rest || tokens[i++]; rest = t.slice(1); return t[0] === '1'; };
  const more = () => rest || (i < tokens.length && !/^[a-zA-Z]$/.test(tokens[i]));
  const line = (X, Y) => { out.push('L' + pt(X, Y)); x = X; y = Y; };
  const cubic = (x1, y1, x2, y2, X, Y) => { out.push(`C${pt(x1, y1)} ${pt(x2, y2)} ${pt(X, Y)}`); px = x2; py = y2; x = X; y = Y; };
  function arc(rx, ry, rot, large, sweep, X, Y) {
    if (!rx || !ry || (x === X && y === Y)) return line(X, Y);
    const phi = rot * Math.PI / 180, cp = Math.cos(phi), sp = Math.sin(phi);
    const dx = (x - X) / 2, dy = (y - Y) / 2, x1 = cp * dx + sp * dy, y1 = -sp * dx + cp * dy;
    rx = Math.abs(rx); ry = Math.abs(ry);
    const l = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry);
    if (l > 1) { rx *= Math.sqrt(l); ry *= Math.sqrt(l); }
    const den = rx * rx * y1 * y1 + ry * ry * x1 * x1;
    const co = (large === sweep ? -1 : 1) * Math.sqrt(Math.max(0, (rx * rx * ry * ry - den) / den));
    const cx1 = co * rx * y1 / ry, cy1 = -co * ry * x1 / rx;
    const cx = cp * cx1 - sp * cy1 + (x + X) / 2, cy = sp * cx1 + cp * cy1 + (y + Y) / 2;
    const t1 = Math.atan2((y1 - cy1) / ry, (x1 - cx1) / rx);
    let dt = Math.atan2((-y1 - cy1) / ry, (-x1 - cx1) / rx) - t1;
    if (sweep && dt < 0) dt += 2 * Math.PI;
    if (!sweep && dt > 0) dt -= 2 * Math.PI;
    const n = Math.ceil(Math.abs(dt) / (Math.PI / 2) - 1e-9), s = dt / n, k = 4 / 3 * Math.tan(s / 4);
    const P = (t, ox, oy) => { const u = rx * (Math.cos(t) + ox), v = ry * (Math.sin(t) + oy); return [cp * u - sp * v + cx, sp * u + cp * v + cy]; };
    for (let j = 0; j < n; j++) {
      const u = t1 + j * s, v = u + s;
      const A = P(u, -k * Math.sin(u), k * Math.cos(u)), B = P(v, k * Math.sin(v), -k * Math.cos(v)), E = j === n - 1 ? [X, Y] : P(v, 0, 0);
      cubic(...A, ...B, ...E);
    }
  }
  while (i < tokens.length || rest) {
    if (/^[a-zA-Z]$/.test(tokens[i])) cmd = tokens[i++];
    const r = cmd === cmd.toLowerCase(), C = cmd.toUpperCase(), ox = r ? x : 0, oy = r ? y : 0;
    if (C === 'Z') { out.push('Z'); x = sx; y = sy; last = C; if (more()) throw new Error(d); continue; }
    if (C === 'M') { x = ox + num(); y = oy + num(); sx = x; sy = y; out.push('M' + pt(x, y)); cmd = r ? 'l' : 'L'; }
    else if (C === 'L') line(ox + num(), oy + num());
    else if (C === 'H') line(ox + num(), y);
    else if (C === 'V') line(x, oy + num());
    else if (C === 'C') { const v = [0, 0, 0, 0, 0, 0].map((_, k) => num() + (k % 2 ? oy : ox)); cubic(...v); }
    else if (C === 'S') { const X1 = 'CS'.includes(last) ? 2 * x - px : x, Y1 = 'CS'.includes(last) ? 2 * y - py : y; const v = [0, 0, 0, 0].map((_, k) => num() + (k % 2 ? oy : ox)); cubic(X1, Y1, ...v); }
    else if (C === 'Q' || C === 'T') {
      const smooth = last === 'Q' || last === 'T';
      const [qx, qy] = C === 'Q' ? [num() + ox, num() + oy] : smooth ? [2 * x - cqx, 2 * y - cqy] : [x, y];
      const X = num() + ox, Y = num() + oy;
      cqx = qx; cqy = qy;
      cubic(x + 2 / 3 * (qx - x), y + 2 / 3 * (qy - y), X + 2 / 3 * (qx - X), Y + 2 / 3 * (qy - Y), X, Y); }
    else if (C === 'A') { const rx = num(), ry = num(), rot = num(), la = flag(), sw = flag(); arc(rx, ry, rot, la, sw, ox + num(), oy + num()); }
    else throw new Error('Unsupported command ' + cmd + ' in ' + d);
    last = C;
  }
  return out.join('');
}

/** SVG shape -> path data */
function shape(type, p) {
  const n = k => parseFloat(p[k] ?? 0);
  const ellipse = (cx, cy, rx, ry) => `M${cx - rx} ${cy}A${rx} ${ry} 0 1 1 ${cx + rx} ${cy}A${rx} ${ry} 0 1 1 ${cx - rx} ${cy}Z`;
  switch (type) {
    case 'path': return p.d;
    case 'circle': return ellipse(n('cx'), n('cy'), n('r'), n('r'));
    case 'ellipse': return ellipse(n('cx'), n('cy'), n('rx'), n('ry'));
    case 'line': return `M${n('x1')} ${n('y1')}L${n('x2')} ${n('y2')}`;
    case 'polyline': case 'polygon': return 'M' + p.points.trim() + (type === 'polygon' ? 'Z' : '');
    case 'rect': {
      const x = n('x'), y = n('y'), w = n('width'), h = n('height'), r = n('rx') || n('ry');
      return r ? `M${x + r} ${y}H${x + w - r}A${r} ${r} 0 0 1 ${x + w} ${y + r}V${y + h - r}A${r} ${r} 0 0 1 ${x + w - r} ${y + h}H${x + r}A${r} ${r} 0 0 1 ${x} ${y + h - r}V${y + r}A${r} ${r} 0 0 1 ${x + r} ${y}Z`
        : `M${x} ${y}H${x + w}V${y + h}H${x}Z`;
    }
  }
  return null;
}

for (const name of ICONS) {
  const svg = readFileSync(`${lucide}/icons/${name}.svg`, 'utf8');
  const paths = [];
  for (const [, type, attrs] of svg.matchAll(/<(path|circle|ellipse|line|polyline|polygon|rect)\s([^>]*?)\/>/g)) {
    const p = Object.fromEntries([...attrs.matchAll(/([\w-]+)="([^"]*)"/g)].map(m => [m[1], m[2]]));
    paths.push(normalise(shape(type, p)));
  }
  console.log(`icon ${name} ${paths.join('|')}`);
}

const jsx = (type, props) => ({ type, props });
// Only the piece drawings are needed, so everything else the bundle imports is replaced by dummies.
const dummy = new Proxy({}, { get: () => class { static createContext() { return {}; } } });
const stub = name => name === 'react/jsx-runtime' ? { jsx, jsxs: jsx, Fragment: 'g' } : name === 'react' ? { createContext: () => ({}), forwardRef: f => f, memo: f => f } : dummy;
const exported = {};
new Function('require', 'exports', 'module', readFileSync(boardPkg + '/dist/index.js', 'utf8'))(stub, exported, { exports: exported });
const { defaultPieces } = exported;

function transformOf(t, m) {
  if (!t) return m;
  const v = /translate\(([-\d.]+)[ ,]+([-\d.]+)\)/.exec(t), x = /matrix\(([^)]+)\)/.exec(t);
  const n = v ? [1, 0, 0, 1, +v[1], +v[2]] : x ? x[1].split(/[ ,]+/).map(Number) : null;
  if (!n) throw new Error('Unsupported transform ' + t);
  return [m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1], m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3], m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5]];
}
for (const [name, render] of Object.entries(defaultPieces)) {
  const layers = [];
  const walk = (node, style, m) => {
    if (!node) return;
    if (Array.isArray(node)) return node.forEach(n => walk(n, style, m));
    const p = node.props ?? {}, s = { ...style, ...Object.fromEntries(Object.entries({ ...p, ...(p.style ?? {}) }).filter(([k, v]) => v !== undefined && /^(fill|stroke|strokeWidth|opacity|fillOpacity|strokeOpacity)$/.test(k))) };
    const t = transformOf(p.transform, m);
    const d = shape(node.type, p);
    if (d) {
      const color = c => !c || c === 'none' ? '-' : { white: 'ffffff', black: '000000' }[c] ?? c.replace('#', '').replace(/^(.)(.)(.)$/, '$1$1$2$2$3$3').toLowerCase();
      layers.push([color(s.fill ?? 'black'), color(s.stroke), parseFloat(s.strokeWidth ?? 1), normalise(d, t)].join(';'));
    }
    walk(p.children, s, t);
  };
  walk(render({}), {}, [1, 0, 0, 1, 0, 0]);
  console.log(`piece ${name} ${layers.join('|')}`);
}

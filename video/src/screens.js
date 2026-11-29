// Chalaiden's screens, redrawn in Canvas2D so they can animate frame by frame.
// Laid out from the app's Compose code (app/src/main/java/com/chalaiden/app/ui): the canvas is 540 x 1188
// logical px for a 360 x 792 dp phone, so 1 dp = 1.5 px (the texture itself is 2x that).

export const SCREEN_W = 540;
export const SCREEN_H = 1188;
const S = 2;
const D = 1.5; // px per dp (and per sp: text at 100%)

// Theme.kt, dark palette.
const C = {
  bg: '#000000', surface: '#1C1C1E', raised: '#2C2C2F', ink: '#FFFFFF',
  soft: '#9A9AA1', line: '#3A3A3D', accent: '#3D7EFF',
};
const NUMBER = '01302277488';
const GROUPS = [5, 3, 3]; // as the shop's card prints it: 01302 277 488
export const AMOUNT = '250';
const TOP = 54; // status bar inset
const BOT = SCREEN_H - 36; // gesture bar inset

// Where the captions' leader lines land, in screen px.
export const ANCHORS = {
  crop: [32, 240],
  rail: [56, 400],
  amount: [150, 400], // moved onto the figure when the amount screen draws
  dots: [150, 436],
  hold: [40, 1002],
};

const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x));
const span = (t, a, b) => clamp((t - a) / (b - a));
const smooth = (x) => { x = clamp(x); return x * x * (3 - 2 * x); };
const ease = (x) => { x = clamp(x); return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2; };

/** CSS cubic-bezier(), as Compose's CubicBezierEasing. */
function bezier(x1, y1, x2, y2) {
  const f = (a, b, t) => 3 * a * t * (1 - t) * (1 - t) + 3 * b * t * t * (1 - t) + t * t * t;
  return (x) => {
    x = clamp(x);
    let lo = 0, hi = 1, t = x;
    for (let i = 0; i < 30; i++) { t = (lo + hi) / 2; if (f(x1, x2, t) < x) lo = t; else hi = t; }
    return f(y1, y2, t);
  };
}
const fastOutSlowIn = bezier(0.4, 0, 0.2, 1);
const navEase = bezier(0.2, 0, 0, 1);
const waveEase = bezier(0.22, 1, 0.36, 1);

/** Step response of a Compose spring (stiffness in px/s², as Spring.Stiffness*). */
function spring(t, damping, stiffness) {
  if (t <= 0) return 0;
  const w = Math.sqrt(stiffness);
  if (damping >= 1) return 1 - Math.exp(-w * t) * (1 + w * t);
  const wd = w * Math.sqrt(1 - damping * damping);
  return 1 - Math.exp(-damping * w * t) * (Math.cos(wd * t) + (damping / Math.sqrt(1 - damping * damping)) * Math.sin(wd * t));
}

/** Baseline of a line of text whose box starts at [top] (Geist: ascent 1.005, descent 0.295, Proportional). */
const base = (top, size, lh = size * 1.3) => top + lh * (1.005 / 1.3);

function rr(ctx, x, y, w, h, r) {
  const [tl, tr, br, bl] = Array.isArray(r) ? r : [r, r, r, r];
  const m = Math.min(w, h) / 2;
  ctx.beginPath();
  ctx.moveTo(x + Math.min(tl, m), y);
  ctx.arcTo(x + w, y, x + w, y + h, Math.min(tr, m));
  ctx.arcTo(x + w, y + h, x, y + h, Math.min(br, m));
  ctx.arcTo(x, y + h, x, y, Math.min(bl, m));
  ctx.arcTo(x, y, x + w, y, Math.min(tl, m));
  ctx.closePath();
}
function font(ctx, size, weight = 400, family = 'Geist', spacing = 0) {
  ctx.font = `${weight} ${size}px ${family}`;
  if ('letterSpacing' in ctx) ctx.letterSpacing = `${spacing}px`;
}
function measure(ctx, s, size, weight = 400, spacing = 0) {
  ctx.save(); font(ctx, size, weight, 'Geist', spacing); const w = ctx.measureText(s).width; ctx.restore(); return w;
}
function text(ctx, s, x, y, { size = 18, weight = 400, color = C.ink, align = 'left', family = 'Geist', spacing = 0, alpha = 1 } = {}) {
  ctx.save();
  ctx.globalAlpha *= alpha;
  font(ctx, size, weight, family, spacing);
  ctx.fillStyle = color;
  ctx.textAlign = align;
  ctx.textBaseline = 'alphabetic';
  ctx.fillText(s, x, y);
  ctx.restore();
}
/** Greedy word wrap, as Compose breaks a Text. */
function wrap(ctx, s, maxW, size, weight = 400) {
  const words = s.split(' ');
  const lines = [];
  let cur = '';
  for (const w of words) {
    const next = cur ? `${cur} ${w}` : w;
    if (cur && measure(ctx, next, size, weight) > maxW) { lines.push(cur); cur = w; } else cur = next;
  }
  if (cur) lines.push(cur);
  return lines;
}
function circle(ctx, x, y, r, fill) { ctx.beginPath(); ctx.arc(x, y, Math.max(0, r), 0, Math.PI * 2); ctx.fillStyle = fill; ctx.fill(); }
function ring(ctx, x, y, r, color, w) { ctx.save(); ctx.strokeStyle = color; ctx.lineWidth = w; ctx.beginPath(); ctx.arc(x, y, r, 0, Math.PI * 2); ctx.stroke(); ctx.restore(); }
function stroke(ctx, color, w, fn) {
  ctx.save(); ctx.strokeStyle = color; ctx.lineWidth = w; ctx.lineCap = 'round'; ctx.lineJoin = 'round';
  ctx.beginPath(); fn(); ctx.stroke(); ctx.restore();
}

// ---------- icons (components/Icons.kt: 24-unit boxes, 2.2 round strokes) ----------

const ICONS = {
  back: ['M19 12H5', 'M11 6L5 12L11 18'],
  backspace: ['M8.5 5.5H20V18.5H8.5L3 12Z', 'M11 9.5L16 14.5', 'M16 9.5L11 14.5'],
  scan: ['M4 8.5V4H8.5', 'M15.5 4H20V8.5', 'M20 15.5V20H15.5', 'M8.5 20H4V15.5', 'M8 12H16'],
  send: ['M7 17L17 7', 'M9 7H17V15'],
  taka: ['M6.2 4.6C7.6 3.9 10.2 4.2 10.2 6.6V16.5C10.2 19 11.6 20 13 20C15.6 20 17.5 18 17.5 15.6C17.5 13.6 16 12.8 14 13.8', 'M6.8 9.7H17'],
  cashOut: ['M4.5 8.5h12a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2h-12a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z', 'M9 14a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0', 'M6 5.5h13.5a2 2 0 0 1 2 2V15'],
  fingerprint: [
    'M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4', 'M14 13.12c0 2.38 0 6.38-1 8.88', 'M17.29 21.02c.12-.6.43-2.3.5-3.02',
    'M2 12a10 10 0 0 1 18-6', 'M2 16h.01', 'M21.8 16c.2-2 .131-5.354 0-6', 'M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2',
    'M8.65 22c.21-.66.45-1.32.57-2', 'M9 6.8a6 6 0 0 1 9 5.2v2',
  ],
  torch: ['M13 3L6.5 13.5H12L11 21L17.5 10.5H12Z'],
  photo: ['M4 5H20V19H4Z', 'M4 16L9 11L14 16', 'M13 14L15.5 11.5L20 16'],
  check: ['M5 12.5L10 17.5L19 7'],
  dialpad: [6, 12, 18].flatMap((y) => [6.5, 12, 17.5].map((x) => `M${x} ${y}h.01`)),
};
const pathCache = {};
function icon(ctx, name, cx, cy, size, color, alpha = 1) {
  const paths = (pathCache[name] ??= ICONS[name].map((d) => new Path2D(d)));
  ctx.save();
  ctx.globalAlpha *= alpha;
  ctx.translate(cx - size / 2, cy - size / 2);
  ctx.scale(size / 24, size / 24);
  ctx.strokeStyle = color; ctx.lineWidth = 2.2; ctx.lineCap = 'round'; ctx.lineJoin = 'round';
  for (const p of paths) ctx.stroke(p);
  ctx.restore();
}
/** The ⋮ menu icon: filled dots, 1.9 units across. */
function moreIcon(ctx, cx, cy, size, color) {
  for (const y of [5, 12, 19]) circle(ctx, cx, cy + (y - 12) * size / 24, 1.9 * size / 24, color);
}

// ---------- shared pieces ----------

function statusBar(ctx, { dark = false } = {}) {
  const fg = C.ink;
  text(ctx, '9:12', 30, 42, { size: 19, weight: 600, color: fg });
  circle(ctx, 270, 35, 9.5, '#050505');
  // cellular bars (USSD needs only the voice network)
  for (let i = 0; i < 4; i++) { ctx.fillStyle = fg; rr(ctx, 418 + i * 6.5, 42 - 5 - i * 3.6, 4, 5 + i * 3.6, 1); ctx.fill(); }
  // no-data mark: wifi slashed
  ctx.save(); ctx.globalAlpha = 0.45;
  stroke(ctx, fg, 2.2, () => { ctx.arc(396, 44, 13, -Math.PI * 0.78, -Math.PI * 0.22); });
  stroke(ctx, fg, 2.2, () => { ctx.arc(396, 44, 7.5, -Math.PI * 0.78, -Math.PI * 0.22); });
  ctx.restore();
  stroke(ctx, fg, 2.2, () => { ctx.moveTo(386, 27); ctx.lineTo(406, 45); });
  // battery
  ctx.save(); ctx.strokeStyle = fg; ctx.lineWidth = 1.6; rr(ctx, 452, 27, 26, 15, 4); ctx.stroke(); ctx.restore();
  ctx.fillStyle = fg; rr(ctx, 455, 30, 15, 9, 2); ctx.fill(); rr(ctx, 479.5, 32, 2.5, 5, 1); ctx.fill();
  text(ctx, '64%', 486, 42, { size: 16, weight: 500, color: fg });
  if (dark) return;
  // gesture bar
  ctx.fillStyle = 'rgba(255,255,255,0.75)'; rr(ctx, 182, 1170, 176, 6, 3); ctx.fill();
}

function logoMark(ctx, x, y, s) {
  // ic_launcher mark: a thick "C" arc and a blue dot (from res/drawable/logo_mark.xml, 42 x 36 units)
  ctx.save(); ctx.translate(x, y); ctx.scale(s, s);
  stroke(ctx, C.ink, 7.875, () => ctx.arc(18.495, 18, 13.359, -0.7336, 0.7336, true));
  circle(ctx, 36.356, 18, 4.5, C.accent);
  ctx.restore();
}

/** TopBar: the plain back arrow on a 48dp target, then the title (Type.title). */
function topBar(ctx, title) {
  icon(ctx, 'back', 54, 102, 28 * D, C.ink);
  text(ctx, title, 96, base(102 - 18.75, 28.5, 37.5), { size: 28.5, weight: 500, spacing: -0.3 });
}

/** The pressed look of a key, button or tile: down at [at] for ~0.1 s, as a quick tap. */
function pressCurve(L, at, up = 0.1, fall = 0.18) {
  if (at == null || L < at) return 0;
  if (L < at + up) return clamp((L - at) / 0.12);
  return clamp(clamp(up / 0.12) - (L - at - up) / fall);
}

/** Keypad: 3 columns, 8dp gaps, [h]-tall keys from [top]; the empty key left of 0 can hold a fingerprint. */
function keypad(ctx, { x0, x1, top, h, presses = [], L = 0, fingerprint = false }) {
  const gap = 8 * D;
  const kw = (x1 - x0 - 2 * gap) / 3;
  const rows = [['1', '2', '3'], ['4', '5', '6'], ['7', '8', '9'], [fingerprint ? 'fp' : '', '0', '⌫']];
  const size = Math.min(28 * D, h * 0.52);
  rows.forEach((row, r) => row.forEach((k, c) => {
    const x = x0 + c * (kw + gap), y = top + r * (h + gap);
    const cx = x + kw / 2, cy = y + h / 2;
    const fill = Math.max(0, ...presses.filter((p) => p.key === k).map((p) => pressCurve(L, p.at)));
    if (fill > 0) { ctx.save(); ctx.globalAlpha *= fill; ctx.fillStyle = C.raised; rr(ctx, x, y, kw, h, 16 * D); ctx.fill(); ctx.restore(); }
    if (k === '⌫') icon(ctx, 'backspace', cx, cy, 26 * D, C.ink);
    else if (k === 'fp') icon(ctx, 'fingerprint', cx, cy, 26 * D, C.ink);
    else if (k) text(ctx, k, cx, cy + size * 0.355, { size, weight: 400, align: 'center' });
  }));
}

/** PrimaryButton: a white pill, 56dp, that shrinks to 97% while pressed. */
function primaryButton(ctx, x, y, w, label, { enabled = true, press = 0, alpha = 1 } = {}) {
  const h = 56 * D;
  ctx.save(); ctx.globalAlpha *= alpha;
  const s = 1 - 0.03 * press;
  ctx.translate(x + w / 2, y + h / 2); ctx.scale(s, s); ctx.translate(-(x + w / 2), -(y + h / 2));
  ctx.fillStyle = enabled ? C.ink : C.raised; rr(ctx, x, y, w, h, h / 2); ctx.fill();
  text(ctx, label, x + w / 2, y + h / 2 + 8.5, { size: 24, weight: 600, color: enabled ? C.bg : C.soft, align: 'center' });
  ctx.restore();
}
/** TextAction: Type.button in ink, centred on a 48dp target. */
function textAction(ctx, label, cx, cy, alpha = 1) {
  text(ctx, label, cx, cy + 8.5, { size: 24, weight: 600, align: 'center', alpha });
}

/** The entry rail: equal cells in groups, a faint tick between groups, on a surface card. */
function numberRail(ctx, x, top, w, digits = NUMBER, groups = GROUPS) {
  const groupGap = 18 * D;
  const inner = w - 32 * D;
  const cells = groups.reduce((a, b) => a + b, 0);
  const cell = (inner - groupGap * (groups.length - 1)) / cells;
  const size = Math.min(32 * D, cell * 1.45);
  const cellH = size * 1.38;
  const h = cellH + 32 * D;
  ctx.fillStyle = C.surface; rr(ctx, x, top, w, h, 24 * D); ctx.fill();
  const cy = top + 16 * D + cellH / 2;
  let cx = x + 16 * D, k = 0;
  groups.forEach((n, g) => {
    if (g > 0) {
      ctx.fillStyle = C.line; ctx.fillRect(cx + groupGap / 2 - 0.75, cy - size * 0.28, 1.5, size * 0.56);
      cx += groupGap;
    }
    for (let i = 0; i < n; i++) {
      const ch = digits[k++];
      if (ch) text(ctx, ch, cx + cell / 2, cy + size * 0.355, { size, weight: 500, align: 'center' });
      else circle(ctx, cx + cell / 2, cy, 2.5 * D, C.line);
      cx += cell;
    }
  });
  return h;
}
/** The compact rail: plain figures, groups split by an en space (20sp, Medium, +0.5sp). */
function compactNumber(ctx, x, baseline, digits = NUMBER, groups = GROUPS) {
  let at = 0;
  const parts = groups.map((n) => { const p = digits.slice(at, at + n); at += n; return p; });
  text(ctx, parts.join(' '), x, baseline, { size: 30, weight: 500, spacing: 0.75 });
}
/** AmountText: the figure, a thin space, then a small soft "TK" (Type.amount, 56sp). */
function amountText(ctx, x, baseline, amount = AMOUNT) {
  ctx.save();
  font(ctx, 84, 500, 'Geist', -1.8);
  ctx.fillStyle = C.ink; ctx.textBaseline = 'alphabetic';
  ctx.fillText(amount, x, baseline);
  const w = ctx.measureText(amount + ' ').width;
  ctx.restore();
  text(ctx, 'TK', x + w, baseline, { size: 84 * 0.42, weight: 500, color: C.soft });
}

/** Spinner: a 1.1 s turn, the arc breathing between 28° and 250°. */
function spinner(ctx, cx, cy, size, w, L, track = C.raised) {
  const r = (size - w) / 2;
  ring(ctx, cx, cy, r, track, w);
  const rot = ((L / 1.1) % 1) * Math.PI * 2 - Math.PI / 2;
  const ph = (L / 0.75) % 2;
  const sweep = (28 + 222 * fastOutSlowIn(ph < 1 ? ph : 2 - ph)) * Math.PI / 180;
  ctx.save(); ctx.strokeStyle = C.accent; ctx.lineWidth = w; ctx.lineCap = 'round';
  ctx.beginPath(); ctx.arc(cx, cy, r, rot, rot + sweep); ctx.stroke(); ctx.restore();
}
/** AnimatedCheck: the tick drawing itself in. */
function check(ctx, cx, cy, size, w, p, color = C.ink) {
  if (p <= 0) return;
  const s = size / 24;
  const pts = [[5, 12.5], [10, 17.5], [19, 7]].map(([x, y]) => [cx - size / 2 + x * s, cy - size / 2 + y * s]);
  const l1 = Math.hypot(pts[1][0] - pts[0][0], pts[1][1] - pts[0][1]), l2 = Math.hypot(pts[2][0] - pts[1][0], pts[2][1] - pts[1][1]);
  const d = (l1 + l2) * clamp(p);
  stroke(ctx, color, w, () => {
    ctx.moveTo(...pts[0]);
    const a = Math.min(1, d / l1);
    ctx.lineTo(pts[0][0] + (pts[1][0] - pts[0][0]) * a, pts[0][1] + (pts[1][1] - pts[0][1]) * a);
    if (d > l1) { const b = (d - l1) / l2; ctx.lineTo(pts[1][0] + (pts[2][0] - pts[1][0]) * b, pts[1][1] + (pts[2][1] - pts[1][1]) * b); }
  });
}

// ---------- Home (HomeScreen.kt: logo across from the menu, the chat design, four tiles) ----------

const ASKED = ['bKash e taka pathabo, data nai, app o nai…', 'ki korbo?'];
const BOUNCE = (t) => spring(t, 0.6, 500);

function home(ctx, L, a) {
  statusBar(ctx);
  // header: 56dp, logo 28dp tall at 26dp from the left, the ⋮ menu across from it
  logoMark(ctx, 26 * D, TOP + 42 - 21, 42 / 36);
  moreIcon(ctx, 492, TOP + 42, 22 * D, C.ink);

  // The chat design, bottom-aligned in a hero at least as tall as the big wordmark.
  const x0 = 30, x1 = 510;
  const lines = wrap(ctx, ASKED[0], 0.84 * (x1 - x0) - 28 * D, 24);
  const b1h = lines.length * 34.5 + 18 * D, b2h = 34.5 + 18 * D, rh = 60 + 20 * D, th = 28.5, gap = 6 * D;
  const contentH = b1h + gap + b2h + gap + gap + gap + rh + gap + th;
  const heroTop = TOP + 56 * D;
  const heroH = Math.max(contentH, 277);
  let y = heroTop + heroH - contentH;
  // the entrance: two messages, Chalaiden typing, then its reply
  const p1 = BOUNCE(L - 0.45), p2 = BOUNCE(L - 0.95), pr = BOUNCE(L - 2.3);
  const typing = L >= 1.4 && L < 2.3;
  const arriving = (p, ox, oy, draw) => {
    if (p <= 0) return;
    ctx.save();
    ctx.globalAlpha *= clamp(p);
    const s = 0.7 + 0.3 * p;
    ctx.translate(ox, oy + (1 - p) * 14 * D); ctx.scale(s, s); ctx.translate(-ox, -oy);
    draw(); ctx.restore();
  };
  const w1 = Math.max(...lines.map((l) => measure(ctx, l, 24))) + 28 * D;
  arriving(p1, x0, y + b1h, () => {
    ctx.fillStyle = C.surface; rr(ctx, x0, y, w1, b1h, [30, 30, 30, 9]); ctx.fill();
    lines.forEach((l, i) => text(ctx, l, x0 + 21, base(y + 13.5 + i * 34.5, 24, 34.5), { size: 24 }));
  });
  y += b1h + gap;
  const w2 = measure(ctx, ASKED[1], 24) + 28 * D;
  arriving(p2, x0, y + b2h, () => {
    ctx.fillStyle = C.surface; rr(ctx, x0, y, w2, b2h, [9, 30, 30, 30]); ctx.fill();
    text(ctx, ASKED[1], x0 + 21, base(y + 13.5, 24, 34.5), { size: 24 });
  });
  y += b2h + gap + gap + gap;
  const rw = measure(ctx, 'chalaiden.', 48, 700, -1.5) + 40 * D;
  const ry = y;
  arriving(pr, x1, ry + rh, () => {
    ctx.fillStyle = C.accent; rr(ctx, x1 - rw, ry, rw, rh, [39, 39, 9, 39]); ctx.fill();
    text(ctx, 'chalaiden.', x1 - rw + 30, base(ry + 15, 48, 60), { size: 48, weight: 700, spacing: -1.5 });
  });
  if (typing) {
    const tw = 3 * 7 * D + 2 * 5 * D + 32 * D, th2 = 7 * D + 28 * D;
    ctx.fillStyle = C.surface; rr(ctx, x1 - tw, ry + rh - th2, tw, th2, [30, 30, 9, 30]); ctx.fill();
    for (let i = 0; i < 3; i++) {
      const k = ((L - 1.4) * 1000) % 900;
      const up = 200 + i * 150, down = 600 + i * 150;
      const al = k < up ? 0.3 + 0.7 * k / up : k < down ? 1 - 0.7 * (k - up) / (down - up) : 0.3;
      ctx.save(); ctx.globalAlpha = al;
      circle(ctx, x1 - tw + 16 * D + 3.5 * D + i * 12 * D, ry + rh - th2 / 2, 3.5 * D, C.soft);
      ctx.restore();
    }
  }
  y += rh + gap;
  text(ctx, '9:12 PM', x1 - 4 * D, base(y, 18, 28.5), { size: 18, color: C.soft, align: 'right', alpha: clamp(pr) });

  // page dots: this design is the first of two
  const dy = heroTop + heroH + 16 * D;
  ctx.fillStyle = C.ink; rr(ctx, x0, dy, 18 * D, 6 * D, 3 * D); ctx.fill();
  ctx.fillStyle = C.line; rr(ctx, x0 + 24 * D, dy, 6 * D, 6 * D, 3 * D); ctx.fill();

  // the four actions, two by two
  const gy = dy + 6 * D + 12 * D + 12 * D;
  const tw = (x1 - x0 - 12 * D) / 2, th3 = 112 * D;
  [['scan', 'Pay', true], ['send', 'Send'], ['cashOut', 'Cash out'], ['taka', 'Balance']].forEach(([ic, label, primary], i) => {
    const x = x0 + (i % 2) * (tw + 12 * D), ty = gy + Math.floor(i / 2) * (th3 + 12 * D);
    const press = primary ? pressCurve(L, a.tapPayAt) : 0;
    ctx.save();
    const s = 1 - 0.03 * press;
    ctx.translate(x + tw / 2, ty + th3 / 2); ctx.scale(s, s); ctx.translate(-(x + tw / 2), -(ty + th3 / 2));
    ctx.fillStyle = primary ? C.ink : C.surface; rr(ctx, x, ty, tw, th3, 24 * D); ctx.fill();
    const ink = primary ? C.bg : C.ink;
    icon(ctx, ic, x + 18 * D + 21, ty + 18 * D + 21, 28 * D, ink);
    text(ctx, label, x + 18 * D, ty + th3 - 18 * D - 37.5 + 29, { size: 28.5, weight: 500, color: ink, spacing: -0.3 });
    ctx.restore();
  });
}

// ---------- shop card QR, also drawn on the 3D card ----------

export let qrModulesCache = null;
export function qrModules(n = 29, seed = 7) {
  if (qrModulesCache && qrModulesCache.length === n) return qrModulesCache;
  let s = seed;
  const rnd = () => ((s = (s * 1103515245 + 12345) & 0x7fffffff) / 0x7fffffff);
  const g = Array.from({ length: n }, () => Array(n).fill(false));
  const res = Array.from({ length: n }, () => Array(n).fill(false));
  const finder = (ox, oy) => {
    for (let y = -1; y <= 7; y++) for (let x = -1; x <= 7; x++) {
      const gx = ox + x, gy = oy + y;
      if (gx < 0 || gy < 0 || gx >= n || gy >= n) continue;
      res[gy][gx] = true;
      const ring = Math.max(Math.abs(x - 3), Math.abs(y - 3));
      g[gy][gx] = x >= 0 && x <= 6 && y >= 0 && y <= 6 && ring !== 2;
    }
  };
  finder(0, 0); finder(n - 7, 0); finder(0, n - 7);
  for (let y = -2; y <= 2; y++) for (let x = -2; x <= 2; x++) {
    const gx = n - 7 + x, gy = n - 7 + y; res[gy][gx] = true;
    g[gy][gx] = Math.max(Math.abs(x), Math.abs(y)) !== 1;
  }
  for (let i = 8; i < n - 8; i++) { g[6][i] = g[i][6] = i % 2 === 0; res[6][i] = res[i][6] = true; }
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (!res[y][x]) g[y][x] = rnd() < 0.47;
  return (qrModulesCache = g);
}
export function drawQr(ctx, x, y, size, color = '#000') {
  const m = qrModules();
  const c = size / m.length;
  ctx.fillStyle = color;
  m.forEach((row, j) => row.forEach((on, i) => { if (on) ctx.fillRect(x + i * c, y + j * c, c + 0.4, c + 0.4); }));
}

// ---------- Scan (ScanScreen.kt: the camera under translucent controls) ----------

/** Where the brackets rest while no number is in view: 24dp in from the sides, 3.2:1. */
export const SCAN_GUIDE = (() => {
  const fixed = 60 * D + 75 + 16 * D + (SCREEN_W - 48 * D) / 3.2 + 16 * D + 64 * D + 116 * D;
  const top = TOP + 60 * D + (BOT - TOP - fixed) * 0.6 / 1.6 + 75 + 16 * D;
  return { x0: 24 * D, x1: SCREEN_W - 24 * D, y0: top, y1: top + (SCREEN_W - 48 * D) / 3.2 };
})();

function circleButton(ctx, name, cx, cy, sizeDp) {
  circle(ctx, cx, cy, sizeDp * D / 2, 'rgba(0,0,0,0.45)');
  icon(ctx, name, cx, cy, sizeDp * 0.48 * D, '#fff');
}

function scan(ctx, L, a) {
  // The camera feed is a separate layer under this canvas; here only the controls over it.
  statusBar(ctx, { dark: true });
  const rowY = TOP + 30 * D;
  circleButton(ctx, 'back', 30 * D, rowY, 44);
  circleButton(ctx, 'torch', SCREEN_W - 30 * D, rowY, 44);
  const g = SCAN_GUIDE;
  const titleTop = g.y0 - 16 * D - 75;
  // (a soft shadow the app doesn't have, so the words stay readable over a white card on film)
  ctx.save(); ctx.shadowColor = 'rgba(0,0,0,0.55)'; ctx.shadowBlur = 14;
  wrap(ctx, 'Point at the bKash number on the card', SCREEN_W - 56 * D, 28.5, 500)
    .forEach((l, i) => text(ctx, l, 28 * D, base(titleTop + i * 37.5, 28.5, 37.5), { size: 28.5, weight: 500, spacing: -0.3 }));
  ctx.restore();

  // NumberBox: corner brackets, white on the guide, blue on the number in view
  const live = a.live ?? 0;
  const c = a.corners;
  if (c) {
    const col = mixColor('#ffffff', C.accent, live);
    const dist = (p, q) => Math.hypot(q[0] - p[0], q[1] - p[1]);
    const side = (dist(c[3], c[0]) + dist(c[2], c[1])) / 2, top = (dist(c[1], c[0]) + dist(c[2], c[3])) / 2;
    const arm = Math.max(10 * D, Math.min(side * 0.3, top * 0.25));
    stroke(ctx, col, 4 * D, () => {
      for (let i = 0; i < 4; i++) {
        const p = c[i];
        for (const q of [c[i % 2 === 0 ? i + 1 : i - 1], c[3 - i]]) {
          const len = dist(p, q);
          ctx.moveTo(p[0], p[1]); ctx.lineTo(p[0] + (q[0] - p[0]) * arm / len, p[1] + (q[1] - p[1]) * arm / len);
        }
      }
    });
  }
  const statusY = g.y1 + 16 * D + 32 * D;
  ctx.save(); ctx.shadowColor = 'rgba(0,0,0,0.55)'; ctx.shadowBlur = 12;
  text(ctx, live > 0.5 ? 'Hold still' : 'Looking for an 11-digit number…', SCREEN_W / 2, statusY + 9.4, { size: 24, align: 'center', color: 'rgba(255,255,255,0.85)' });
  ctx.restore();

  // controls: from photo, the shutter (its ring turns blue once a number is in view), type it
  const by = BOT - 20 * D - 38 * D;
  circleButton(ctx, 'photo', 24 * D + 28 * D, by, 56);
  circleButton(ctx, 'dialpad', SCREEN_W - 52 * D, by, 56);
  ring(ctx, SCREEN_W / 2, by, 36 * D, mixColor('#ffffff', C.accent, live), 4 * D);
  circle(ctx, SCREEN_W / 2, by, 30 * D, '#fff');
  if (a.pressAt != null && L > a.pressAt) {
    const q = span(L, a.pressAt, a.pressAt + 0.35);
    ctx.save(); ctx.beginPath(); ctx.arc(SCREEN_W / 2, by, 30 * D, 0, Math.PI * 2); ctx.clip();
    circle(ctx, SCREEN_W / 2, by, 30 * D * (0.3 + 0.7 * q), `rgba(0,0,0,${0.14 * (1 - q)})`);
    ctx.restore();
  }
}
function mixColor(a, b, k) {
  const p = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
  const [x, y] = [p(a), p(b)];
  return `rgb(${x.map((v, i) => Math.round(v + (y[i] - v) * clamp(k))).join(',')})`;
}

// ---------- Number (EntryScreens.kt NumberScreen, a scanned number) ----------

function numberScreen(ctx, L, a) {
  statusBar(ctx);
  topBar(ctx, "Shop's bKash number");
  let y = TOP + 64 * D + 8 * D;
  text(ctx, 'From the card', 30, base(y, 21, 28.5), { size: 21, color: C.soft });
  y += 28.5 + 6 * D;
  const ch = 480 / clamp(a.crop ? a.crop.width / a.crop.height : 5.85, 1.5, 6);
  ctx.save();
  rr(ctx, 30, y, 480, ch, 20 * D); ctx.fillStyle = C.surface; ctx.fill(); ctx.clip();
  if (a.crop) ctx.drawImage(a.crop, 30, y, 480, ch);
  ctx.restore();
  ANCHORS.crop = [32, y + ch / 2];
  y += ch + 14 * D;
  text(ctx, 'Number found', 30, base(y, 21, 28.5), { size: 21, color: C.soft });
  y += 28.5 + 8 * D;
  const rh = numberRail(ctx, 30, y, 480);
  ANCHORS.rail = [56, y + rh / 2];
  y += rh + 10 * D;
  text(ctx, 'Check every digit against the photo.', 30, base(y, 21, 28.5), { size: 21, color: C.soft });
  y += 28.5 + 8 * D;
  // Add reference: a white text button under the note (Payment and Send money only)
  text(ctx, 'Add reference', SCREEN_W / 2, y + 36 + 8.5, { size: 24, weight: 600, align: 'center' });
  y += 48 * D + 12 * D;
  const bottom = BOT - 96 * D;
  const h = clamp(((bottom - y) / D - 24) / 4, 40, 64) * D;
  keypad(ctx, { x0: 30, x1: 510, top: bottom - (4 * h + 24 * D), h });
  primaryButton(ctx, 30, BOT - 76 * D, 480, 'Continue', { press: pressCurve(L, a.continueAt, 0.12, 0.2) });
}

// ---------- Amount (EntryScreens.kt AmountScreen) ----------

function amountScreen(ctx, L, a) {
  statusBar(ctx);
  topBar(ctx, 'Pay shop');
  // To shop + the number, with Change across from it
  const rowTop = TOP + 64 * D + 8 * D;
  const rowH = 6 * D + 28.5 + 2 * D + 39 + 6 * D;
  text(ctx, 'To shop', 30, base(rowTop + 6 * D, 21, 28.5), { size: 21, color: C.soft });
  compactNumber(ctx, 30, base(rowTop + 6 * D + 28.5 + 2 * D, 30, 39));
  const cw = measure(ctx, 'Change', 21, 500) + 28 * D;
  const cy = rowTop + rowH / 2;
  ctx.fillStyle = C.raised; rr(ctx, 510 - cw, cy - 18 * D, cw, 36 * D, 18 * D); ctx.fill();
  text(ctx, 'Change', 510 - cw / 2, cy + 7.75, { size: 21, weight: 500, align: 'center' });

  // the amount sits centred just above its keypad; the pair hugs the bottom
  const colBottom = BOT - 18 - 72 - 6 - 84 - 30;
  const kh = 64 * D;
  const padTop = colBottom - (4 * kh + 24 * D);
  const rowBottom = padTop - 28 * D - 6 * D;
  const typed = a.keys.filter((k) => L >= k.at).map((k) => k.key).join('');
  const shown = typed || '0';
  const aw = measure(ctx, shown, 114, 500, -3);
  const tkw = measure(ctx, 'TK', 39, 500);
  const caretW = 3 * D, caretPad = 4 * D;
  const total = aw + caretPad * 2 + caretW + 10 * D + tkw;
  const ax = SCREEN_W / 2 - total / 2;
  const baseline = rowBottom - 0.39 * 0.75 * 114;
  text(ctx, shown, ax, baseline, { size: 114, weight: 500, spacing: -3, color: typed ? C.ink : C.line });
  ANCHORS.amount = [ax - 6, baseline - 40];
  // the caret blinks 500/500 ms, solid again after every key
  const last = a.keys.filter((k) => L >= k.at).pop();
  const since = L - (last ? last.at : 0);
  if (since % 1 < 0.5) {
    const chh = 0.75 * 114;
    ctx.fillStyle = C.accent; rr(ctx, ax + aw + caretPad, rowBottom - 0.39 * chh - chh, caretW, chh, caretW / 2); ctx.fill();
  }
  const tkTop = rowBottom - 16 * D - 50.7;
  text(ctx, 'TK', ax + aw + caretPad * 2 + caretW + 10 * D, base(tkTop, 39), { size: 39, weight: 500, color: C.soft });
  keypad(ctx, { x0: 30, x1: 510, top: padTop, h: kh, presses: a.keys, L });
  const ready = typed.length > 0;
  primaryButton(ctx, 30, colBottom + 30, 480, ready ? `Pay ${typed} TK` : 'Pay', { enabled: ready, press: pressCurve(L, a.payAt, 0.12, 0.2) });
  textAction(ctx, 'Cancel', SCREEN_W / 2, BOT - 18 - 36);
}

// ---------- Run (RunOverlay.kt: the PIN, then the step list, then Confirming) ----------

const RUN_X = 24 * D;
const RUN_TOP = TOP + 20 * D;
const RUN_BOTTOM = BOT - 20 * D;
const CONTENT_TOP = RUN_TOP + 37.5 + 109.2 + 12 * D + 28.5 + 2 * D + 39 + 24 * D;

function runHeader(ctx, verb) {
  let y = RUN_TOP;
  text(ctx, verb, RUN_X, base(y, 28.5, 37.5), { size: 28.5, weight: 500, color: C.soft, spacing: -0.3 });
  y += 37.5;
  amountText(ctx, RUN_X, base(y, 84));
  y += 109.2 + 12 * D;
  text(ctx, 'To shop', RUN_X, base(y, 21, 28.5), { size: 21, color: C.soft });
  y += 28.5 + 2 * D;
  compactNumber(ctx, RUN_X, base(y, 30, 39));
}

const PIN = { dotsY: 0, holdTop: RUN_BOTTOM - 72 - 6 - 84 };
function pinBody(ctx, L, a, { done = false } = {}) {
  const n = done ? 5 : a.keys.filter((k) => L >= k.at).length;
  const cancelY = RUN_BOTTOM - 36;
  const holdTop = PIN.holdTop;
  const padBottom = holdTop - 12 * D;
  const kh = 64 * D;
  const padTop = padBottom - (4 * kh + 24 * D);
  const labelTop = padTop - 16 * D - 28.5;
  const dotsY = labelTop - 14 * D - 8 * D;
  // the dots: filled in accent; the next empty one has an accent ring
  for (let i = 0; i < 5; i++) {
    const x = SCREEN_W / 2 + (i - 2) * 36 * D;
    const k = a.keys[i];
    const fillK = done ? 1 : k ? span(L, k.at, k.at + 0.12) : 0;
    const ringK = done ? 1 : i <= n ? (i === 0 ? 1 : span(L, a.keys[i - 1].at, a.keys[i - 1].at + 0.12)) : 0;
    if (fillK > 0) circle(ctx, x, dotsY, 8 * D, `rgba(61,126,255,${fillK})`);
    ring(ctx, x, dotsY, 7 * D, mixColor('#3a3a3d', C.accent, ringK), 2 * D);
  }
  ANCHORS.dots = [SCREEN_W / 2 - 72 * D - 14, dotsY];
  text(ctx, 'Enter your PIN', SCREEN_W / 2, base(labelTop, 21, 28.5), { size: 21, color: C.soft, align: 'center' });
  // Use fingerprint sits left of 0 until the first digit
  keypad(ctx, { x0: RUN_X, x1: SCREEN_W - RUN_X, top: padTop, h: kh, presses: a.keys, L, fingerprint: n === 0 && !done });

  // HoldToConfirm: grey until the PIN is in, then the one blue button; the hold sweeps a deeper blue across it
  const ready = n >= 5;
  const hold = done ? 1 : a.holdAt != null ? span(L, a.holdAt, a.holdAt + a.holdFor) : 0;
  const finished = done || (a.holdAt != null && L >= a.holdAt + a.holdFor);
  const readyK = done ? 1 : span(L, a.keys[4].at, a.keys[4].at + 0.18);
  const w = SCREEN_W - 2 * RUN_X, h = 56 * D;
  ctx.save();
  rr(ctx, RUN_X, holdTop, w, h, h / 2);
  ctx.fillStyle = mixColor(C.raised, C.accent, readyK); ctx.fill();
  ctx.clip();
  if (hold > 0) { ctx.fillStyle = '#2c5ab8'; ctx.fillRect(RUN_X, holdTop, w * hold, h); }
  ctx.restore();
  const label = hold > 0 && !finished ? 'Keep holding…' : 'Hold to pay';
  text(ctx, label, SCREEN_W / 2, holdTop + h / 2 + 8.5, { size: 24, weight: 600, align: 'center', color: mixColor(C.soft, '#ffffff', readyK) });
  ANCHORS.hold = [RUN_X + 6, holdTop + h / 2];
  // the thumb on the button while it holds
  if (!done && a.holdAt != null && L >= a.holdAt - 0.05 && L < a.holdAt + a.holdFor + 0.25) {
    const k = span(L, a.holdAt - 0.05, a.holdAt + 0.05) * (1 - span(L, a.holdAt + a.holdFor + 0.05, a.holdAt + a.holdFor + 0.25));
    circle(ctx, SCREEN_W / 2 + 40, holdTop + h / 2, 46 + 4 * Math.sin(L * 9), `rgba(255,255,255,${0.12 * k})`);
  }
  textAction(ctx, 'Cancel', SCREEN_W / 2, cancelY);
}

function pinScreen(ctx, L, a) {
  statusBar(ctx);
  runHeader(ctx, 'Pay');
  pinBody(ctx, L, a);
}

const STEP_LINES = [
  ['Opening bKash menu', 'Opened bKash menu'],
  ['Choosing Payment', 'Chose Payment'],
  ['Entering shop number', 'Entered shop number'],
  ['Entering amount', 'Entered amount'],
  ['Adding reference', 'Added reference'],
];
function progressBody(ctx, L, a) {
  const shown = a.steps.filter((t) => L >= t).length;
  const labelTop = RUN_BOTTOM - 72 - 8 * D - 28.5;
  const listH = 5 * 24 * D + 4 * 18 * D;
  const top = CONTENT_TOP + (labelTop - CONTENT_TOP - listH) * 0.4 / 1.4;
  STEP_LINES.forEach(([now, past], i) => {
    const cy = top + i * 42 * D + 12 * D;
    const done = i < shown, active = i === shown;
    if (done) {
      const at = a.steps[i];
      const s = 0.92 + 0.08 * spring(L - at, 1, 1500);
      ctx.save(); ctx.globalAlpha *= span(L, at, at + 0.16);
      ctx.translate(36 + 18, cy); ctx.scale(s, s); ctx.translate(-(36 + 18), -cy);
      circle(ctx, 54, cy, 12 * D, C.accent);
      check(ctx, 54, cy, 16 * D, 2.2 * D, fastOutSlowIn(span(L, at, at + 0.38)));
      ctx.restore();
    } else if (active) spinner(ctx, 54, cy, 22 * D, 2.5 * D, L);
    else circle(ctx, 54, cy, 5 * D, C.raised);
    text(ctx, done ? past : now, 36 + 24 * D + 14 * D, cy + 9.4, { size: 24, color: done || active ? C.ink : C.soft });
  });
  text(ctx, 'Keep Chalaiden open · about 10 seconds', SCREEN_W / 2, base(labelTop, 21, 28.5), { size: 21, color: C.soft, align: 'center' });
  textAction(ctx, 'Cancel', SCREEN_W / 2, RUN_BOTTOM - 36);
}
function waitingBody(ctx, L, title) {
  const h = 48 * D + 18 * D + 37.5 + 34.5;
  const top = CONTENT_TOP + (RUN_BOTTOM - CONTENT_TOP - h) / 2;
  spinner(ctx, SCREEN_W / 2, top + 24 * D, 48 * D, 3.5 * D, L);
  text(ctx, title, SCREEN_W / 2, base(top + 66 * D, 28.5, 37.5), { size: 28.5, weight: 500, align: 'center', spacing: -0.3 });
  text(ctx, "Don't close Chalaiden.", SCREEN_W / 2, base(top + 66 * D + 37.5, 24, 34.5), { size: 24, color: C.soft, align: 'center' });
}

/** AnimatedContent inside the run screen: out fades in 140 ms; in fades in 200 ms after 50 ms, rising 1/14. */
function phaseIn(ctx, k, draw) {
  const a = clamp((k - 0.05) / 0.2);
  if (a <= 0) return;
  const rise = 1 - fastOutSlowIn(clamp(k / 0.26));
  ctx.save(); ctx.globalAlpha *= a; ctx.translate(0, rise * (RUN_BOTTOM - CONTENT_TOP) / 14); draw(); ctx.restore();
}
function phaseOut(ctx, k, draw) {
  const a = 1 - clamp(k / 0.14);
  if (a <= 0) return;
  ctx.save(); ctx.globalAlpha *= a; draw(); ctx.restore();
}

function runScreen(ctx, L, a) {
  statusBar(ctx);
  // The hold has gone through: "Pay" becomes "Paying" and the step list replays, each line at least 400 ms.
  runHeader(ctx, 'Paying');
  const c = a.confirmAt;
  if (L < c) {
    if (a.pin) phaseOut(ctx, L, () => pinBody(ctx, L, a.pin, { done: true }));
    phaseIn(ctx, L, () => progressBody(ctx, L, a));
  } else {
    phaseOut(ctx, L - c, () => progressBody(ctx, L, a));
    phaseIn(ctx, L - c, () => waitingBody(ctx, L, 'Confirming with bKash…'));
  }
}

// ---------- Paid (ResultScreen.kt, carried in by the distortion wave) ----------

const TRX = 'BKH7Q2M9XE';
function resultScreen(ctx, L, a) {
  statusBar(ctx);
  const room = RUN_BOTTOM - 72 - 6 - 84 - RUN_TOP;
  const contentH = 16 * D + 64 * D + 20 * D + 52.5 + 4 * D + 34.5 + 109.2 + 16 * D + 28.5 + 2 * D + 39 + 20 * D + 3 * (8 * D + 34.5) + 16 * D;
  let y = RUN_TOP + (room - contentH) * 0.35 + 16 * D;
  // the badge waits for the wave to uncover it, then springs in from 85% and draws its tick
  const b = L - (a.badgeAt ?? 0);
  if (b > 0) {
    const s = 0.85 + 0.15 * spring(b, 0.6, 400);
    const cx = RUN_X + 32 * D, cy = y + 32 * D;
    ctx.save(); ctx.globalAlpha *= clamp(b / 0.16);
    ctx.translate(cx, cy); ctx.scale(s, s); ctx.translate(-cx, -cy);
    circle(ctx, cx, cy, 32 * D, C.accent);
    check(ctx, cx, cy, 64 * D * 0.56, 3 * D, fastOutSlowIn(span(b, 0.12, 0.5)));
    ctx.restore();
  }
  y += 64 * D + 20 * D;
  text(ctx, 'Paid', RUN_X, base(y, 45, 52.5), { size: 45, weight: 600, spacing: -0.9 });
  y += 52.5 + 4 * D;
  text(ctx, 'Show this screen to the shop.', RUN_X, base(y, 24, 34.5), { size: 24, color: C.soft });
  y += 34.5;
  amountText(ctx, RUN_X, base(y, 84));
  y += 109.2 + 16 * D;
  text(ctx, 'To shop', RUN_X, base(y, 21, 28.5), { size: 21, color: C.soft });
  y += 28.5 + 2 * D;
  compactNumber(ctx, RUN_X, base(y, 30, 39));
  y += 39 + 20 * D;
  [['TrxID', TRX], ['Time', '9:12 PM'], ['Date', '8 Nov 2026']].forEach(([k, v]) => {
    const bl = base(y + 4 * D, 24, 34.5);
    text(ctx, k, RUN_X, bl, { size: 24, color: C.soft });
    text(ctx, v, SCREEN_W - RUN_X, bl, { size: 24, align: 'right' });
    y += 8 * D + 34.5;
  });
  primaryButton(ctx, RUN_X, PIN.holdTop, SCREEN_W - 2 * RUN_X, 'Done');
  textAction(ctx, 'Share receipt', SCREEN_W / 2, RUN_BOTTOM - 36);
}

// ---------- the distortion wave (wave/DistortionWave.kt), approximated in 2D ----------

const WAVE_COLORS = ['#FFC915', '#7EC4FF', '#B428E6', '#EB64A0', '#FFB07A', '#9AA0FF', '#7FD9EE'];
const WAVE_SRC = { cx: SCREEN_W / 2, cy: PIN.holdTop + 42, rx: SCREEN_W / 2 - RUN_X, ry: 42 };
export const WAVE = { anticipation: 0.25, travel: 2.28, length: 3.2 };
const DOTS = Array.from({ length: 64 }, (_, i) => {
  const r = (k) => { const x = Math.sin(i * 127.1 + k * 311.7) * 43758.5453; return x - Math.floor(x); };
  return { x: 20 + r(1) * 500, lag: -30 + r(2) * 220, speed: 0.75 + r(3) * 0.4, phase: r(4) * 6.28, life: 1.2 + r(5) * 1.0 };
});
function ellipsePath(ctx, rx, ry) {
  ctx.beginPath(); ctx.ellipse(WAVE_SRC.cx, WAVE_SRC.cy, Math.max(1, rx), Math.max(1, ry), 0, 0, Math.PI * 2);
}
function paletteGradient(ctx, shift) {
  const g = ctx.createLinearGradient(-SCREEN_W + shift, 0, SCREEN_W + shift, SCREEN_H * 0.3);
  const cols = [...WAVE_COLORS, ...WAVE_COLORS];
  cols.forEach((c, i) => g.addColorStop(i / (cols.length - 1), c));
  return g;
}

// ---------- the phone UI ----------

const DRAW = { home, scan, number: numberScreen, amount: amountScreen, pin: pinScreen, run: runScreen, result: resultScreen };

export class PhoneUI {
  constructor() {
    const make = () => { const c = document.createElement('canvas'); c.width = SCREEN_W * S; c.height = SCREEN_H * S; return c; };
    this.canvas = make();
    this.ctx = this.canvas.getContext('2d');
    this.old = make(); // the screen the wave carries away
    this.fx = make(); // colour on the front and the edges
  }
  /** state: { screen, L, args, prev?, prevL?, prevArgs?, mix (0..1 through the transition) } */
  draw(st) {
    const ctx = this.ctx;
    ctx.setTransform(S, 0, 0, S, 0, 0);
    ctx.clearRect(0, 0, SCREEN_W, SCREEN_H);
    const moving = st.prev && st.mix < 1;
    const pair = moving ? `${st.prev}>${st.screen}` : '';
    if (pair === 'run>result') {
      this.wave(st);
    } else if (moving && pair !== 'pin>run') {
      // Shared-axis: the new screen slides in a seventh of the width and fades up; the old drifts away and fades.
      const L = st.L, m = navEase(span(L, 0, 0.3));
      const involvesScan = st.screen === 'scan' || st.prev === 'scan';
      if (!involvesScan) { ctx.fillStyle = C.bg; ctx.fillRect(0, 0, SCREEN_W, SCREEN_H); }
      const oldA = 1 - clamp(L / 0.12);
      if (oldA > 0) {
        ctx.save(); ctx.globalAlpha = oldA; ctx.translate(-SCREEN_W / 12 * m, 0);
        if (st.prev !== 'scan' && involvesScan) { ctx.fillStyle = C.bg; ctx.fillRect(0, 0, SCREEN_W, SCREEN_H); }
        DRAW[st.prev](ctx, st.prevL, st.prevArgs ?? {});
        ctx.restore();
      }
      const newA = clamp((L - 0.05) / 0.2);
      ctx.save(); ctx.globalAlpha = newA; ctx.translate(SCREEN_W / 7 * (1 - m), 0);
      if (st.screen !== 'scan') { ctx.fillStyle = C.bg; ctx.fillRect(0, 0, SCREEN_W, SCREEN_H); }
      DRAW[st.screen](ctx, L, st.args ?? {});
      ctx.restore();
    } else {
      if (st.screen !== 'scan') { ctx.fillStyle = C.bg; ctx.fillRect(0, 0, SCREEN_W, SCREEN_H); }
      DRAW[st.screen](ctx, st.L, st.args ?? {});
    }
    // punch-hole camera always on top
    circle(ctx, 270, 35, 9.5, '#050505');
  }

  /**
   * A payment that went through: everything falls toward Done for a moment, then a soft colourful front
   * leaves it and sweeps up the screen, uncovering Paid. Colour lingers on the edges, then clears.
   */
  wave(st) {
    const ctx = this.ctx;
    const L = st.L;
    const { anticipation: A, travel } = WAVE;
    const lt = L - A;
    const q = lt > 0 ? waveEase(lt / travel) : 0;
    const rx = WAVE_SRC.rx + 1700 * q, ry = WAVE_SRC.ry + 2300 * q;

    // the new screen underneath
    ctx.fillStyle = C.bg; ctx.fillRect(0, 0, SCREEN_W, SCREEN_H);
    resultScreen(ctx, L, { badgeAt: A + 0.2 });

    // the old screen, pulled toward the source, cut away inside the front
    const o = this.old.getContext('2d');
    o.setTransform(S, 0, 0, S, 0, 0);
    o.clearRect(0, 0, SCREEN_W, SCREEN_H);
    o.fillStyle = C.bg; o.fillRect(0, 0, SCREEN_W, SCREEN_H);
    o.save();
    const pull = 0.035 * smooth(L / A) * (1 - clamp(lt / 0.4));
    o.translate(WAVE_SRC.cx, WAVE_SRC.cy); o.scale(1 - pull, 1 - pull * 1.3); o.translate(-WAVE_SRC.cx, -WAVE_SRC.cy);
    o.fillStyle = C.bg; o.fillRect(0, 0, SCREEN_W, SCREEN_H);
    if (q > 0.02) o.filter = `blur(${(6 * smooth(q * 3)).toFixed(2)}px)`;
    runScreen(o, st.prevL, st.prevArgs ?? {});
    o.filter = 'none';
    o.restore();
    // the status bar stays put
    o.fillStyle = C.bg; o.fillRect(0, 0, SCREEN_W, 60);
    statusBar(o, { dark: true });
    if (lt > 0) {
      o.save(); o.globalCompositeOperation = 'destination-out'; o.filter = 'blur(14px)';
      ellipsePath(o, rx, ry); o.fillStyle = '#000'; o.fill();
      o.restore();
    }
    ctx.save(); ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.drawImage(this.old, 0, 0); ctx.restore();

    // colour: gathering at the source, then a band on the front with a pink fringe ahead, blue behind
    const f = this.fx.getContext('2d');
    f.setTransform(S, 0, 0, S, 0, 0);
    f.clearRect(0, 0, SCREEN_W, SCREEN_H);
    const shift = L * 260;
    const gather = 0.33 * smooth(L / A) * (1 - clamp(lt / 0.3));
    if (gather > 0) {
      f.save(); f.filter = 'blur(26px)'; f.globalAlpha = gather * 2.2;
      ellipsePath(f, WAVE_SRC.rx + 10, WAVE_SRC.ry + 14); f.fillStyle = paletteGradient(f, shift); f.fill();
      f.restore();
    }
    if (lt > 0) {
      const band = 0.92 * (1 - smooth(lt / 1.1));
      if (band > 0) {
        f.save(); f.filter = 'blur(22px)';
        f.globalAlpha = band; f.lineWidth = 70; f.strokeStyle = paletteGradient(f, shift);
        ellipsePath(f, rx - 20, ry - 20); f.stroke();
        f.globalAlpha = band * 0.7; f.lineWidth = 34; f.strokeStyle = '#FF7AB6';
        ellipsePath(f, rx + 46, ry + 46); f.stroke();
        f.globalAlpha = band * 0.7; f.lineWidth = 60; f.strokeStyle = '#5ABEFF';
        ellipsePath(f, rx - 110, ry - 110); f.stroke();
        f.restore();
      }
      // the colour left on the edges, where the front has passed
      const rim = 0.82 * smooth(lt / 0.3) * (1 - smooth((lt - 0.3) / 2.4));
      if (rim > 0) {
        f.save();
        f.globalAlpha = rim;
        f.filter = 'blur(16px)';
        f.lineWidth = 28 * D;
        const g = f.createLinearGradient(0, SCREEN_H + shift * 0.6, 0, -SCREEN_H + shift * 0.6);
        [...WAVE_COLORS, ...WAVE_COLORS].forEach((c, i, arr) => g.addColorStop(i / (arr.length - 1), c));
        f.strokeStyle = g;
        rr(f, 0, 0, SCREEN_W, SCREEN_H, 60); f.stroke();
        f.filter = 'none';
        f.globalCompositeOperation = 'destination-in';
        ellipsePath(f, rx, ry); f.fillStyle = '#000'; f.fill();
        f.restore();
      }
      // a white hairline on the front
      const hair = 0.9 * (1 - smooth(lt / 0.9));
      if (hair > 0) {
        f.save(); f.globalAlpha = hair; f.lineWidth = 1.5 * D; f.strokeStyle = 'rgba(255,255,255,0.95)';
        ellipsePath(f, rx, ry); f.stroke(); f.restore();
      }
      // tiny white dots thrown out with it
      for (const d of DOTS) {
        const al = (1 - clamp(lt / d.life)) * (0.55 + 0.45 * Math.sin(L * 9 + d.phase));
        if (al <= 0) continue;
        const k = clamp((d.x - WAVE_SRC.cx) / (rx * d.speed), -1, 1);
        const yf = WAVE_SRC.cy - ry * d.speed * Math.sqrt(1 - k * k) + d.lag * (0.4 + lt);
        circle(f, d.x + 8 * Math.sin(L * 3 + d.phase), yf, 1.8 * D / 2 + 0.6, `rgba(255,255,255,${al})`);
      }
    }
    ctx.save(); ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.globalCompositeOperation = 'lighter'; ctx.drawImage(this.fx, 0, 0); ctx.restore();
  }
}

/** An Android-style USSD dialog card, for the "under the hood" beat. */
export function drawUssdCard(prompt, reply, sent = false) {
  const W = 620, H = 470;
  const c = document.createElement('canvas');
  c.width = W * 2; c.height = H * 2;
  const ctx = c.getContext('2d');
  ctx.scale(2, 2);
  ctx.fillStyle = '#2a2b30'; rr(ctx, 0, 0, W, H, 34); ctx.fill();
  ctx.strokeStyle = 'rgba(255,255,255,0.08)'; ctx.lineWidth = 2; rr(ctx, 1, 1, W - 2, H - 2, 33); ctx.stroke();
  const lines = prompt.split('\n');
  const size = lines.length > 5 ? 27 : lines.length > 2 ? 31 : 38;
  const lh = size * 1.3;
  lines.forEach((l, i) => text(ctx, l, 40, 40 + size + i * lh, { size, weight: 500, color: '#f1f1f4' }));
  const fy = H - 168;
  ctx.fillStyle = '#3a3b41'; rr(ctx, 40, fy, W - 80, 70, 16); ctx.fill();
  ctx.strokeStyle = sent ? 'rgba(125,163,255,0.4)' : '#7da3ff'; ctx.lineWidth = 3; rr(ctx, 40, fy, W - 80, 70, 16); ctx.stroke();
  text(ctx, reply, 64, fy + 47, { size: 34, weight: 700, color: '#fff', family: 'GeistMono' });
  text(ctx, 'Cancel', W - 190, H - 42, { size: 27, weight: 600, color: '#9db8ff', align: 'right' });
  text(ctx, 'Send', W - 44, H - 42, { size: 27, weight: 700, color: sent ? '#ffffff' : '#9db8ff', align: 'right' });
  if (sent) { ctx.fillStyle = 'rgba(61,126,255,0.18)'; rr(ctx, W - 130, H - 82, 106, 58, 29); ctx.fill(); }
  return c;
}

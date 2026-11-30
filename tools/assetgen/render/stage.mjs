// Draws stage-effect scenes (the ability battle's display-entity effects, recorded by the plugin's tests) as the client
// would show them: every display interpolated between the transformations it was sent (translation and scale straight,
// rotation the short way round), entity moves over their teleport time, item models with their real textures, tinted
// (tintindex 0 / 1 / 2 = body / core / edge), alpha-blended in spawn order with depth writes (the game does not sort
// them), shaded by the game's two entity lights. Block displays use vanilla textures when a folder of them is given.
//
// Usage: node render/stage.mjs <scenes dir> <models.json> <out dir> [--blocks <dir of block pngs>] [--only <prefix>]
// Writes <out dir>/<scene>/<frame>.png, two frames a tick; tools/abilityfx/stage_preview.py makes the GIFs and sheets.
import { createRequire } from 'node:module';
import { readFileSync, writeFileSync, rmSync, readdirSync, mkdirSync, existsSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const { chromium } = createRequire(import.meta.url)('playwright');
const here = dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const flag = n => { const i = args.indexOf(n); if (i < 0) return null; const v = args[i + 1]; args.splice(i, 2); return v; };
const blocksDir = flag('--blocks'), only = flag('--only');
const sub = Number(flag('--sub') || 2);
const size = (flag('--size') || '640x360').split('x').map(Number);
const [scenesDir, modelsFile, outDir] = args.map(p => resolve(p));
const threeUrl = pathToFileURL(join(here, 'node_modules', 'three', 'build', 'three.module.js')).href;
const [CW, CH] = size;

const html = `<!doctype html><html><body style="margin:0;background:#000">
<canvas id="c" width="${CW}" height="${CH}"></canvas>
<script type="importmap">{"imports":{"three":"${threeUrl}"}}</script>
<script type="module">
import * as THREE from 'three';
const W = ${CW}, H = ${CH};
const renderer = new THREE.WebGLRenderer({ canvas: document.getElementById('c'), antialias: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(1);
// the game multiplies colours as they are stored (no linear-light maths): do the same
THREE.ColorManagement.enabled = false;
renderer.outputColorSpace = THREE.LinearSRGBColorSpace;
const loader = new THREE.TextureLoader();
const texCache = new Map();
function texture(src) {
  if (!texCache.has(src)) texCache.set(src, new Promise(res => loader.load(src, t => {
    t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter; t.colorSpace = THREE.NoColorSpace; t.generateMipmaps = false;
    // an animated strip (frames stacked): its first frame
    const img = t.image;
    if (img.height > img.width && img.height % img.width === 0) { t.repeat.set(1, img.width / img.height); t.offset.set(0, 1 - img.width / img.height); }
    res(t);
  }, undefined, () => res(null))));
  return texCache.get(src);
}
let MODELS = {}, BLOCKS = {};
window.setup = async (models, blocks) => {
  MODELS = models; BLOCKS = blocks;
  for (const m of Object.values(MODELS)) { m.tex = {}; for (const [k, src] of Object.entries(m.textures)) m.tex[k] = await texture(src); }
  for (const [k, src] of Object.entries(BLOCKS)) BLOCKS[k] = await texture(src);
  return true;
};

// the game's entity lights (world space) and how it mixes them
const L0 = new THREE.Vector3(0.2, 1, -0.7).normalize(), L1 = new THREE.Vector3(-0.2, 1, 0.7).normalize();
const shade = n => Math.min(1, (Math.max(0, n.dot(L0)) + Math.max(0, n.dot(L1))) * 0.6 + 0.4);
const NORMAL = { north: [0,0,-1], south: [0,0,1], east: [1,0,0], west: [-1,0,0], up: [0,1,0], down: [0,-1,0] };
function corners(f, a, b) {
  const [x1, y1, z1] = a, [x2, y2, z2] = b;
  return {
    north: [[x2,y2,z1],[x1,y2,z1],[x1,y1,z1],[x2,y1,z1]], south: [[x1,y2,z2],[x2,y2,z2],[x2,y1,z2],[x1,y1,z2]],
    east: [[x2,y2,z2],[x2,y2,z1],[x2,y1,z1],[x2,y1,z2]],  west: [[x1,y2,z1],[x1,y2,z2],[x1,y1,z2],[x1,y1,z1]],
    up: [[x1,y2,z1],[x2,y2,z1],[x2,y2,z2],[x1,y2,z2]],    down: [[x1,y1,z2],[x2,y1,z2],[x2,y1,z1],[x1,y1,z1]],
  }[f];
}
const AX = { x: new THREE.Vector3(1,0,0), y: new THREE.Vector3(0,1,0), z: new THREE.Vector3(0,0,1) };
// the faces of a model in the display's own space (blocks; an item model's pivot 8,8,8 at the origin, turned half round
// about y as the item display renderer does), each {geometry, normal, texture key, tintindex}
function itemFaces(model) {
  const out = [];
  for (const el of model.elements) {
    let rot = null;
    if (el.rotation) rot = { m: new THREE.Matrix4().makeRotationAxis(AX[el.rotation.axis], el.rotation.angle * Math.PI / 180), o: new THREE.Vector3(...el.rotation.origin) };
    for (const [f, face] of Object.entries(el.faces)) {
      const n = new THREE.Vector3(...NORMAL[f]);
      if (rot) n.applyMatrix4(rot.m);
      n.set(-n.x, n.y, -n.z);
      const c = corners(f, el.from, el.to).map(p => {
        const v = new THREE.Vector3(...p);
        if (rot) v.sub(rot.o).applyMatrix4(rot.m).add(rot.o);
        return [-(v.x - 8) / 16, (v.y - 8) / 16, -(v.z - 8) / 16];
      });
      const [u1, v1, u2, v2] = face.uv.map(x => x / 16);
      out.push({ g: quad(c, [[u1, 1 - v1], [u2, 1 - v1], [u2, 1 - v2], [u1, 1 - v2]]), n, tex: model.tex[face.texture.replace('#', '')], tint: face.tintindex });
    }
  }
  return out;
}
function quad(c, uv) {
  const g = new THREE.BufferGeometry(), idx = [0, 3, 2, 0, 2, 1];
  g.setAttribute('position', new THREE.Float32BufferAttribute(idx.flatMap(i => c[i]), 3));
  g.setAttribute('uv', new THREE.Float32BufferAttribute(idx.flatMap(i => uv[i]), 2));
  return g;
}
const FLAT = { magma_block: 0x8a3a12, shroomlight: 0xf0934a, glowstone: 0xd9b56a, sea_lantern: 0xc8e4dc, amethyst_block: 0x8662c0, ice: 0x91b8f5,
  packed_ice: 0x8db4f0, blue_ice: 0x74a8f5, obsidian: 0x140f1e, cobblestone: 0x7f7f7f, stone: 0x7d7d7d, deepslate: 0x505053, dirt: 0x866043,
  white_concrete: 0xcfd5d6, black_concrete: 0x080a0f, yellow_concrete: 0xf1af15, orange_concrete: 0xe06100, light_blue_concrete: 0x2489c7,
  iron_block: 0xdcdcdc, gold_block: 0xf6d03d, quartz_block: 0xece6df, tuff: 0x6c6d66, basalt: 0x505055, blackstone: 0x2a2530, calcite: 0xdfe0dc };
function blockFaces(name) {
  const t = BLOCKS[name] || null;
  return Object.keys(NORMAL).map(f => ({ g: quad(corners(f, [0,0,0], [1,1,1]), [[0,1],[1,1],[1,0],[0,0]]), n: new THREE.Vector3(...NORMAL[f]), tex: t, tint: undefined,
    flat: t ? null : (FLAT[name] ?? 0x9a9a9a), solid: !/glass|ice$/.test(name) }));
}

// ------------------------------------------------------------------------------------------
// The set: sky, floor, the caster and the dummies
// ------------------------------------------------------------------------------------------
function backdrop() {
  const c = document.createElement('canvas'); c.width = 4; c.height = 256;
  const g = c.getContext('2d'), gr = g.createLinearGradient(0, 0, 0, 256);
  gr.addColorStop(0, '#232a4d'); gr.addColorStop(0.5, '#5b4a6e'); gr.addColorStop(0.78, '#c9805c'); gr.addColorStop(1, '#3a2f3a');
  g.fillStyle = gr; g.fillRect(0, 0, 4, 256);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.NoColorSpace; return t;
}
function floorTex() {
  const n = 256, c = document.createElement('canvas'); c.width = c.height = n;
  const g = c.getContext('2d');
  let s = 7; const rnd = () => (s = (s * 16807) % 2147483647) / 2147483647;
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
    const v = 86 + Math.floor(rnd() * 16) + ((x + y) % 2) * 9;
    g.fillStyle = 'rgb(' + v + ',' + (v + 2) + ',' + (v + 8) + ')'; g.fillRect(x * 16, y * 16, 16, 16);
    g.fillStyle = 'rgba(0,0,0,0.22)'; g.fillRect(x * 16, y * 16, 16, 1); g.fillRect(x * 16, y * 16, 1, 16);
  }
  const t = new THREE.CanvasTexture(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(4, 4); t.magFilter = THREE.NearestFilter; t.colorSpace = THREE.NoColorSpace;
  return t;
}
function box(w, h, d, color, x, y, z) {
  const g = new THREE.BoxGeometry(w, h, d), cols = [];
  const n = g.getAttribute('normal'), c = new THREE.Color(color);
  for (let i = 0; i < n.count; i++) { const k = shade(new THREE.Vector3(n.getX(i), n.getY(i), n.getZ(i))); cols.push(c.r * k, c.g * k, c.b * k); }
  g.setAttribute('color', new THREE.Float32BufferAttribute(cols, 3));
  const m = new THREE.Mesh(g, new THREE.MeshBasicMaterial({ vertexColors: true }));
  m.position.set(x, y, z); return m;
}
function figure(kind) {
  const g = new THREE.Group();
  const [skin, shirt, legs] = kind === 'caster' ? [0xc9a586, 0x3f6f9f, 0x2f3550] : [0xb9a27e, 0x8a6b45, 0x5e4a33];
  g.add(box(0.5, 0.5, 0.5, skin, 0, 1.55, 0), box(0.5, 0.7, 0.25, shirt, 0, 0.95, 0), box(0.22, 0.7, 0.24, shirt, -0.37, 0.95, 0), box(0.22, 0.7, 0.24, shirt, 0.37, 0.95, 0),
    box(0.24, 0.6, 0.25, legs, -0.125, 0.3, 0), box(0.24, 0.6, 0.25, legs, 0.125, 0.3, 0));
  if (kind !== 'caster') g.add(box(0.52, 0.12, 0.27, 0xb8433a, 0, 1.2, 0));
  return g;
}

let scene, camera, S, ents, cursor, figs, seq;
window.play = sc => {
  S = sc;
  scene = new THREE.Scene();
  scene.background = backdrop();
  const fl = new THREE.Mesh(new THREE.PlaneGeometry(64, 64), new THREE.MeshBasicMaterial({ map: floorTex() }));
  fl.rotation.x = -Math.PI / 2; fl.position.set(0, (sc.floor ?? 0) - 0.001, 8); scene.add(fl);
  camera = new THREE.PerspectiveCamera(sc.camera.fov || 62, W / H, 0.05, 300);
  camera.position.set(...sc.camera.eye); camera.lookAt(...sc.camera.target); camera.updateMatrixWorld();
  figs = (sc.figures || []).map(f => { const g = figure(f.kind); scene.add(g); return { f, g }; });
  ents = new Map(); cursor = 0; seq = 0;
  S.events.sort((a, b) => a.t - b.t);
  return true;
};
const V3 = a => new THREE.Vector3(...a), Q = a => new THREE.Quaternion(...a);
function build(e) {
  if (e.group) { scene.remove(e.group); e.group.traverse(o => { if (o.material) o.material.dispose(); }); }
  e.group = new THREE.Group(); e.group.matrixAutoUpdate = false; e.meshes = [];
  let faces = [];
  if (e.kind === 'block') faces = blockFaces(e.block);
  else if (e.kind === 'item') { const m = MODELS[e.model]; if (!m) { if (!window.__missing) window.__missing = new Set(); window.__missing.add(e.model); } else faces = (m.faces ??= itemFaces(m)); }
  const tints = e.tint ? [e.tint[1], e.tint[0], e.tint[2]] : [];
  faces.forEach((f, i) => {
    const col = f.tint !== undefined && tints[f.tint] !== undefined ? tints[f.tint] : (f.flat ?? 0xffffff);
    const mat = new THREE.MeshBasicMaterial({ map: f.tex || null, transparent: !f.solid, alphaTest: 0.1, depthWrite: true, side: THREE.FrontSide });
    const mesh = new THREE.Mesh(f.g, mat);
    mesh.renderOrder = e.seq * 64 + i; mesh.userData = { n: f.n, col: new THREE.Color(col) };
    mesh.frustumCulled = false;
    e.group.add(mesh); e.meshes.push(mesh);
  });
  scene.add(e.group);
}
function apply(ev) {
  if (ev.op === 'spawn') {
    const e = { seq: seq++, kind: ev.kind, model: ev.model, block: ev.block, tint: ev.tint, facing: ev.facing,
      p0: V3(ev.pos), p1: V3(ev.pos), pt0: ev.t, pt1: ev.t,
      a: { tr: V3(ev.tr), rot: Q(ev.rot), sc: V3(ev.scale) }, b: { tr: V3(ev.tr), rot: Q(ev.rot), sc: V3(ev.scale) }, xt0: ev.t, xt1: ev.t };
    build(e); ents.set(ev.id, e); return;
  }
  const e = ents.get(ev.id); if (!e) return;
  if (ev.op === 'xf') { e.a = xfAt(e, ev.t); e.b = { tr: V3(ev.tr), rot: Q(ev.rot), sc: V3(ev.scale) }; e.xt0 = ev.t; e.xt1 = ev.t + ev.ticks; }
  else if (ev.op === 'move') { e.p0 = posAt(e, ev.t); e.p1 = V3(ev.pos); e.pt0 = ev.t; e.pt1 = ev.t + ev.ticks; }
  else if (ev.op === 'look') { e.model = ev.model; e.tint = ev.tint; build(e); }
  else if (ev.op === 'remove') { scene.remove(e.group); ents.delete(ev.id); }
}
const frac = (t, a, b) => b <= a ? 1 : Math.min(1, Math.max(0, (t - a) / (b - a)));
function xfAt(e, t) { const k = frac(t, e.xt0, e.xt1); return { tr: e.a.tr.clone().lerp(e.b.tr, k), rot: e.a.rot.clone().slerp(e.b.rot, k), sc: e.a.sc.clone().lerp(e.b.sc, k) }; }
function posAt(e, t) { return e.p0.clone().lerp(e.p1, frac(t, e.pt0, e.pt1)); }
window.frame = t => {
  while (cursor < S.events.length && S.events[cursor].t <= t) apply(S.events[cursor++]);
  for (const { f, g } of figs) {
    let at = f.at;
    if (f.path) { let i = 0; while (i + 1 < f.path.length && f.path[i + 1][0] <= t) i++; const a = f.path[i], b = f.path[Math.min(i + 1, f.path.length - 1)];
      const k = frac(t, a[0], b[0]); at = [1, 2, 3].map(j => a[j] + (b[j] - a[j]) * (b === a ? 0 : k)); }
    g.position.set(...at); g.rotation.y = -(f.yaw || 0) * Math.PI / 180; g.visible = !(f.hideFrom !== undefined && t >= f.hideFrom);
  }
  const camQ = camera.quaternion, yawOnly = new THREE.Quaternion().setFromEuler(new THREE.Euler(0, new THREE.Euler().setFromQuaternion(camQ, 'YXZ').y, 0));
  for (const e of ents.values()) {
    const x = xfAt(e, t), p = posAt(e, t);
    const m = new THREE.Matrix4().compose(x.tr, x.rot, x.sc);
    const bill = e.facing === 'camera' ? camQ : e.facing === 'upright' ? yawOnly : null;
    const w = new THREE.Matrix4().makeTranslation(p.x, p.y, p.z);
    if (bill) w.multiply(new THREE.Matrix4().makeRotationFromQuaternion(bill));
    w.multiply(m);
    e.group.matrix.copy(w); e.group.matrixWorldNeedsUpdate = true;
    const nm = new THREE.Matrix3().getNormalMatrix(w);
    for (const mesh of e.meshes) {
      const n = mesh.userData.n.clone().applyMatrix3(nm).normalize();
      const k = Number.isFinite(n.x) ? shade(n) : 1;
      mesh.material.color.copy(mesh.userData.col).multiplyScalar(k);
    }
  }
  renderer.render(scene, camera);
  return document.getElementById('c').toDataURL('image/png');
};
window.__ready = true;
</script></body></html>`;

const models = JSON.parse(readFileSync(modelsFile, 'utf8'));
const scenes = readdirSync(scenesDir).filter(f => f.endsWith('.json') && f !== 'models.json' && (!only || only.split(',').some(p => f.startsWith(p)))).sort();
const blocks = {};
if (blocksDir) for (const f of scenes) {
  for (const ev of JSON.parse(readFileSync(join(scenesDir, f), 'utf8')).events) {
    if (ev.block && !(ev.block in blocks)) {
      const p = join(blocksDir, ev.block + '.png');
      if (existsSync(p)) blocks[ev.block] = 'data:image/png;base64,' + readFileSync(p).toString('base64');
    }
  }
}
const tmp = join(here, `.stage-${process.pid}.html`);
writeFileSync(tmp, html);
const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--allow-file-access-from-files'] });
try {
  const page = await browser.newPage({ viewport: { width: CW, height: CH } });
  page.on('pageerror', e => console.error('[pageerror]', e.message));
  page.on('console', m => { if (m.type() === 'error') console.error('[console]', m.text()); });
  await page.goto(pathToFileURL(tmp).href);
  await page.waitForFunction(() => window.__ready === true, null, { timeout: 30000 });
  await page.evaluate(([m, b]) => window.setup(m, b), [models, blocks]);
  for (const f of scenes) {
    const sc = JSON.parse(readFileSync(join(scenesDir, f), 'utf8'));
    const dir = join(outDir, sc.name);
    rmSync(dir, { recursive: true, force: true });
    mkdirSync(dir, { recursive: true });
    await page.evaluate(s => window.play(s), sc);
    const frames = sc.ticks * sub;
    for (let i = 0; i < frames; i++) {
      const url = await page.evaluate(t => window.frame(t), i / sub);
      writeFileSync(join(dir, String(i).padStart(4, '0') + '.png'), Buffer.from(url.split(',')[1], 'base64'));
    }
    console.log('stage  ' + sc.name + '  ' + frames + ' frames');
  }
  const missing = await page.evaluate(() => [...(window.__missing || [])]);
  if (missing.length) console.error('models not in models.json: ' + missing.join(', '));
} finally {
  await browser.close();
  rmSync(tmp, { force: true });
}

// Renders a model preview JSON (from build.py) to a PNG from three angles, Minecraft-style face shading.
// Usage: node render/render.mjs <model.preview.json> <out.png>
import { createRequire } from 'node:module';
import { readFileSync, writeFileSync, rmSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const { chromium } = createRequire(import.meta.url)('playwright');
const here = dirname(fileURLToPath(import.meta.url));
const [input, output] = process.argv.slice(2).map(p => resolve(p));
const model = readFileSync(input, 'utf8');
// optional "size": [width, height] of the picture (default 1600 x 1000)
const [CW, CH] = JSON.parse(model).size || [1600, 1000];
// optional "background": a CSS / hex colour (default the dark preview grey)
const BG = JSON.parse(model).background || '#1b1d22';
const threeUrl = pathToFileURL(join(here, 'node_modules', 'three', 'build', 'three.module.js')).href;

const html = `<!doctype html><html><body style="margin:0;background:${BG}">
<canvas id="c" width="${CW}" height="${CH}"></canvas>
<script type="importmap">{"imports":{"three":"${threeUrl}"}}</script>
<script type="module">
import * as THREE from 'three';
const M = ${model};
const W = ${CW}, H = ${CH};
const renderer = new THREE.WebGLRenderer({ canvas: document.getElementById('c'), antialias: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(1); renderer.autoClear = false; renderer.setClearColor(new THREE.Color().setStyle('${BG}', THREE.SRGBColorSpace));
const loader = new THREE.TextureLoader();
const tex = {};
await Promise.all(Object.entries(M.textures).map(([k, src]) => new Promise(res => loader.load(src, t => {
  t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter; t.colorSpace = THREE.SRGBColorSpace; tex[k] = t;
  // optional "repeat": true tiles a texture over a face bigger than 16 (uv past 16): merged faces keep their block grid
  if (M.repeat) t.wrapS = t.wrapT = THREE.RepeatWrapping;
  res();
}))));
const SHADE = { up: 1.0, down: 0.5, north: 0.8, south: 0.8, east: 0.6, west: 0.6 };
// optional "lighting" (art reviews: texture and light looked at apart):
//   "flat"    the texture alone, no light at all
//   "block"   Minecraft's block face shading (as SHADE), multiplied the way the game does (in sRGB)
//   "entity"  the game's light on item / furniture displays: two lights from above (0.2, 1, -0.7) and (-0.2, 1, 0.7),
//             0.4 ambient + 0.6 diffuse (up 1.0, north/south ~0.74, east/west ~0.5, down 0.4); glowing parts stay at 1
// without it the old preview shading (SHADE, three.js linear multiply) is kept for every other sheet
const LIGHTING = M.lighting || null;
const NORMAL = { up: [0,1,0], down: [0,-1,0], north: [0,0,-1], south: [0,0,1], east: [1,0,0], west: [-1,0,0] };
const L0 = new THREE.Vector3(0.2, 1, -0.7).normalize(), L1 = new THREE.Vector3(-0.2, 1, 0.7).normalize();
function lightOf(el, f, rot, post) {
  if (LIGHTING === 'flat' || el.glow || el.shade === false) return 1;
  if (LIGHTING === 'block') return SHADE[f];
  const v = new THREE.Vector3(...NORMAL[f]);
  if (rot) v.applyMatrix4(rot.m);
  for (const r of post) v.applyMatrix4(r.m);
  if (el.matrix) v.applyMatrix4(new THREE.Matrix4().set(...el.matrix).setPosition(0, 0, 0));
  v.normalize();
  return Math.min(1, (Math.max(0, v.dot(L0)) + Math.max(0, v.dot(L1))) * 0.6 + 0.4);
}
function corners(f, a, b) {
  const [x1, y1, z1] = a, [x2, y2, z2] = b;
  return {
    north: [[x2,y2,z1],[x1,y2,z1],[x1,y1,z1],[x2,y1,z1]], south: [[x1,y2,z2],[x2,y2,z2],[x2,y1,z2],[x1,y1,z2]],
    east: [[x2,y2,z2],[x2,y2,z1],[x2,y1,z1],[x2,y1,z2]],  west: [[x1,y2,z1],[x1,y2,z2],[x1,y1,z2],[x1,y1,z1]],
    up: [[x1,y2,z1],[x2,y2,z1],[x2,y2,z2],[x1,y2,z2]],    down: [[x1,y1,z2],[x2,y1,z2],[x2,y1,z1],[x1,y1,z1]],
  }[f];
}
const scene = new THREE.Scene();
const box = new THREE.Box3();
for (const el of M.elements) {
  let rot = null;
  if (el.rotation) {
    const [axis, angle, origin] = el.rotation;
    const ax = { x: new THREE.Vector3(1,0,0), y: new THREE.Vector3(0,1,0), z: new THREE.Vector3(0,0,1) }[axis];
    rot = { m: new THREE.Matrix4().makeRotationAxis(ax, angle * Math.PI / 180), o: new THREE.Vector3(...origin) };
  }
  // optional "post": more rotations [axis, angle, origin] after the element's own (a whole unit turned, a leg swung)
  const post = (el.post || []).map(([axis, angle, origin]) => ({
    m: new THREE.Matrix4().makeRotationAxis({ x: new THREE.Vector3(1,0,0), y: new THREE.Vector3(0,1,0), z: new THREE.Vector3(0,0,1) }[axis],
      angle * Math.PI / 180), o: new THREE.Vector3(...origin) }));
  for (const [f, face] of Object.entries(el.faces)) {
    const c = corners(f, el.from, el.to).map(p => {
      const v = new THREE.Vector3(...p);
      if (rot) v.sub(rot.o).applyMatrix4(rot.m).add(rot.o);
      for (const r of post) v.sub(r.o).applyMatrix4(r.m).add(r.o);
      // optional "matrix": a whole 4 x 4 (row-major) after all that (a posed puppet's limb)
      if (el.matrix) v.applyMatrix4(new THREE.Matrix4().set(...el.matrix));
      box.expandByPoint(v);
      return [v.x, v.y, v.z];
    });
    const [u1, v1, u2, v2] = face.uv.map(n => n / 16);
    const uv = [[u1, 1 - v1], [u2, 1 - v1], [u2, 1 - v2], [u1, 1 - v2]];
    const g = new THREE.BufferGeometry();
    const idx = [0, 3, 2, 0, 2, 1];
    g.setAttribute('position', new THREE.Float32BufferAttribute(idx.flatMap(i => c[i]), 3));
    g.setAttribute('uv', new THREE.Float32BufferAttribute(idx.flatMap(i => uv[i]), 2));
    const s = LIGHTING ? lightOf(el, f, rot, post) : el.glow || el.shade === false ? 1 : SHADE[f];
    const tint = LIGHTING ? new THREE.Color().setRGB(s, s, s, THREE.SRGBColorSpace) : new THREE.Color(s, s, s);
    // optional "opacity" (below 1): see-through (water)
    const see = el.opacity !== undefined && el.opacity < 1 ? { transparent: true, opacity: el.opacity, depthWrite: false } : {};
    scene.add(new THREE.Mesh(g, new THREE.MeshBasicMaterial({ map: tex[face.texture], color: tint, side: THREE.FrontSide, alphaTest: 0.1, ...see })));
  }
}
const center = M.center ? new THREE.Vector3(...M.center) : box.getCenter(new THREE.Vector3());
const radius = M.radius || box.getSize(new THREE.Vector3()).length() / 2;
if (M.grid !== false) {
  // "gridAt": [x, z] where grid lines cross (furniture: [0, 0], so the lines are the cells' edges)
  const grid = new THREE.GridHelper(96, 6, 0x3a3f4a, 0x3a3f4a);
  const [gx, gz] = M.gridAt || [8, 8];
  grid.position.set(gx, -0.01, gz);
  scene.add(grid);
}
const views = M.views || [
  { x: 0, y: 0, w: 1000, h: 1000, az: 38, el: 24, k: 2.6 },
  { x: 1000, y: 0, w: 600, h: 500, az: 215, el: 24, k: 2.9 },
  { x: 1000, y: 500, w: 600, h: 500, az: 95, el: 42, k: 2.9 },
];
for (const v of views) {
  // a view may look at its own centre with its own radius and field of view (scale sheets: one scene, many pieces)
  const vc = v.center ? new THREE.Vector3(...v.center) : center, vr = v.radius || radius;
  const cam = new THREE.PerspectiveCamera(v.fov || 35, v.w / v.h, v.near || 0.1, v.far || 1000);   // near: far-away near-orthographic views keep their depth precision
  const az = v.az * Math.PI / 180, el = v.el * Math.PI / 180, d = vr * v.k;
  cam.position.set(vc.x + Math.sin(az) * Math.cos(el) * d, vc.y + Math.sin(el) * d, vc.z - Math.cos(az) * Math.cos(el) * d);
  cam.lookAt(vc);
  renderer.setViewport(v.x, H - v.y - v.h, v.w, v.h);
  renderer.setScissor(v.x, H - v.y - v.h, v.w, v.h);
  renderer.setScissorTest(true);
  renderer.clear();
  renderer.render(scene, cam);
}
window.__done = true;
</script></body></html>`;

const tmp = join(here, `.render-${process.pid}.html`);   // one per run: renders running side by side must not share it
writeFileSync(tmp, html);
const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--allow-file-access-from-files'] });
try {
  const page = await browser.newPage({ viewport: { width: CW, height: CH } });
  page.on('pageerror', e => console.error('[pageerror]', e.message));
  await page.goto(pathToFileURL(tmp).href);
  await page.waitForFunction(() => window.__done === true, null, { timeout: 30000 });
  await page.locator('#c').screenshot({ path: output });
} finally {
  await browser.close();
  rmSync(tmp, { force: true });
}
console.log('render  ' + output);

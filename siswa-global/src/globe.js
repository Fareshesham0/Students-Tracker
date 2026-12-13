import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';

const R = 1;
const D2R = Math.PI / 180;
const PW = 4.2, PH = 2.1; // flat map size
const GLOBE_DISTANCE = 4.4;
const FLAT_DISTANCE = 5.2;
const ATMOSPHERE_RADIUS = R * 1.16;
const TEX = 'https://cdn.jsdelivr.net/gh/mrdoob/three.js@r169/examples/textures/planets/';

export const COLORS = { crit: '#ff5a6e', warn: '#ffa53d', ok: '#3fdca0', done: '#7d93c9', hub: '#ffd23f' };

const tA = new THREE.Vector3(), tB = new THREE.Vector3();
export function sphereXYZ(lat, lng, r = R, out = new THREE.Vector3()) {
  const phi = (90 - lat) * D2R, th = (lng + 180) * D2R;
  return out.set(-r * Math.sin(phi) * Math.cos(th), r * Math.cos(phi), r * Math.sin(phi) * Math.sin(th));
}
function planeXYZ(lat, lng, lift, out) { return out.set((lng / 180) * PW / 2, (lat / 90) * PH / 2, lift); }
function surface(lat, lng, m, lift = 0, out = new THREE.Vector3()) {
  sphereXYZ(lat, lng, R + lift, tA); planeXYZ(lat, lng, lift, tB);
  return out.copy(tA).lerp(tB, m);
}
const ease = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);

function glowTexture() {
  const c = document.createElement('canvas'); c.width = c.height = 128;
  const g = c.getContext('2d');
  const grd = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  grd.addColorStop(0, 'rgba(255,255,255,1)'); grd.addColorStop(0.18, 'rgba(255,255,255,0.95)');
  grd.addColorStop(0.3, 'rgba(255,255,255,0.35)'); grd.addColorStop(1, 'rgba(255,255,255,0)');
  g.fillStyle = grd; g.fillRect(0, 0, 128, 128);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}
function ringTexture() {
  const c = document.createElement('canvas'); c.width = c.height = 128;
  const g = c.getContext('2d');
  g.strokeStyle = 'white'; g.lineWidth = 6; g.beginPath(); g.arc(64, 64, 56, 0, Math.PI * 2); g.stroke();
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}

const earthVS = /* glsl */`
varying vec2 vUv; varying vec3 vN; varying vec3 vW;
void main(){ vUv = uv; vN = normalize(normal); vec4 w = modelMatrix * vec4(position,1.); vW = w.xyz; gl_Position = projectionMatrix * viewMatrix * w; }`;
const earthFS = /* glsl */`
uniform sampler2D dayMap, nightMap, specMap; uniform vec3 sunDir, camPos; uniform float uNight, uFlat, uReady, uLight;
varying vec2 vUv; varying vec3 vN; varying vec3 vW;
void main(){
  vec3 n = normalize(vN); vec3 L = normalize(sunDir); vec3 V = normalize(camPos - vW);
  float d = mix(dot(n, L), 0.75, uFlat);
  float day = smoothstep(-0.12, 0.32, d);
  vec3 dayC = texture2D(dayMap, vUv).rgb;
  vec3 nightC = texture2D(nightMap, vUv).rgb;
  float water = texture2D(specMap, vUv).r;
  // procedural fallback while textures load / if offline
  vec3 fallback = mix(vec3(0.02,0.07,0.22), vec3(0.05,0.16,0.38), smoothstep(-0.6,0.9,n.y));
  dayC = mix(fallback, dayC, uReady);
  dayC = mix(dayC, dayC * vec3(0.82,0.92,1.15), water * 0.6); // bluer oceans
  float ocean = mix(1.0, smoothstep(0.15, 0.65, water), uReady);
  dayC = mix(dayC, vec3(0.28, 0.38, 0.49), ocean * uLight * 0.86);
  vec3 lit = dayC * (0.28 + 1.05 * max(d, 0.0));
  vec3 nightBase = dayC * 0.06 + vec3(0.004, 0.012, 0.04);
  vec3 lights = nightC * vec3(1.0, 0.78, 0.45) * 2.2 * uNight;
  vec3 col = mix(nightBase + lights, lit, day);
  vec3 H = normalize(L + V);
  col += vec3(0.55, 0.75, 1.0) * pow(max(dot(n, H), 0.0), 38.0) * water * 0.55 * day * (1.0 - uFlat);
  float f = pow(1.0 - max(dot(n, V), 0.0), 2.6) * (1.0 - uFlat);
  col += mix(vec3(0.22, 0.48, 1.0) * 0.75, vec3(0.56, 0.66, 0.78) * 0.22, uLight) * f;
  gl_FragColor = vec4(col, 1.0);
  #include <colorspace_fragment>
}`;

const atmoVS = /* glsl */`varying vec3 vN; varying vec3 vP; void main(){ vN = normalize(normalMatrix * normal); vec4 p = modelViewMatrix * vec4(position,1.); vP = p.xyz; gl_Position = projectionMatrix * p; }`;
const atmoFS = /* glsl */`uniform vec3 color; uniform float opacity; varying vec3 vN; varying vec3 vP;
void main(){
  // back faces: f is 0 at the halo's outer edge and about 0.5 where it meets the Earth's limb
  float f = dot(normalize(vN), normalize(vP));
  float i = pow(smoothstep(0.0, 0.5, f), 2.2) * 1.1;
  gl_FragColor = vec4(color, i * opacity);
}`;

const arcVS = /* glsl */`varying vec2 vUv; void main(){ vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.); }`;
const arcFS = /* glsl */`uniform vec3 color; uniform float time, speed, offset, draw, opacity, pulse; varying vec2 vUv;
void main(){
  if (vUv.x > draw) discard;
  float head = fract(time * speed + offset);
  float dx = head - vUv.x; if (dx < 0.) dx += 1.;
  float trail = exp(-dx * 9.0) * pulse;
  // fade in at the country and out well before the hub, so the arcs don't pile up into one bright knot there
  float ends = smoothstep(0.0, 0.04, vUv.x) * (1.0 - 0.85 * smoothstep(0.55, 1.0, vUv.x));
  float a = (0.38 + trail * 1.6) * opacity * ends;
  gl_FragColor = vec4(color * (1.0 + trail * 0.8), a);
}`;

export class Globe {
  constructor(container) {
    this.el = container;
    this.morph = 0; // 0 = globe, 1 = flat map
    this.theme = 'dark';
    this.tweens = [];
    this.time = 0;
    this.arcs = new Map();
    this.markers = new Map();
    this.onFrame = null;
    this.onPick = null;
    this.view = null;     // free area between the panels, in canvas pixels: {x, y, w, h}
    this.flatBox = { cx: 0, cy: 0, w: PW, h: PH }; // part of the flat map to frame in 2D (fitted to the data)

    const renderer = this.renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
    renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
    renderer.setClearColor(0x000000, 0);
    container.appendChild(renderer.domElement);

    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(38, 1, 0.01, 100);
    this.camera.position.copy(sphereXYZ(18, 75, 9));
    this.controls = new OrbitControls(this.camera, renderer.domElement);
    Object.assign(this.controls, { enableDamping: true, dampingFactor: 0.06, rotateSpeed: 0.45, zoomSpeed: 0.7, enablePan: false, minDistance: 1.45, maxDistance: 7, autoRotate: true, autoRotateSpeed: 0.35 });
    this.controls.addEventListener('start', () => { this.userActive = true; this.controls.autoRotate = false; });

    this.buildEarth();
    this.buildAtmosphere();
    this.buildClouds();
    this.buildStars();
    this.glowTex = glowTexture();
    this.ringTex = ringTexture();
    this.markerGroup = new THREE.Group(); this.scene.add(this.markerGroup);
    this.arcGroup = new THREE.Group(); this.scene.add(this.arcGroup);

    this.raycaster = new THREE.Raycaster();
    this.pointer = new THREE.Vector2();
    this.bindPointer();
    new ResizeObserver(() => this.resize()).observe(container);
    this.resize();
    this.clock = new THREE.Clock();
    renderer.setAnimationLoop(() => this.frame());
  }

  // ------------------------------------------------------------ scene pieces
  buildEarth() {
    const W = 200, H = 100, n = (W + 1) * (H + 1);
    const sph = new Float32Array(n * 3), pla = new Float32Array(n * 3), uv = new Float32Array(n * 2);
    const v = new THREE.Vector3();
    for (let j = 0, k = 0; j <= H; j++) {
      const lat = 90 - (j / H) * 180;
      for (let i = 0; i <= W; i++, k++) {
        const lng = -180 + (i / W) * 360;
        sphereXYZ(lat, lng, R, v); sph.set([v.x, v.y, v.z], k * 3);
        planeXYZ(lat, lng, 0, v); pla.set([v.x, v.y, v.z], k * 3);
        uv.set([i / W, 1 - j / H], k * 2);
      }
    }
    const idx = [];
    for (let j = 0; j < H; j++) for (let i = 0; i < W; i++) {
      const a = j * (W + 1) + i, b = a + W + 1;
      idx.push(a, b, a + 1, b, b + 1, a + 1);
    }
    const geo = new THREE.BufferGeometry();
    geo.setIndex(idx);
    geo.setAttribute('position', new THREE.BufferAttribute(sph.slice(), 3));
    geo.setAttribute('normal', new THREE.BufferAttribute(sph.slice(), 3));
    geo.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
    this.earthData = { sph, pla, n };

    const loader = new THREE.TextureLoader();
    const blank = new THREE.DataTexture(new Uint8Array([0, 0, 0, 255]), 1, 1); blank.needsUpdate = true;
    this.earthMat = new THREE.ShaderMaterial({
      vertexShader: earthVS, fragmentShader: earthFS, side: THREE.DoubleSide,
      uniforms: {
        dayMap: { value: blank }, nightMap: { value: blank }, specMap: { value: blank },
        sunDir: { value: new THREE.Vector3(1, 0.3, 1) }, camPos: { value: new THREE.Vector3() },
        uNight: { value: 1 }, uFlat: { value: 0 }, uReady: { value: 0 }, uLight: { value: 0 },
      },
    });
    let loaded = 0;
    const load = (file, key, srgb = true) => loader.load(TEX + file, (t) => {
      if (srgb) t.colorSpace = THREE.SRGBColorSpace;
      t.anisotropy = this.renderer.capabilities.getMaxAnisotropy();
      this.earthMat.uniforms[key].value = t;
      if (++loaded === 3) this.tween(1200, (k) => { this.earthMat.uniforms.uReady.value = k; });
    }, undefined, () => console.warn('Texture failed to load, using fallback:', file));
    load('earth_atmos_2048.jpg', 'dayMap');
    load('earth_lights_2048.png', 'nightMap');
    load('earth_specular_2048.jpg', 'specMap', false);

    this.earth = new THREE.Mesh(geo, this.earthMat);
    this.scene.add(this.earth);
  }

  buildAtmosphere() {
    this.atmoMat = new THREE.ShaderMaterial({
      vertexShader: atmoVS, fragmentShader: atmoFS, side: THREE.BackSide, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
      uniforms: { color: { value: new THREE.Color('#3d7bff') }, opacity: { value: 1 } },
    });
    this.atmo = new THREE.Mesh(new THREE.SphereGeometry(ATMOSPHERE_RADIUS, 96, 64), this.atmoMat);
    this.scene.add(this.atmo);
  }

  buildClouds() {
    const mat = new THREE.MeshLambertMaterial({ transparent: true, opacity: 0, depthWrite: false });
    new THREE.TextureLoader().load(TEX + 'earth_clouds_1024.png', (t) => { t.colorSpace = THREE.SRGBColorSpace; mat.alphaMap = t; mat.color.set('#ffffff'); mat.needsUpdate = true; this.cloudReady = true; });
    this.clouds = new THREE.Mesh(new THREE.SphereGeometry(R * 1.008, 96, 64), mat);
    this.scene.add(this.clouds);
    this.sun = new THREE.DirectionalLight('#ffffff', 2.2);
    this.scene.add(this.sun, new THREE.AmbientLight('#7f9cff', 0.15));
  }

  buildStars() {
    const n = 2600, p = new Float32Array(n * 3), s = new Float32Array(n);
    const v = new THREE.Vector3();
    for (let i = 0; i < n; i++) {
      v.randomDirection().multiplyScalar(30 + Math.random() * 25); p.set([v.x, v.y, v.z], i * 3);
      s[i] = Math.random() ** 3;
    }
    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.BufferAttribute(p, 3));
    geo.setAttribute('size', new THREE.BufferAttribute(s, 1));
    this.starMat = new THREE.ShaderMaterial({
      transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
      uniforms: { opacity: { value: 1 }, time: { value: 0 } },
      vertexShader: `attribute float size; varying float vS; uniform float time; void main(){ vS = size; vec4 mv = modelViewMatrix*vec4(position,1.); gl_PointSize = (1.0 + size*2.6) * (1.0 + 0.25*sin(time*1.5 + position.x)); gl_Position = projectionMatrix*mv; }`,
      fragmentShader: `uniform float opacity; varying float vS; void main(){ float d = length(gl_PointCoord-0.5); float a = smoothstep(0.5,0.0,d); gl_FragColor = vec4(vec3(0.75,0.85,1.0), a*(0.35+vS*0.65)*opacity); }`,
    });
    this.stars = new THREE.Points(geo, this.starMat);
    this.scene.add(this.stars);
  }

  // ------------------------------------------------------------ data layers
  /** groups: [{code, lat, lng, urgency, students}], hub: {lat,lng} */
  setData(groups, hub, { animate = false } = {}) {
    this.hub = hub;
    if (!this.hubSprite) {
      this.hubSprite = this.makeSprite(COLORS.hub, 0.085);
      this.hubRing = this.makeRing(COLORS.hub);
    }
    const seen = new Set();
    groups.forEach((g, i) => {
      seen.add(g.code);
      let m = this.markers.get(g.code);
      if (!m) {
        m = { dot: this.makeSprite(COLORS[g.urgency], 0.05), ring: this.makeRing(COLORS[g.urgency]) };
        this.markers.set(g.code, m);
      }
      Object.assign(m, { lat: g.lat, lng: g.lng, urgency: g.urgency, size: 0.04 + Math.min(0.035, g.students.length * 0.0022) });
      m.dot.material.color.set(COLORS[g.urgency]);
      m.ring.material.color.set(COLORS[g.urgency]);
      // arcs only for countries with students due today; thicker when more are due
      let a = this.arcs.get(g.code);
      if (!g.due) { if (a) { this.arcGroup.remove(a.mesh); a.mesh.geometry.dispose(); a.mesh.material.dispose(); this.arcs.delete(g.code); } return; }
      const width = 0.0026 + Math.min(0.0044, g.due * 0.0009);
      if (a && a.width !== width) { a.width = width; this.buildArc(a); }
      if (!a) {
        a = { from: g, width, uniforms: {
          color: { value: new THREE.Color() }, time: { value: 0 }, speed: { value: 0.18 + Math.random() * 0.08 }, offset: { value: Math.random() },
          draw: { value: animate ? 0 : 1 }, opacity: { value: 1 }, pulse: { value: 1 } } };
        a.mesh = new THREE.Mesh(new THREE.BufferGeometry(), new THREE.ShaderMaterial({ vertexShader: arcVS, fragmentShader: arcFS, uniforms: a.uniforms, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending }));
        this.arcGroup.add(a.mesh);
        this.arcs.set(g.code, a);
        this.buildArc(a);
        if (animate) setTimeout(() => this.tween(1400, (k) => { a.uniforms.draw.value = k; }), 500 + i * 90);
      }
      a.urgency = g.urgency;
      a.uniforms.color.value.set(COLORS[g.urgency]);
      a.uniforms.pulse.value = g.urgency === 'crit' || g.urgency === 'warn' ? 1 : 0.0;
    });
    for (const [code, m] of this.markers) if (!seen.has(code)) { this.markerGroup.remove(m.dot, m.ring); this.markers.delete(code); }
    for (const [code, a] of this.arcs) if (!seen.has(code)) { this.arcGroup.remove(a.mesh); a.mesh.geometry.dispose(); a.mesh.material.dispose(); this.arcs.delete(code); }
    if (this.focusSet) for (const code of this.focusSet) if (!seen.has(code)) this.focusSet.delete(code);
    this.applyFocus();
    // 2D view frames the countries that have students (plus the hub), not the whole world
    const pts = [...groups, hub].map((g) => planeXYZ(g.lat, g.lng, 0, new THREE.Vector3()));
    const xs = pts.map((v) => v.x), ys = pts.map((v) => v.y);
    const pad = 0.28;
    const x0 = Math.max(-PW / 2, Math.min(...xs) - pad), x1 = Math.min(PW / 2, Math.max(...xs) + pad);
    const y0 = Math.max(-PH / 2, Math.min(...ys) - pad), y1 = Math.min(PH / 2, Math.max(...ys) + pad);
    this.flatBox = { cx: (x0 + x1) / 2, cy: (y0 + y1) / 2, w: Math.max(0.8, x1 - x0), h: Math.max(0.5, y1 - y0) };
    this.fitCamera();
  }

  makeSprite(color, size) {
    const s = new THREE.Sprite(new THREE.SpriteMaterial({ map: this.glowTex, color, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending }));
    s.scale.setScalar(size); this.markerGroup.add(s); return s;
  }
  makeRing(color) {
    const s = new THREE.Sprite(new THREE.SpriteMaterial({ map: this.ringTex, color, transparent: true, depthWrite: false, opacity: 0 }));
    s.scale.setScalar(0.05); this.markerGroup.add(s); return s;
  }

  arcPoint(a, b, t, m, out) {
    const va = sphereXYZ(a.lat, a.lng, 1, new THREE.Vector3()), vb = sphereXYZ(b.lat, b.lng, 1, new THREE.Vector3());
    const ang = va.angleTo(vb) || 1e-4;
    const alt = 0.06 + 0.42 * (ang / Math.PI);
    const s1 = Math.sin((1 - t) * ang) / Math.sin(ang), s2 = Math.sin(t * ang) / Math.sin(ang);
    const sp = va.multiplyScalar(s1).add(vb.multiplyScalar(s2)).normalize().multiplyScalar(R * (1.004 + alt * Math.sin(Math.PI * t)));
    const pa = planeXYZ(a.lat, a.lng, 0, new THREE.Vector3()), pb = planeXYZ(b.lat, b.lng, 0, new THREE.Vector3());
    const pp = pa.lerp(pb, t); pp.z = 0.004 + alt * 0.9 * Math.sin(Math.PI * t);
    return out.copy(sp).lerp(pp, m);
  }
  buildArc(a) {
    const pts = [];
    for (let i = 0; i <= 48; i++) pts.push(this.arcPoint(a.from, this.hub, i / 48, this.morph, new THREE.Vector3()));
    const geo = new THREE.TubeGeometry(new THREE.CatmullRomCurve3(pts), 96, a.width || 0.0042, 6, false);
    a.mesh.geometry.dispose(); a.mesh.geometry = geo;
  }

  /** Highlight a set of country codes (null = all). */
  focus(codes) { this.focusSet = codes ? new Set(codes) : null; this.applyFocus(); }
  applyFocus() {
    for (const [code, a] of this.arcs) {
      const target = !this.focusSet ? 1 : this.focusSet.has(code) ? 1.6 : 0.1;
      const from = a.uniforms.opacity.value;
      this.tween(500, (k) => { a.uniforms.opacity.value = from + (target - from) * k; });
    }
    for (const [code, m] of this.markers) m.dim = this.focusSet && !this.focusSet.has(code);
  }

  // ------------------------------------------------------------ camera
  tween(ms, fn, done) {
    const tw = { t0: performance.now(), ms, fn, done };
    this.tweens.push(tw); return tw;
  }
  setMorph(target) {
    if (this.morphTarget === target) return;
    this.morphTarget = target;
    const from = this.morph;
    const flat = target === 1;
    this.controls.autoRotate = false;
    this.controls.enableRotate = !flat;
    this.controls.enablePan = flat;
    this.controls.screenSpacePanning = true;
    this.controls.mouseButtons.LEFT = flat ? THREE.MOUSE.PAN : THREE.MOUSE.ROTATE;
    this.controls.touches.ONE = flat ? THREE.TOUCH.PAN : THREE.TOUCH.ROTATE;
    this.controls.minDistance = flat ? 0.6 : 1.45;
    const camFrom = this.camera.position.clone(), tgtFrom = this.controls.target.clone();
    const b = this.flatBox;
    const camTo = flat ? new THREE.Vector3(b.cx, b.cy, FLAT_DISTANCE) : sphereXYZ(15, 90, GLOBE_DISTANCE);
    const tgtTo = flat ? new THREE.Vector3(b.cx, b.cy, 0) : new THREE.Vector3();
    this.controls.enabled = false;
    this.tween(1500, (k) => {
      const e = ease(k);
      this.morph = from + (target - from) * e;
      this.controls.target.lerpVectors(tgtFrom, tgtTo, e);
      this.camera.position.lerpVectors(camFrom, camTo, e);
      this.applyMorph();
      this.updateCameraProjection();
    }, () => { this.controls.enabled = true; });
  }
  applyMorph() {
    const { sph, pla, n } = this.earthData, m = this.morph;
    const pos = this.earth.geometry.attributes.position.array, nrm = this.earth.geometry.attributes.normal.array;
    for (let i = 0; i < n * 3; i += 3) {
      pos[i] = sph[i] + (pla[i] - sph[i]) * m; pos[i + 1] = sph[i + 1] + (pla[i + 1] - sph[i + 1]) * m; pos[i + 2] = sph[i + 2] + (pla[i + 2] - sph[i + 2]) * m;
      const nx = sph[i] * (1 - m), ny = sph[i + 1] * (1 - m), nz = sph[i + 2] * (1 - m) + m, l = Math.hypot(nx, ny, nz) || 1;
      nrm[i] = nx / l; nrm[i + 1] = ny / l; nrm[i + 2] = nz / l;
    }
    this.earth.geometry.attributes.position.needsUpdate = true;
    this.earth.geometry.attributes.normal.needsUpdate = true;
    this.earth.geometry.computeBoundingSphere();
    this.earthMat.uniforms.uFlat.value = m;
    for (const a of this.arcs.values()) this.buildArc(a);
  }

  /** Fly the camera so (lat,lng) is centred. dist = camera distance in globe mode. */
  flyTo(lat, lng, { dist, ms = 1600 } = {}) {
    this.controls.autoRotate = false;
    this.controls.enabled = false;
    const camFrom = this.camera.position.clone(), tgtFrom = this.controls.target.clone();
    let camTo, tgtTo;
    if (this.morph > 0.5) {
      tgtTo = planeXYZ(lat, lng, 0, new THREE.Vector3());
      camTo = tgtTo.clone().setZ(dist ? dist * 0.7 : Math.min(this.camera.position.z, 2.2));
    } else {
      tgtTo = new THREE.Vector3();
      const d = dist ?? Math.min(camFrom.length(), 3.4);
      camTo = sphereXYZ(lat, lng, d);
    }
    const r0 = camFrom.distanceTo(tgtFrom), r1 = camTo.distanceTo(tgtTo);
    const dirFrom = camFrom.clone().sub(tgtFrom).normalize(), dirTo = camTo.clone().sub(tgtTo).normalize();
    const q = new THREE.Quaternion().setFromUnitVectors(dirFrom, dirTo);
    const qi = new THREE.Quaternion();
    this.tween(ms, (k) => {
      const e = ease(k);
      qi.identity().slerp(q, e);
      const lift = Math.sin(Math.PI * e) * 0.35 * (1 - this.morph); // pull back mid-flight
      this.controls.target.lerpVectors(tgtFrom, tgtTo, e);
      this.camera.position.copy(dirFrom).applyQuaternion(qi).multiplyScalar(r0 + (r1 - r0) * e + lift).add(this.controls.target);
    }, () => { this.controls.enabled = true; });
  }
  zoomBy(f) {
    const t = this.controls.target, from = this.camera.position.clone();
    const dir = from.clone().sub(t);
    const len = THREE.MathUtils.clamp(dir.length() * f, this.controls.minDistance, this.controls.maxDistance);
    const to = t.clone().add(dir.setLength(len));
    this.tween(450, (k) => this.camera.position.lerpVectors(from, to, ease(k)));
  }
  reset() {
    if (this.morph > 0.5) { this.morphTarget = null; this.setMorph(1); return; }
    this.userActive = false;
    this.flyTo(15, 90, { dist: GLOBE_DISTANCE });
    setTimeout(() => { if (!this.userActive) this.controls.autoRotate = true; }, 1700);
  }
  resumeAutoRotate() { this.userActive = false; if (this.morph < 0.5) this.controls.autoRotate = true; }
  intro() {
    const from = this.camera.position.clone(), to = sphereXYZ(15, 88, GLOBE_DISTANCE);
    this.controls.enabled = false;
    this.tween(2600, (k) => this.camera.position.lerpVectors(from, to, ease(k)), () => { this.controls.enabled = true; });
  }

  setTheme(theme) {
    this.theme = theme;
    const dark = theme === 'dark';
    const u = this.earthMat.uniforms;
    const n0 = u.uNight.value, l0 = u.uLight.value, s0 = this.starMat.uniforms.opacity.value;
    this.tween(700, (k) => {
      u.uNight.value = n0 + ((dark ? 1 : 0) - n0) * k;
      u.uLight.value = l0 + ((dark ? 0 : 1) - l0) * k;
      this.starMat.uniforms.opacity.value = s0 + ((dark ? 1 : 0) - s0) * k;
    });
    this.atmoMat.uniforms.color.value.set(dark ? '#3d7bff' : '#acbdcf');
    this.atmoMat.blending = dark ? THREE.AdditiveBlending : THREE.NormalBlending;
    this.atmoMat.needsUpdate = true;
  }

  // ------------------------------------------------------------ projection for HTML labels
  screen(lat, lng, lift = 0.012) {
    const p = surface(lat, lng, this.morph, lift);
    let vis = 1;
    if (this.morph < 1) {
      const toCam = this.camera.position.clone().sub(p).normalize();
      const facing = p.clone().normalize().dot(toCam);
      vis = THREE.MathUtils.lerp(THREE.MathUtils.smoothstep(facing, 0.05, 0.3), 1, this.morph);
    }
    const ndc = p.clone().project(this.camera);
    if (ndc.z > 1 || Math.abs(ndc.x) > 1.2 || Math.abs(ndc.y) > 1.2) vis = 0;
    return { x: (ndc.x * 0.5 + 0.5) * this.w, y: (-ndc.y * 0.5 + 0.5) * this.h, vis };
  }

  bindPointer() {
    const el = this.renderer.domElement;
    let down = null;
    el.addEventListener('pointerdown', (e) => { down = [e.clientX, e.clientY]; });
    el.addEventListener('pointermove', (e) => {
      const hit = this.hit(e);
      el.style.cursor = hit && this.nearest(hit) ? 'pointer' : '';
    });
    el.addEventListener('pointerup', (e) => {
      if (!down || Math.hypot(e.clientX - down[0], e.clientY - down[1]) > 5) return;
      const hit = this.hit(e);
      this.onPick?.(hit ? this.nearest(hit) : null);
    });
  }
  hit(e) {
    const r = this.renderer.domElement.getBoundingClientRect();
    this.pointer.set(((e.clientX - r.left) / r.width) * 2 - 1, -((e.clientY - r.top) / r.height) * 2 + 1);
    this.raycaster.setFromCamera(this.pointer, this.camera);
    const h = this.raycaster.intersectObject(this.earth)[0];
    if (!h) return null;
    return { lat: h.uv.y * 180 - 90, lng: h.uv.x * 360 - 180 };
  }
  nearest({ lat, lng }) {
    let best = null, bd = 7;
    for (const [code, m] of this.markers) {
      const d = Math.hypot(m.lat - lat, (m.lng - lng) * Math.cos(lat * D2R));
      if (d < bd) { bd = d; best = code; }
    }
    return best;
  }

  /** The canvas covers the whole window; rect is the free area between the panels (canvas pixels). */
  setViewport(rect) {
    const v = this.view;
    if (!v) { this.view = { ...rect }; this.fitCamera(); return; }
    this.viewTarget = rect; // eased towards in frame(), so the globe glides when a panel opens
  }
  resize() {
    const { clientWidth: w, clientHeight: h } = this.el;
    if (!w || !h) return;
    this.w = w; this.h = h;
    this.renderer.setSize(w, h);
    this.camera.aspect = w / h;
    this.fitCamera();
  }
  /** Centre both views in the free area and size them to fit it, at their reset distances. */
  fitCamera() {
    const w = this.w, h = this.h;
    if (!w || !h) return;
    const v = this.view && this.view.w > 40 && this.view.h > 40 ? this.view : { x: 0, y: 0, w, h };
    // shift the picture so the camera's centre lands in the middle of the free area
    this.camera.setViewOffset(w, h, w / 2 - (v.x + v.w / 2), h / 2 - (v.y + v.h / 2), w, h);
    const globeHalfAngle = ATMOSPHERE_RADIUS / Math.sqrt(GLOBE_DISTANCE ** 2 - ATMOSPHERE_RADIUS ** 2);
    const globePx = 0.46 * Math.min(v.w, v.h); // globe radius on screen
    this.globeFov = 2 * Math.atan(globeHalfAngle * (h / 2) / globePx) / D2R;
    const b = this.flatBox;
    const worldPerPx = Math.max(b.w / v.w, b.h / v.h) / 0.94;
    this.flatFov = 2 * Math.atan((worldPerPx * h) / (2 * FLAT_DISTANCE)) / D2R;
    this.updateCameraProjection();
  }

  updateCameraProjection() {
    this.camera.fov = THREE.MathUtils.lerp(this.globeFov, this.flatFov, this.morph);
    this.camera.updateProjectionMatrix();
  }

  frame() {
    const dt = Math.min(this.clock.getDelta(), 0.05);
    this.time += dt;
    const now = performance.now();
    this.tweens = this.tweens.filter((tw) => {
      const k = Math.min(1, (now - tw.t0) / tw.ms);
      tw.fn(k);
      if (k >= 1) { tw.done?.(); return false; }
      return true;
    });
    this.controls.update();
    if (this.viewTarget) {
      const v = this.view, t = this.viewTarget; let moving = false;
      for (const k of ['x', 'y', 'w', 'h']) { const d = t[k] - v[k]; if (Math.abs(d) > 0.5) { v[k] += d * Math.min(1, dt * 9); moving = true; } else v[k] = t[k]; }
      this.fitCamera();
      if (!moving) this.viewTarget = null;
    }

    // the sun sits beside the camera so the terminator and city lights show on one limb
    const cam = this.camera.position.clone().sub(this.controls.target).normalize();
    const sun = this.theme === 'dark'
      ? cam.clone().applyAxisAngle(new THREE.Vector3(0, 1, 0), 0.95).add(new THREE.Vector3(0, 0.25, 0)).normalize()
      : cam.clone().applyAxisAngle(new THREE.Vector3(0, 1, 0), 0.15).normalize();
    this.earthMat.uniforms.sunDir.value.copy(sun);
    this.earthMat.uniforms.camPos.value.copy(this.camera.position);
    this.sun.position.copy(sun).multiplyScalar(10);

    const m = this.morph, globe = 1 - m;
    this.atmo.visible = globe > 0.02;
    this.atmoMat.uniforms.opacity.value = globe * (this.theme === 'dark' ? 1 : 0.22);
    this.clouds.visible = this.cloudReady && globe > 0.02;
    this.clouds.material.opacity = globe * (this.theme === 'dark' ? 0.32 : 0.45);
    this.clouds.rotation.y += dt * 0.006;
    this.starMat.uniforms.time.value = this.time;
    this.stars.rotation.y += dt * 0.003;

    const pulse = (this.time % 1.8) / 1.8;
    for (const m2 of this.markers.values()) {
      surface(m2.lat, m2.lng, m, 0.006, m2.dot.position);
      m2.dot.scale.setScalar(m2.size * (m2.dim ? 0.6 : 1));
      m2.dot.material.opacity = m2.dim ? 0.35 : 1;
      m2.ring.position.copy(m2.dot.position);
      const live = (m2.urgency === 'crit' || m2.urgency === 'warn') && !m2.dim;
      m2.ring.scale.setScalar(m2.size * (1 + pulse * 2.6));
      m2.ring.material.opacity = live ? (1 - pulse) * 0.8 : 0;
    }
    if (this.hub) {
      surface(this.hub.lat, this.hub.lng, m, 0.008, this.hubSprite.position);
      this.hubRing.position.copy(this.hubSprite.position);
      const p2 = ((this.time + 0.9) % 1.8) / 1.8;
      this.hubRing.scale.setScalar(0.07 * (1 + p2 * 2.2));
      this.hubRing.material.opacity = (1 - p2) * 0.9;
    }
    for (const a of this.arcs.values()) a.uniforms.time.value = this.time;

    this.renderer.render(this.scene, this.camera);
    this.onFrame?.();
  }
}

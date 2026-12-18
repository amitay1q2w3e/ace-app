import React, {useMemo} from 'react';
import * as THREE from 'three';
import {useLoader, useThree} from '@react-three/fiber';
import {RoomEnvironment} from 'three/examples/jsm/environments/RoomEnvironment.js';
import {staticFile} from 'remotion';
import {
  BODY_BEVEL, BODY_D, BODY_H, BODY_R, BODY_W, RECTS, SCREEN_H, SCREEN_R, SCREEN_W, SCREEN_Z, State, TILE, TILE_CORNER, TILE_D,
  ScreenId, camPosition,
} from '../timeline';
import {deg, mix} from '../anim';
import {
  ACE, MAX_BARS, barsMaterial, extruded, flatGeometry, glintTexture, glowTexture, ringMaterial, roundedRect, shadowTexture, squircle,
  uiMaterial,
} from './lib';

const SCREENS: ScreenId[] = ['qualities', 'video-found', 'downloads', 'audio-only', 'library', 'dark-library'];
const CROPS = ['row1', 'row2', 'row3', 'found-card', 'thumb', 'thumb2', 'player-frame'];

const useTextures = () => {
  const urls = [staticFile('ace-logo.png'), ...SCREENS.map((s) => staticFile(`screens/${s}.png`)), ...CROPS.map((c) => staticFile(`crops/${c}.png`))];
  const tex = useLoader(THREE.TextureLoader, urls) as THREE.Texture[];
  const gl = useThree((s) => s.gl);
  return useMemo(() => {
    for (const t of tex) {
      t.colorSpace = THREE.SRGBColorSpace;
      t.anisotropy = Math.min(8, gl.capabilities.getMaxAnisotropy());
      t.minFilter = THREE.LinearMipmapLinearFilter;
      t.generateMipmaps = true;
      t.needsUpdate = true;
    }
    const screens = Object.fromEntries(SCREENS.map((s, i) => [s, tex[1 + i]])) as Record<ScreenId, THREE.Texture>;
    const crops = Object.fromEntries(CROPS.map((c, i) => [c, tex[1 + SCREENS.length + i]])) as Record<string, THREE.Texture>;
    return {logo: tex[0], screens, crops};
  }, [tex, gl]);
};

const CameraRig: React.FC<{s: State}> = ({s}) => {
  const camera = useThree((st) => st.camera) as THREE.PerspectiveCamera;
  const size = useThree((st) => st.size);
  const p = camPosition(s.cam);
  camera.position.set(p[0], p[1], p[2]);
  camera.up.set(0, 1, 0);
  camera.lookAt(s.cam.target[0], s.cam.target[1], s.cam.target[2]);
  if (s.cam.roll) camera.rotateZ(deg(s.cam.roll));
  camera.fov = 24;
  camera.near = 0.05;
  camera.far = 60;
  const fullH = size.height;
  camera.setViewOffset(size.width, fullH, 0, (-s.cam.shiftY / 1080) * fullH, size.width, fullH);
  camera.updateProjectionMatrix();
  return null;
};

const Environment: React.FC = () => {
  const gl = useThree((s) => s.gl);
  const scene = useThree((s) => s.scene);
  useMemo(() => {
    const pmrem = new THREE.PMREMGenerator(gl);
    const env = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
    scene.environment = env;
    scene.environmentIntensity = 0.55;
    scene.background = new THREE.Color('#000000');
    gl.toneMappingExposure = 1.0;
    pmrem.dispose();
  }, [gl, scene]);
  return null;
};

const Glows: React.FC<{s: State}> = ({s}) => {
  const tex = useMemo(() => glowTexture(), []);
  const mats = useMemo(
    () => [ACE.pink, ACE.violet, ACE.teal].map((c) => new THREE.SpriteMaterial({map: tex, color: c, blending: THREE.AdditiveBlending, depthWrite: false, toneMapped: false, transparent: true})),
    [tex],
  );
  const t = s.f / 30;
  const [tx, ty] = s.cam.target;
  const spots: [number, number, number, number][] = [
    [-1.9 + 0.25 * Math.sin(t * 0.5), 0.8 + 0.15 * Math.cos(t * 0.4), -3.6, 9.5],
    [0.3 + 0.2 * Math.sin(t * 0.33 + 1), 1.4 + 0.1 * Math.sin(t * 0.5), -4.2, 10.5],
    [2.0 + 0.25 * Math.cos(t * 0.45), -0.9 + 0.15 * Math.sin(t * 0.37), -3.6, 9.5],
  ];
  const violetNight = new THREE.Color('#5B2DA8');
  return (
    <>
      {spots.map(([x, y, z, sc], i) => {
        const m = mats[i];
        m.opacity = 0.75 * s.glow * (i === 1 ? 0.85 : 0.7);
        if (i !== 1) m.color.copy([ACE.pink, ACE.violet, ACE.teal][i]).lerp(violetNight, s.glowTint);
        return <sprite key={i} material={m} position={[tx + x, ty + y, z]} scale={[sc, sc, 1]} />;
      })}
    </>
  );
};

const Tile: React.FC<{s: State; logo: THREE.Texture; ui: THREE.Texture}> = ({s, logo, ui}) => {
  const g = useMemo(() => {
    const bevel = 0.05;
    const body = extruded(squircle(TILE - 2 * bevel, 5, 720), TILE_D, bevel, 10, 160);
    const faceSize = TILE - 2 * bevel;
    const face = flatGeometry(squircle(faceSize, 5, 720), faceSize, faceSize, 160);
    // The light line rides on the outside of the bevel, at its 45-degree point, so it never cuts into the body.
    const ringR = 0.0075;
    const ringOff = bevel * Math.SQRT1_2 + ringR * 0.75;
    const pts = squircle(TILE - 2 * bevel + 2 * ringOff, 5, 720).getPoints().map((v) => new THREE.Vector3(v.x, v.y, TILE_D / 2 + ringOff));
    const ring = new THREE.TubeGeometry(new THREE.CatmullRomCurve3(pts, true), 2160, ringR, 12, true);
    const uiPlane = flatGeometry(roundedRect(SCREEN_W, SCREEN_H, SCREEN_R), SCREEN_W, SCREEN_H, 24);
    return {bevel, body, face, ring, uiPlane};
  }, []);
  const m = useMemo(() => {
    const body = new THREE.MeshPhysicalMaterial({color: '#1C113B', metalness: 0.15, roughness: 0.2, clearcoat: 1, clearcoatRoughness: 0.05, envMapIntensity: 1.1});
    const face = uiMaterial(logo);
    face.uniforms.uGloss.value = 0.06;
    face.transparent = false;
    const ring = ringMaterial();
    const uiM = uiMaterial(ui);
    uiM.transparent = false;
    const glint = new THREE.SpriteMaterial({map: glintTexture(), blending: THREE.AdditiveBlending, depthWrite: false, depthTest: false, toneMapped: false, transparent: true});
    return {body, face, ring, uiM, glint};
  }, [logo, ui]);
  const t = s.tile;
  if (!t.visible) return null;
  m.face.uniforms.uSweep.value = t.sweep;
  m.face.uniforms.uSweepStrength.value = 0.45;
  m.ring.uniforms.uHead.value = t.ring.head;
  m.ring.uniforms.uTail.value = t.ring.tail;
  m.glint.opacity = Math.min(1, t.glint);
  const front = TILE_D / 2 + g.bevel;
  // The glint is sized for the shot: small in the shot-1 macro, larger on the end card.
  const gl = (s.f < 300 ? 0.16 : 0.42) * (0.3 + 0.7 * Math.min(1, t.glint));
  return (
    <group position={t.pos} rotation={[0, deg(t.rotY), deg(t.rotZ)]} scale={t.scale}>
      <group scale={t.body}>
        <mesh geometry={g.body} material={m.body} />
        <mesh geometry={g.face} material={m.face} position={[0, 0, front + 0.0008]} />
        {t.ring.head - t.ring.tail > 0.01 && <mesh geometry={g.ring} material={m.ring} />}
      </group>
      {t.uiBack > 0 && (
        <mesh geometry={g.uiPlane} material={m.uiM} position={[0, 0, -front * t.body[2] - 0.004]} rotation={[0, Math.PI, 0]} scale={t.uiBack} />
      )}
      {t.glint > 0.02 && (
        <sprite material={m.glint} position={[TILE_CORNER * t.body[0], TILE_CORNER * t.body[1], front * t.body[2] + 0.03]} scale={[gl, gl, 1]} />
      )}
    </group>
  );
};

const Layer: React.FC<{
  geo: THREE.BufferGeometry; mat: THREE.ShaderMaterial; x: number; y: number; z: number; scale: number; sweep: number;
}> = ({geo, mat, x, y, z, scale, sweep}) => {
  mat.uniforms.uSweep.value = sweep;
  return <mesh geometry={geo} material={mat} position={[x, y, z]} scale={scale} />;
};

const Phone: React.FC<{s: State; screens: Record<ScreenId, THREE.Texture>; crops: Record<string, THREE.Texture>}> = ({s, screens, crops}) => {
  const g = useMemo(() => {
    const body = extruded(roundedRect(BODY_W - 2 * BODY_BEVEL, BODY_H - 2 * BODY_BEVEL, BODY_R - BODY_BEVEL), BODY_D, BODY_BEVEL, 5, 40);
    const glassW = BODY_W - 2 * BODY_BEVEL - 0.004;
    const glassH = BODY_H - 2 * BODY_BEVEL - 0.004;
    const glass = flatGeometry(roundedRect(glassW, glassH, BODY_R - BODY_BEVEL - 0.002), glassW, glassH, 24);
    const screen = flatGeometry(roundedRect(SCREEN_W, SCREEN_H, SCREEN_R), SCREEN_W, SCREEN_H, 24);
    const bump = extruded(roundedRect(0.36, 0.17, 0.075), 0.018, 0.006, 3, 16);
    const lens = new THREE.CircleGeometry(0.048, 32);
    const rows = RECTS.rows.map((r) => flatGeometry(roundedRect(r.w, r.h, 0.014), r.w, r.h, 8));
    const rowSlot = RECTS.rows.map((r) => flatGeometry(roundedRect(r.w, r.h, 0.014), r.w, r.h, 8));
    const card = flatGeometry(roundedRect(RECTS.card.w, RECTS.card.h, 0.042), RECTS.card.w, RECTS.card.h, 12);
    const thumb = flatGeometry(roundedRect(RECTS.thumb1.w, RECTS.thumb1.h, 0.02), RECTS.thumb1.w, RECTS.thumb1.h, 12);
    const unit = new THREE.PlaneGeometry(1, 1);
    const barsPlane = new THREE.PlaneGeometry(5.6, 1.7).translate(0, -0.2, 0);
    return {body, glass, screen, bump, lens, rows, rowSlot, card, thumb, unit, barsPlane};
  }, []);
  const m = useMemo(() => {
    const metal = new THREE.MeshPhysicalMaterial({color: '#3a3a41', metalness: 1, roughness: 0.27, clearcoat: 0.4, clearcoatRoughness: 0.25, envMapIntensity: 1.25});
    const glass = new THREE.MeshPhysicalMaterial({color: '#050507', metalness: 0, roughness: 0.06, clearcoat: 1, clearcoatRoughness: 0.03, envMapIntensity: 1.3});
    const back = new THREE.MeshPhysicalMaterial({color: '#202027', metalness: 0.2, roughness: 0.42, clearcoat: 0.6, clearcoatRoughness: 0.3, envMapIntensity: 1});
    const lens = new THREE.MeshPhysicalMaterial({color: '#08080b', metalness: 0.5, roughness: 0.1, clearcoat: 1, envMapIntensity: 1.4});
    const screen = uiMaterial(screens.qualities);
    screen.transparent = false;
    const rows = ['row1', 'row2', 'row3'].map((k) => uiMaterial(crops[k]));
    const card = uiMaterial(crops['found-card']);
    const thumb = uiMaterial(crops.thumb);
    const slotLight = new THREE.MeshBasicMaterial({color: '#E9E5F0', transparent: true, toneMapped: false, depthWrite: false});
    const slotWhite = new THREE.MeshBasicMaterial({color: '#FFFFFF', transparent: true, toneMapped: false, depthWrite: false});
    const slotDark = new THREE.MeshBasicMaterial({color: '#17141f', transparent: true, toneMapped: false, depthWrite: false});
    const shadowTex = shadowTexture();
    const shadow = () => new THREE.MeshBasicMaterial({map: shadowTex, color: '#000000', transparent: true, toneMapped: false, depthWrite: false});
    const bars = barsMaterial(crops.thumb, crops.thumb2);
    bars.uniforms.uRectL.value.set(RECTS.thumb1.x, RECTS.thumb1.y, RECTS.thumb1.w, RECTS.thumb1.h);
    bars.uniforms.uRectR.value.set(RECTS.thumb2.x, RECTS.thumb2.y, RECTS.thumb2.w, RECTS.thumb2.h);
    return {
      metal, glass, back, lens, screen, rows, card, thumb, slotLight, slotWhite, slotDark,
      rowShadows: [shadow(), shadow(), shadow()], cardShadow: shadow(), thumbShadow: shadow(), bars,
    };
  }, [screens, crops]);
  const p = s.phone;
  if (!p.visible) return null;

  // the glass: real screens, the app's own push between them, and the hero sweep
  m.screen.uniforms.uA.value = screens[p.screenA];
  m.screen.uniforms.uB.value = screens[p.screenB];
  m.screen.uniforms.uPush.value = p.push;
  m.screen.uniforms.uDim.value = p.screenOn ? 0 : 1;
  m.screen.uniforms.uSweep.value = p.sweep;
  m.screen.uniforms.uSweepStrength.value = p.screenA === 'dark-library' ? 0.42 : 0.3;
  const front = BODY_D / 2 + BODY_BEVEL;

  const layers: React.ReactNode[] = [];
  // Quality rows lift into an exploded view (shot 3)
  if (p.screenA === 'qualities') {
    RECTS.rows.forEach((r, i) => {
      const L = s.rows.lift[i];
      if (L <= 0.0005) return;
      const yUp = 0.2 + (r.y - RECTS.rows[1].y) * 1.3;
      const x = r.x, y = mix(r.y, yUp, L), z = SCREEN_Z + 0.002 + L * [0.62, 0.44, 0.27][i];
      m.slotLight.opacity = Math.min(1, L * 1.6);
      layers.push(<mesh key={`slot${i}`} geometry={g.rowSlot[i]} material={m.slotLight} position={[r.x, r.y, SCREEN_Z + 0.0006]} />);
      m.rowShadows[i].opacity = 0.22 * L;
      layers.push(<mesh key={`sh${i}`} geometry={g.unit} material={m.rowShadows[i]} position={[x, y - 0.05 * L, SCREEN_Z + 0.001 + i * 0.0002]} scale={[r.w * 1.35 * (1 + 0.25 * L), r.h * 2.4 * (1 + 0.4 * L), 1]} />);
      layers.push(<Layer key={`row${i}`} geo={g.rows[i]} mat={m.rows[i]} x={x} y={y} z={z} scale={1 + 0.14 * L} sweep={s.rows.sweep[i]} />);
    });
  }
  // "Video found" card lifts off the page (shot 4)
  if (p.screenA === 'video-found' && s.card.lift > 0.0005) {
    const L = s.card.lift;
    const r = RECTS.card;
    const y = mix(r.y, 0.05, L);
    m.slotDark.opacity = Math.min(1, L * 1.5) * 0.92;
    layers.push(<mesh key="cslot" geometry={g.card} material={m.slotDark} position={[r.x, r.y, SCREEN_Z + 0.0006]} />);
    m.cardShadow.opacity = 0.3 * L;
    layers.push(<mesh key="csh" geometry={g.unit} material={m.cardShadow} position={[r.x, y - 0.07 * L, SCREEN_Z + 0.001]} scale={[r.w * 1.4, r.h * 2.0, 1]} />);
    layers.push(<Layer key="card" geo={g.card} mat={m.card} x={r.x} y={y} z={SCREEN_Z + 0.002 + L * 0.55} scale={1 + 0.28 * L} sweep={s.card.sweep} />);
  }
  // Library thumbnail opens into the player (shot 7)
  if ((p.screenA === 'library' || p.screenB === 'library') && s.thumb.lift > 0.0005) {
    const L = s.thumb.lift;
    const r = RECTS.thumb1;
    const sc = mix(1, 1.72 / r.w, L);
    const x = mix(r.x, 0, L), y = mix(r.y, 0.02, L);
    m.thumb.uniforms.uA.value = s.thumb.player ? crops['player-frame'] : crops.thumb;
    m.slotLight.opacity = Math.min(1, L * 1.6);
    layers.push(<mesh key="tslot" geometry={g.thumb} material={m.slotLight} position={[r.x, r.y, SCREEN_Z + 0.0006]} />);
    m.thumbShadow.opacity = 0.3 * L;
    layers.push(<mesh key="tsh" geometry={g.unit} material={m.thumbShadow} position={[x, y - 0.08 * L, SCREEN_Z + 0.001]} scale={[r.w * sc * 1.25, r.h * sc * 1.9, 1]} />);
    layers.push(<Layer key="thumb" geo={g.thumb} mat={m.thumb} x={x} y={y} z={SCREEN_Z + 0.002 + L * 0.62} scale={sc} sweep={s.thumb.sweep} />);
  }
  // The progress bar -> waveform -> library tiles (shots 5-7)
  const b = s.bar;
  if (b.visible) {
    const u = m.bars.uniforms;
    for (let i = 0; i < MAX_BARS; i++) {
      const [x, y, w, h] = b.bars[i];
      (u.uBars.value[i] as THREE.Vector4).set(x, y, w, h);
      u.uFlips.value[i] = b.flips[i];
    }
    const W = b.bars[MAX_BARS - 1][0] - b.bars[0][0] + b.bars[0][2];
    const barH = b.bars[0][3];
    u.uRect.value.set(0, b.bars[0][1], W, barH);
    u.uSpan.value.set(-W / 2, W / 2);
    u.uMerge.value = b.merge;
    u.uRound.value = b.round;
    u.uSweep.value = b.sweep;
    u.uGlow.value = Math.min(1, b.slot * 1.2 + (1 - b.merge));
    if (b.slot > 0.001) {
      m.slotWhite.opacity = Math.min(1, b.slot * 2);
      layers.push(<mesh key="bslot" geometry={g.unit} material={m.slotWhite} position={[RECTS.bar.x, RECTS.bar.y, SCREEN_Z + 0.0006]} scale={[RECTS.bar.w + 0.02, RECTS.bar.h + 0.012, 1]} />);
    }
    layers.push(<mesh key="bars" geometry={g.barsPlane} material={m.bars} position={[0, 0, b.z]} renderOrder={5} />);
  }

  return (
    <group position={p.pos} rotation={[0, deg(p.rotY), 0]} scale={p.scale}>
      <mesh geometry={g.body} material={m.metal} />
      <mesh geometry={g.glass} material={m.glass} position={[0, 0, front + 0.0006]} />
      <mesh geometry={g.screen} material={m.screen} position={[0, 0, SCREEN_Z]} />
      <mesh geometry={g.glass} material={m.back} position={[0, 0, -front - 0.0006]} rotation={[0, Math.PI, 0]} />
      <group position={[0.25, 0.83, -front - 0.012]} rotation={[0, Math.PI, 0]}>
        <mesh geometry={g.bump} material={m.metal} />
        <mesh geometry={g.lens} material={m.lens} position={[-0.075, 0, 0.0158]} />
        <mesh geometry={g.lens} material={m.lens} position={[0.075, 0, 0.0158]} />
      </group>
      {layers}
    </group>
  );
};

export const Scene: React.FC<{s: State}> = ({s}) => {
  const {logo, screens, crops} = useTextures();
  return (
    <>
      <Environment />
      <CameraRig s={s} />
      <ambientLight intensity={0.12} />
      <directionalLight position={[-3, 4, 5]} intensity={1.5} />
      <pointLight position={[-2.6, 1.6, -1.6]} intensity={28} color={'#FF4F9A'} distance={0} decay={2} />
      <pointLight position={[2.6, -1.3, -1.4]} intensity={24} color={'#46D0C9'} distance={0} decay={2} />
      <pointLight position={[0, 3.2, 2.2]} intensity={6} color={'#ffffff'} distance={0} decay={2} />
      <Glows s={s} />
      <Tile s={s} logo={logo} ui={screens.qualities} />
      <Phone s={s} screens={screens} crops={crops} />
    </>
  );
};

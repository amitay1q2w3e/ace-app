import React from 'react';
import {AbsoluteFill, Img, staticFile, useCurrentFrame} from 'remotion';
import {ThreeCanvas} from '@remotion/three';
import {Scene} from './three/Scene';
import {getState} from './timeline';
import {TextLayer} from './Text';
import {loadInter} from './fonts';
import {hash} from './anim';

loadInter();

// 1.5 % film grain: one noise tile, moved to a new place every frame.
const Grain: React.FC<{f: number}> = ({f}) => {
  const ox = Math.floor(hash(f + 0.13) * 480);
  const oy = Math.floor(hash(f * 1.7 + 4.1) * 320);
  return (
    <AbsoluteFill style={{overflow: 'hidden', mixBlendMode: 'overlay', opacity: 0.09, pointerEvents: 'none'}}>
      <Img src={staticFile('noise.png')} style={{position: 'absolute', left: -ox, top: -oy, width: 2400, height: 1400, imageRendering: 'pixelated'}} />
    </AbsoluteFill>
  );
};

export const Promo: React.FC = () => {
  const f = useCurrentFrame();
  const s = getState(f);
  return (
    <AbsoluteFill style={{backgroundColor: '#000'}}>
      <ThreeCanvas width={1920} height={1080} camera={{fov: 24, near: 0.05, far: 60, position: [0, 0, 6]}} gl={{antialias: true, powerPreference: 'high-performance'}}>
        <Scene s={s} />
      </ThreeCanvas>
      <AbsoluteFill style={{background: 'radial-gradient(ellipse 75% 75% at 50% 50%, rgba(0,0,0,0) 58%, rgba(0,0,0,0.5) 100%)'}} />
      <TextLayer f={f} />
      <Grain f={f} />
    </AbsoluteFill>
  );
};

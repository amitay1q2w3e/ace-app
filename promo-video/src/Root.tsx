import React from 'react';
import {Composition} from 'remotion';
import cues from './cues.json';
import {Promo} from './Promo';

export const Root: React.FC = () => (
  <Composition id="AcePromo" component={Promo} durationInFrames={cues.durationInFrames} fps={cues.fps} width={cues.width} height={cues.height} />
);

import React from 'react';
import cues from './cues.json';
import {E} from './anim';

const clamp01 = (x: number) => Math.max(0, Math.min(1, x));

const GRADIENT = 'linear-gradient(90deg, #46D0C9 0%, #8B5CF6 38%, #FF4F9A 72%, #FF9A3C 100%)';

const STYLES: Record<string, {size: number; weight: number; color: string; tracking: string; box: number}> = {
  headline: {size: 112, weight: 700, color: '#FFFFFF', tracking: '-0.03em', box: 132},
  support: {size: 46, weight: 500, color: '#9A9AA3', tracking: '-0.01em', box: 64},
  smallprint: {size: 19, weight: 500, color: '#6E6E78', tracking: '0em', box: 28},
};

const PLACES: Record<string, number> = {top: 86, below: 742, smallprint: 958};

type Line = {in: number; size: string; words: string[]; gradient?: number[]};
type Block = {shot: number; place: string; out: number | null; lines: Line[]};

/** Words slide up out of a mask, one every 3 frames, fully opaque from their first frame (tip 5). */
export const TextLayer: React.FC<{f: number}> = ({f}) => {
  const blocks = cues.text as Block[];
  return (
    <>
      {blocks.map((b, bi) => {
        const first = Math.min(...b.lines.map((l) => l.in));
        if (f < first) return null;
        if (b.out !== null && f > b.out + 14) return null;
        let y = PLACES[b.place];
        return (
          <React.Fragment key={bi}>
            {b.lines.map((l, li) => {
              const st = STYLES[l.size];
              const top = y;
              y += st.box + (l.size === 'support' ? 6 : 0);
              const gap = l.size === 'smallprint' ? '0.9em' : '0.26em';
              return (
                <div
                  key={li}
                  style={{
                    position: 'absolute', left: 0, right: 0, top, height: st.box, overflow: 'hidden',
                    display: 'flex', justifyContent: 'center', alignItems: 'flex-end', gap,
                    fontFamily: 'Inter', fontSize: st.size, fontWeight: st.weight, letterSpacing: st.tracking,
                    lineHeight: `${st.box}px`, color: st.color, whiteSpace: 'pre',
                  }}
                >
                  {l.words.map((w, wi) => {
                    const tin = clamp01((f - (l.in + wi * 3)) / 10);
                    let ty = 112 * (1 - E.out(tin));
                    if (b.out !== null && f >= b.out) {
                      const te = clamp01((f - b.out - wi) / 8);
                      ty = -112 * E.in(te);
                    }
                    const grad = l.gradient?.includes(wi);
                    return (
                      <span
                        key={wi}
                        style={{
                          display: 'inline-block', transform: `translateY(${ty}%)`,
                          ...(grad ? {backgroundImage: GRADIENT, WebkitBackgroundClip: 'text', backgroundClip: 'text', color: 'transparent'} : {}),
                        }}
                      >
                        {w}
                      </span>
                    );
                  })}
                </div>
              );
            })}
          </React.Fragment>
        );
      })}
    </>
  );
};

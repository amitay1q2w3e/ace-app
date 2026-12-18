import {cancelRender, continueRender, delayRender, staticFile} from 'remotion';

// Inter (SIL Open Font License), self-hosted from public/fonts. The frame waits until every weight is ready.
let started = false;
export const loadInter = () => {
  if (started) return;
  started = true;
  const handle = delayRender('Loading Inter');
  Promise.all(
    [500, 600, 700, 800].map((w) =>
      new FontFace('Inter', `url(${staticFile(`fonts/inter-latin-${w}-normal.woff2`)}) format('woff2')`, {weight: String(w), style: 'normal'})
        .load()
        .then((face) => document.fonts.add(face)),
    ),
  )
    .then(() => continueRender(handle))
    .catch((err) => cancelRender(err));
};

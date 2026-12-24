// Zeichnet alle Malen-nach-Zahlen-Motive und Sticker und schreibt sie als JSON in die App.
// Aufruf: node tools/motifs.js [Vorschau.html]
// Blattgröße der Motive: 1200 x 750. Pfade nutzen nur absolute M L C Q Z.
const fs = require('fs'), path = require('path');

const f = n => String(Math.round(n * 10) / 10);
const map = (d, fn) => d.replace(/([MLCQZ])([^MLCQZ]*)/g, (_, c, a) => {
  const v = (a.match(/-?\d*\.?\d+/g) || []).map(Number); let o = c;
  for (let i = 0; i < v.length; i += 2) { const [x, y] = fn(v[i], v[i + 1]); o += (i ? ' ' : '') + f(x) + ' ' + f(y); }
  return o;
});
const tf = (d, { dx = 0, dy = 0, s = 1, sx = s, sy = s, rot = 0, cx = 0, cy = 0 }) => {
  const a = rot * Math.PI / 180, c = Math.cos(a), n = Math.sin(a);
  return map(d, (x, y) => { x = (x - cx) * sx; y = (y - cy) * sy; return [x * c - y * n + cx + dx, x * n + y * c + cy + dy]; });
};
const mir = (d, cx) => map(d, (x, y) => [2 * cx - x, y]);
const K = .5523;
const ell = (cx, cy, rx, ry = rx, rot = 0) => tf(`M${cx} ${cy - ry} C${cx + K * rx} ${cy - ry} ${cx + rx} ${cy - K * ry} ${cx + rx} ${cy} C${cx + rx} ${cy + K * ry} ${cx + K * rx} ${cy + ry} ${cx} ${cy + ry} C${cx - K * rx} ${cy + ry} ${cx - rx} ${cy + K * ry} ${cx - rx} ${cy} C${cx - rx} ${cy - K * ry} ${cx - K * rx} ${cy - ry} ${cx} ${cy - ry} Z`, { rot, cx, cy });
const rect = (x, y, w, h, r = 0) => r ? `M${x + r} ${y} L${x + w - r} ${y} Q${x + w} ${y} ${x + w} ${y + r} L${x + w} ${y + h - r} Q${x + w} ${y + h} ${x + w - r} ${y + h} L${x + r} ${y + h} Q${x} ${y + h} ${x} ${y + h - r} L${x} ${y + r} Q${x} ${y} ${x + r} ${y} Z` : `M${x} ${y} L${x + w} ${y} L${x + w} ${y + h} L${x} ${y + h} Z`;
const poly = (...p) => 'M' + p.map(q => q.join(' ')).join(' L') + ' Z';
const star = (cx, cy, R, r = R * .45, n = 5, rot = 0) => poly(...Array.from({ length: n * 2 }, (_, i) => { const a = (i * 180 / n - 90 + rot) * Math.PI / 180, q = i % 2 ? r : R; return [cx + Math.cos(a) * q, cy + Math.sin(a) * q]; }));
const cloud = (x, y, s = 1) => tf('M0 0 C-40 0 -50 -46 -10 -52 C-6 -92 54 -104 74 -66 C108 -84 146 -50 128 -22 C146 -8 134 0 118 0 Z', { dx: x, dy: y, s });
const heart = (cx, cy, s = 1) => tf('M0 40 C-60 0 -44 -44 -18 -40 C-8 -39 0 -30 0 -22 C0 -30 8 -39 18 -40 C44 -44 60 0 0 40 Z', { dx: cx, dy: cy, s });
const bg = 'M-20 -20 L1220 -20 L1220 770 L-20 770 Z';
const ground = (y0, y1, y2) => `M-20 ${y0} Q300 ${2 * y1 - (y0 + y2) / 2} 600 ${y1} Q900 ${2 * y1 - (y0 + y2) / 2 + (y2 - y0) / 2} 1220 ${y2} L1220 770 L-20 770 Z`;

const motifs = [];
function motif(id, name, level, pal, fn) {
  const m = { id, name, level, pal: pal.map(p => p[0]), names: pal.map(p => p[1]), regions: [], deco: [] };
  // r(Nummer, Pfad, Beschneidung?)   d(Pfad, Füllfarbe?, Strichbreite?)
  fn((n, d, c) => { m.regions.push(c ? { n, d, c } : { n, d }); return d; }, (d, fill = null, w = 5) => m.deco.push({ d, fill, w }));
  motifs.push(m);
}
const INK = '#1B2424';

motif('fisch', 'Clownfisch', 1, [['#5CC3E8', 'Hellblau'], ['#FF8A3D', 'Orange'], ['#FFF0C2', 'Creme'], ['#3FAE78', 'Grün'], ['#F2CE72', 'Sand'], ['#E2571E', 'Rotorange'], ['#D3F1FA', 'Eisblau']], (r, d) => {
  r(1, bg); r(5, 'M-20 640 Q300 585 600 640 Q900 695 1220 630 L1220 770 L-20 770 Z');
  const weed = 'M140 690 C70 610 190 560 130 470 C100 410 150 350 175 320 C170 390 240 420 205 500 C170 570 250 610 195 690 Z';
  r(4, weed); r(4, tf(weed, { cx: 160, cy: 690, sx: -.85, sy: .7, dx: 105, dy: 20 })); r(4, tf(weed, { cx: 160, cy: 690, s: .8, dx: 930, dy: 30 }));
  r(6, 'M800 370 L1020 205 C975 315 975 430 1020 535 Z'); r(6, 'M470 230 C500 110 650 110 710 240 Z'); r(6, 'M520 500 C550 610 660 610 690 490 Z');
  const b = r(2, 'M290 370 C410 175 710 165 860 370 C710 575 410 565 290 370 Z');
  r(3, 'M500 150 C450 320 450 425 500 600 L590 600 C530 425 530 315 590 150 Z', b); r(3, 'M720 150 C680 320 680 425 720 600 L790 600 C745 425 745 315 790 150 Z', b);
  r(6, 'M600 390 C650 330 700 360 708 400 C690 450 630 455 600 390 Z');
  r(3, ell(400, 330, 34)); d(ell(393, 332, 16), INK, 0); d('M316 420 Q350 445 384 425');
  r(7, ell(240, 235, 36)); r(7, ell(175, 140, 26)); r(7, ell(275, 90, 20));
});

motif('katze', 'Mieze', 1, [['#FFC2D4', 'Rosa'], ['#F5A33C', 'Orange'], ['#C8681A', 'Braun'], ['#FFF0D2', 'Creme'], ['#E4527A', 'Pink'], ['#4C7DF0', 'Blau'], ['#FFD24A', 'Gelb']], (r, d) => {
  r(1, bg); r(6, 'M330 770 C330 640 440 590 600 590 C760 590 870 640 870 770 Z');
  const h = r(2, 'M350 350 L358 78 L500 180 Q600 160 700 180 L842 78 L850 350 C860 520 740 620 600 620 C460 620 340 520 350 350 Z');
  r(5, 'M392 150 L396 250 L462 200 Z'); r(5, mir('M392 150 L396 250 L462 200 Z', 600));
  r(3, 'M545 150 L655 150 L600 290 Z', h);
  for (const [y, w] of [[340, 120], [430, 105]]) { const s = `M320 ${y} L${350 + w} ${y + 24} L320 ${y + 54} Z`; r(3, s, h); r(3, mir(s, 600), h); }
  r(4, ell(600, 485, 118, 88)); r(5, 'M556 440 L644 440 Q640 482 600 490 Q560 482 556 440 Z');
  d(ell(495, 360, 30, 36), INK, 0); d(ell(705, 360, 30, 36), INK, 0); d(ell(505, 346, 10), '#FFFFFF', 0); d(ell(715, 346, 10), '#FFFFFF', 0);
  d('M600 490 L600 520 M600 520 Q560 556 532 524 M600 520 Q640 556 668 524'); d('M440 470 L270 446 M440 502 L270 516 M760 470 L930 446 M760 502 L930 516');
  r(7, rect(440, 610, 320, 44, 20)); r(7, ell(600, 672, 36)); d('M600 676 L600 700 M582 668 L618 668');
});

motif('eis', 'Eistüte', 1, [['#BDE9DF', 'Minze'], ['#F0B45E', 'Waffel'], ['#F59DB8', 'Erdbeere'], ['#FFF0C2', 'Vanille'], ['#7A4A2E', 'Schoko'], ['#E5383B', 'Kirschrot'], ['#3FAE78', 'Grün'], ['#D98F35', 'Karamell']], (r, d) => {
  r(1, bg); r(4, ell(180, 160, 74)); r(3, star(1010, 180, 74, 34)); r(3, star(230, 560, 60, 27)); r(4, ell(990, 560, 60));
  const c = r(2, 'M430 430 L770 430 L618 725 Q600 748 582 725 Z');
  r(8, 'M430 430 L500 430 L690 590 L655 655 Z', c); r(8, 'M770 430 L700 430 L510 590 L545 655 Z', c);
  r(3, ell(505, 350, 112)); r(4, ell(695, 350, 112));
  const t = r(5, ell(600, 225, 122));
  r(8, 'M478 225 C478 80 722 80 722 225 C722 262 690 262 684 232 C678 200 646 206 642 246 C638 290 600 290 598 250 C594 214 560 214 552 244 C544 274 480 270 478 225 Z');
  r(2, rect(395, 410, 410, 48, 22)); r(6, ell(600, 98, 40)); r(7, 'M622 62 C640 20 700 14 724 36 C704 70 656 80 622 62 Z');
  d('M604 62 Q612 34 634 26', null, 6);
});

motif('haus', 'Regenbogenhaus', 1, [['#CFE9FF', 'Himmelblau'], ['#F2545B', 'Rot'], ['#FFC83D', 'Gelb'], ['#4BB58B', 'Grün'], ['#4C7DF0', 'Blau'], ['#A6D96A', 'Wiese'], ['#FFF0D2', 'Creme'], ['#8A5A3B', 'Braun'], ['#FFFFFF', 'Weiß']].slice(0, 8), (r, d) => {
  r(1, bg); r(3, ell(130, 120, 66));
  for (const [i, n] of [2, 3, 4, 5].entries()) r(n, ell(600, 640, 520 - i * 56, 510 - i * 56)); r(1, ell(600, 640, 296, 286));
  r(6, 'M-20 600 Q600 500 1220 600 L1220 770 L-20 770 Z');
  r(8, rect(700, 262, 46, 100)); r(7, rect(450, 380, 300, 260)); r(2, poly([400, 392], [600, 220], [800, 392]));
  r(8, rect(560, 500, 82, 140, 8)); r(5, rect(478, 430, 62, 62)); r(5, rect(660, 430, 62, 62)); r(3, ell(600, 326, 28));
  d('M509 430 L509 492 M478 461 L540 461 M691 430 L691 492 M660 461 L722 461', null, 4); d(ell(626, 572, 5), INK, 0);
  r(8, rect(930, 510, 36, 130)); r(4, 'M948 340 C890 330 860 380 880 420 C830 440 840 520 900 520 L996 520 C1056 520 1066 440 1016 420 C1036 380 1006 330 948 340 Z');
  r(4, 'M170 640 C120 640 110 580 160 572 C160 520 240 512 254 556 C304 540 330 600 290 640 Z');
  for (const [x, y, n] of [[400, 690, 2], [780, 700, 3], [1090, 690, 2], [90, 710, 3]]) { r(n, star(x, y, 34, 20, 6)); d(ell(x, y, 9), INK, 0); }
});

motif('dino', 'Langhals', 2, [['#BDE7F5', 'Himmel'], ['#FFD24A', 'Sonne'], ['#8ED39B', 'Hellgrün'], ['#2F8F63', 'Grün'], ['#F08A4B', 'Orange'], ['#A8795A', 'Braun'], ['#E5383B', 'Lava'], ['#C6E48B', 'Limette'], ['#B9A7F5', 'Flieder']], (r, d) => {
  r(1, bg); r(2, ell(170, 130, 68));
  r(9, poly([-20, 480], [150, 270], [330, 480]));
  const v = r(6, 'M690 520 L860 230 Q910 214 960 230 L1140 520 Z'); r(7, 'M850 205 C880 240 940 240 970 205 L1000 300 Q980 370 955 310 Q940 270 925 340 Q905 400 890 320 Q875 280 850 330 L820 300 Z', v);
  r(9, tf(cloud(0, 0, 1), { dx: 880, dy: 150, s: 1 }));
  r(3, 'M-20 500 Q300 420 640 490 Q940 550 1220 470 L1220 770 L-20 770 Z');
  for (const [x, y, a] of [[330, 400, -34], [420, 345, -20], [515, 318, -8], [605, 312, 6]]) r(5, tf(`M${x - 42} ${y + 44} L${x} ${y - 46} L${x + 42} ${y + 44} Z`, { rot: a, cx: x, cy: y }));
  const b = r(4, 'M120 600 C210 570 250 460 380 400 C520 345 640 370 690 320 C735 275 720 170 755 122 C790 70 890 75 912 130 C926 168 890 190 846 190 C820 196 826 270 812 350 C798 450 755 490 726 512 L726 660 L640 660 L626 550 L470 550 L456 660 L380 660 L368 530 C296 545 210 610 120 600 Z');
  r(8, 'M230 600 C420 480 640 500 720 420 C780 330 770 200 830 188 L870 200 L870 470 L726 520 Q600 562 470 562 L368 552 L230 620 Z', b);
  for (const [x, y, q] of [[430, 440, 30], [530, 412, 24], [625, 430, 28], [745, 285, 18]]) r(5, ell(x, y, q));
  d(ell(838, 124, 11), INK, 0); d('M860 164 Q884 170 900 154');
  r(8, 'M930 690 C870 690 860 620 915 612 C915 560 1000 548 1018 596 C1075 580 1105 650 1060 690 Z'); r(5, ell(955, 645, 14)); r(5, ell(1015, 640, 14));
  r(6, 'M60 760 C70 690 150 680 170 720 C210 700 250 730 250 760 Z');
});

motif('rakete', 'Rakete', 2, [['#34479A', 'Nachtblau'], ['#FFC83D', 'Gelb'], ['#FF8A3D', 'Orange'], ['#C9BBF7', 'Flieder'], ['#8E72F2', 'Lila'], ['#CDE9F8', 'Hellblau'], ['#F2545B', 'Rot'], ['#4BB58B', 'Grün']], (r, d) => {
  r(1, bg); r(4, 'M-20 660 Q600 540 1220 660 L1220 770 L-20 770 Z'); r(5, ell(250, 690, 80, 24)); r(5, ell(900, 690, 90, 26)); r(5, ell(1110, 710, 50, 18));
  r(3, ell(960, 180, 180, 42, -18)); const p = r(2, ell(960, 180, 96)); r(3, 'M850 190 Q960 230 1080 160 L1080 195 Q960 268 850 225 Z', p);
  const g = r(8, ell(190, 420, 66)); r(6, 'M110 380 Q180 420 170 470 L110 500 Z', g); r(6, 'M200 340 Q210 400 270 410 L280 340 Z', g);
  r(2, star(150, 130, 50)); r(2, star(350, 240, 38)); r(2, star(1090, 420, 46)); r(2, star(800, 420, 34)); r(2, star(420, 70, 28));
  r(3, 'M510 500 L690 500 C690 580 640 610 600 652 C560 610 510 580 510 500 Z'); r(2, 'M566 500 L634 500 C634 540 616 562 600 582 C584 562 566 540 566 500 Z');
  r(7, 'M505 330 L365 505 L365 580 L522 495 Z'); r(7, mir('M505 330 L365 505 L365 580 L522 495 Z', 600));
  const b = r(6, 'M600 48 C722 156 735 345 695 494 L505 494 C465 345 478 156 600 48 Z'); r(7, 'M440 0 L760 0 L760 212 Q600 250 440 212 Z', b); r(5, rect(440, 430, 320, 80), b);
  r(5, ell(600, 318, 66)); r(2, ell(600, 318, 44)); r(7, 'M588 400 L612 400 L618 560 L600 580 L582 560 Z');
});

motif('schmetterling', 'Schmetterling', 2, [['#D9F0C4', 'Hellgrün'], ['#7A5AF0', 'Lila'], ['#F277A8', 'Pink'], ['#FFD24A', 'Gelb'], ['#35B6E0', 'Türkis'], ['#4B3A8C', 'Dunkellila'], ['#4BB58B', 'Grün'], ['#FF8A3D', 'Orange']], (r, d) => {
  r(1, bg);
  const both = (n, p, c) => { r(n, p, c); r(n, mir(p, 600), c && mir(c, 600)); };
  const leaf = 'M0 0 C-60 -50 -60 -130 0 -190 C60 -130 60 -50 0 0 Z';
  for (const [x, a, s] of [[90, -20, 1], [190, 18, .8]]) both(7, tf(leaf, { dx: x, dy: 770, rot: a, s }));
  const w1 = 'M585 350 C520 90 250 40 180 150 C120 250 250 420 585 390 Z', w2 = 'M585 390 C400 400 260 500 320 610 C390 710 560 600 592 430 Z';
  both(2, w1); both(5, 'M560 345 C500 170 320 110 250 180 C205 250 320 370 560 360 Z'); both(4, ell(340, 225, 58, 48, 20)); both(8, ell(340, 225, 26, 22, 20)); both(3, ell(465, 285, 44, 32, 35));
  both(3, w2); both(4, 'M565 430 C450 440 340 510 376 580 C430 640 530 560 565 430 Z'); both(2, ell(446, 535, 42, 34, -30));
  for (const [x, y, q] of [[205, 285, 20], [262, 345, 18], [335, 378, 15]]) both(4, ell(x, y, q));
  r(6, ell(600, 440, 26, 150)); r(6, ell(600, 268, 38)); d('M588 236 Q560 150 490 128 M612 236 Q640 150 710 128', null, 7); d(ell(488, 128, 11), INK, 0); d(ell(712, 128, 11), INK, 0);
  d(ell(588, 262, 5), '#FFFFFF', 0); d(ell(612, 262, 5), '#FFFFFF', 0);
  for (const [x, y, n] of [[90, 90, 3], [70, 420, 8]]) for (const sx of [x, 1200 - x]) { for (let i = 0; i < 5; i++) r(n, tf(ell(sx, y - 34, 19, 27), { rot: i * 72, cx: sx, cy: y })); r(4, ell(sx, y, 19)); }
});

motif('feuerwehr', 'Feuerwehr', 2, [['#CFE9FF', 'Himmel'], ['#E5383B', 'Feuerrot'], ['#5A6478', 'Grau'], ['#FFD24A', 'Gelb'], ['#7CC4EE', 'Fensterblau'], ['#C9D2DC', 'Silber'], ['#2B3340', 'Dunkelgrau'], ['#FFF0D2', 'Creme'], ['#4BB58B', 'Grün'], ['#F08A4B', 'Orange']], (r, d) => {
  r(1, bg); r(8, cloud(170, 190, 1.25)); r(8, cloud(860, 150, 1));
  r(10, rect(60, 300, 170, 300)); r(10, rect(960, 260, 180, 340));
  for (const [x, y] of [[90, 335], [155, 335], [90, 420], [990, 300], [1065, 300], [1065, 385]]) r(5, rect(x, y, 42, 52));
  r(9, 'M-20 590 L1220 590 L1220 630 L-20 630 Z'); r(3, rect(-20, 620, 1240, 160)); for (const x of [60, 340, 620, 900]) r(4, rect(x, 712, 170, 20, 8));
  r(2, rect(190, 330, 510, 250, 18)); r(2, 'M690 270 L860 270 Q900 270 915 310 L960 430 Q975 440 975 470 L975 580 L690 580 Z');
  r(5, 'M730 305 L850 305 Q872 305 880 326 L916 426 L730 426 Z'); d('M800 305 L800 426', null, 5);
  r(4, rect(190, 480, 785, 34)); r(6, rect(220, 356, 130, 104, 8)); r(6, rect(370, 356, 130, 104, 8)); r(6, rect(520, 356, 130, 104, 8));
  d('M220 382 L350 382 M220 408 L350 408 M220 434 L350 434 M370 382 L500 382 M370 408 L500 408 M370 434 L500 434 M520 382 L650 382 M520 408 L650 408 M520 434 L650 434', null, 4);
  r(6, 'M160 250 L720 196 L724 240 L164 294 Z'); for (let i = 0; i < 7; i++) d(`M${225 + i * 74} ${245 - i * 7.1} L${229 + i * 74} ${287 - i * 7.1}`, null, 6);
  r(3, rect(300, 284, 60, 48)); r(5, rect(765, 226, 74, 46, 16)); r(7, rect(170, 556, 820, 34, 10));
  r(4, ell(948, 540, 20, 22));
  for (const x of [330, 810]) { r(7, ell(x, 600, 82)); r(6, ell(x, 600, 46)); r(2, ell(x, 600, 18)); }
});

motif('unterwasser', 'Unterwasserwelt', 3, [['#35A7D9', 'Meerblau'], ['#7FD0EC', 'Hellblau'], ['#F2CE72', 'Sand'], ['#8E72F2', 'Lila'], ['#F277A8', 'Pink'], ['#FFC83D', 'Gelb'], ['#FF8A3D', 'Orange'], ['#3FAE78', 'Grün'], ['#A6D96A', 'Limette'], ['#E5484D', 'Rot'], ['#8A5A3B', 'Braun'], ['#FFF0D2', 'Creme']], (r, d) => {
  r(1, bg); r(2, 'M-20 -20 L1220 -20 L1220 70 Q1060 130 900 80 Q740 30 580 90 Q400 150 230 90 Q100 45 -20 100 Z'); r(3, 'M-20 640 Q300 580 600 640 Q900 700 1220 620 L1220 770 L-20 770 Z');
  // Schildkröte
  r(8, 'M560 300 C520 220 440 200 420 240 C420 300 500 340 560 340 Z'); r(8, 'M600 430 C560 500 500 540 470 500 C470 440 540 400 600 400 Z'); r(8, 'M770 430 C800 500 850 510 860 470 C850 430 810 400 770 400 Z'); r(8, 'M750 300 C790 230 850 230 852 270 C840 310 800 330 750 330 Z');
  r(8, 'M530 330 C480 310 400 320 396 370 C400 420 480 430 530 410 Z'); const s = r(9, ell(680, 365, 172, 122));
  r(11, poly([640, 310], [725, 310], [765, 367], [725, 424], [640, 424], [600, 367]));
  for (const l of ['M640 310 L600 367 L480 367 L480 200 L610 200 Z', 'M640 310 L725 310 L760 200 L605 200 Z', 'M725 310 L765 367 L900 367 L900 200 L760 200 Z', 'M640 424 L600 367 L480 367 L480 540 L610 540 Z', 'M640 424 L725 424 L760 540 L605 540 Z', 'M725 424 L765 367 L900 367 L900 540 L760 540 Z'].entries()) r(l[0] % 2 ? 3 : 9, l[1], s);
  d(ell(432, 358, 9), INK, 0); d('M404 392 Q420 404 440 398');
  // Fische
  const fish = (x, y, k, a, b, c) => { const t = { dx: x, dy: y, sx: k, sy: Math.abs(k) }; r(b, tf('M70 0 L130 -46 Q112 0 130 46 Z', t)); const q = r(a, tf('M-84 0 C-44 -62 44 -62 84 0 C44 62 -44 62 -84 0 Z', t)); r(c, tf('M-20 -80 Q-44 0 -20 80 L16 80 Q-8 0 16 -80 Z', t), q); d(tf(ell(-50, -10, 8), t), INK, 0); };
  fish(190, 230, 1, 7, 10, 12); fish(1010, 220, -1, 6, 7, 4); fish(905, 545, .8, 5, 4, 6);
  // Tintenfisch
  const arm = 'M0 0 C-10 50 -60 40 -64 90 C-66 130 -20 126 -24 100 C-24 80 20 90 34 0 Z';
  for (const [x, m] of [[150, 1], [200, 1], [262, -1], [312, -1]]) r(5, tf(arm, { dx: x, dy: 540, sx: m }));
  r(5, 'M130 560 C100 400 170 350 232 350 C294 350 364 400 334 560 Q232 610 130 560 Z'); r(12, ell(200, 460, 26, 30)); r(12, ell(266, 460, 26, 30)); d(ell(204, 464, 12), INK, 0); d(ell(262, 464, 12), INK, 0); d('M208 512 Q233 536 258 512');
  r(4, ell(196, 398, 16)); r(4, ell(262, 394, 13));
  // Korallen und Boden
  r(10, 'M520 700 C510 620 460 620 456 560 C456 530 490 530 492 560 C494 590 520 590 524 560 C520 510 560 500 566 530 C570 570 560 590 580 590 C600 580 590 540 616 540 C644 546 630 610 594 630 C580 650 586 680 590 700 Z');
  r(7, 'M1080 690 C1070 600 1030 590 1032 540 C1040 510 1066 520 1068 550 C1090 560 1086 480 1112 476 C1140 480 1124 560 1140 570 C1160 560 1150 520 1176 524 C1200 540 1170 600 1146 620 C1134 650 1140 670 1142 690 Z');
  for (const [x, h, n] of [[700, 150, 8], [760, 110, 9], [380, 90, 9]]) r(n, `M${x} 700 C${x - 34} ${700 - h * .4} ${x + 26} ${700 - h * .6} ${x + 4} ${700 - h} C${x + 60} ${700 - h * .7} ${x + 10} ${700 - h * .4} ${x + 40} 700 Z`);
  r(6, star(880, 690, 48, 24)); r(10, 'M70 720 C60 660 160 650 168 720 Z'); r(11, 'M930 750 C930 700 1040 700 1050 750 Z');
  for (const [x, y, q] of [[380, 190, 18], [350, 140, 12], [900, 330, 16], [930, 380, 11], [90, 440, 14]]) r(2, ell(x, y, q));
});

motif('schloss', 'Märchenschloss', 3, [['#2F3E8C', 'Nachtblau'], ['#FFE58A', 'Mondgelb'], ['#D9DDEB', 'Hellgrau'], ['#A9B2CC', 'Steingrau'], ['#E4527A', 'Pink'], ['#8E72F2', 'Lila'], ['#4BB58B', 'Grün'], ['#8A5A3B', 'Braun'], ['#FFC83D', 'Gold'], ['#5CC3E8', 'Wasser'], ['#2F7D5B', 'Dunkelgrün']], (r, d) => {
  r(1, bg); r(2, ell(1020, 140, 78)); for (const [x, y, q] of [[110, 100, 30], [250, 200, 22], [860, 70, 24], [1130, 300, 24], [400, 80, 20], [70, 290, 18]]) r(2, star(x, y, q));
  r(6, 'M-20 560 L160 380 L330 560 Z'); r(6, 'M860 560 L1040 350 L1220 540 L1220 600 L860 600 Z'); r(5, poly([115, 425], [160, 380], [203, 425], [160, 440])); r(5, poly([1000, 397], [1040, 350], [1083, 396], [1040, 414]));
  r(7, 'M-20 580 Q600 460 1220 580 L1220 770 L-20 770 Z');
  const tower = (x, y, w, h, roof, flag) => {
    r(4, rect(x, y, w, h)); r(3, rect(x - 10, y - 4, w + 20, 34)); r(roof, poly([x - 24, y - 4], [x + w / 2, y - 130], [x + w + 24, y - 4])); r(2, `M${x + w / 2 - 16} ${y + 110} L${x + w / 2 - 16} ${y + 76} Q${x + w / 2} ${y + 46} ${x + w / 2 + 16} ${y + 76} L${x + w / 2 + 16} ${y + 110} Z`);
    if (flag) { d(`M${x + w / 2} ${y - 130} L${x + w / 2} ${y - 186}`, null, 6); r(flag, `M${x + w / 2} ${y - 188} L${x + w / 2 + 58} ${y - 168} L${x + w / 2} ${y - 148} Z`); }
  };
  tower(410, 250, 90, 330, 6, 9); tower(700, 250, 90, 330, 6, 9);
  r(3, rect(500, 300, 200, 280)); r(5, poly([470, 304], [600, 150], [730, 304])); d('M600 150 L600 86', null, 6); r(9, 'M600 84 L672 108 L600 132 Z');
  r(9, ell(600, 250, 28)); r(2, 'M572 420 L572 368 Q600 326 628 368 L628 420 Z'); d('M600 346 L600 420 M572 388 L628 388', null, 4);
  tower(280, 380, 96, 260, 5, 6); tower(824, 380, 96, 260, 5, 6);
  r(4, rect(370, 480, 460, 160)); for (let i = 0; i < 6; i++) r(3, rect(370 + i * 82, 446, 50, 40));
  r(8, 'M530 640 L530 560 Q600 480 670 560 L670 640 Z'); d('M600 522 L600 640 M530 590 L670 590', null, 4); r(9, ell(442, 560, 26)); r(9, ell(758, 560, 26));
  r(10, 'M-20 660 Q300 620 600 640 Q900 620 1220 660 L1220 720 Q900 690 600 706 Q300 690 -20 720 Z'); r(8, 'M530 640 L670 640 L710 716 L490 716 Z'); d('M520 664 L680 664 M508 690 L694 690', null, 4);
  for (const [x, s] of [[90, 1], [200, .8], [1000, .8], [1120, 1]]) { r(8, tf(rect(-12, 0, 24, 50), { dx: x, dy: 600, s })); r(11, tf(poly([-62, 6], [0, -130], [62, 6]), { dx: x, dy: 600, s })); }
});

motif('eule', 'Nachteule', 3, [['#28356E', 'Nachtblau'], ['#FFE58A', 'Mondgelb'], ['#8A5A3B', 'Braun'], ['#C98B5E', 'Hellbraun'], ['#FFF0D2', 'Creme'], ['#FF8A3D', 'Orange'], ['#35B6A0', 'Türkis'], ['#5B3A26', 'Dunkelbraun'], ['#3FAE78', 'Grün'], ['#8E72F2', 'Lila'], ['#F277A8', 'Pink']], (r, d) => {
  r(1, bg); r(2, ell(880, 200, 170)); r(6, ell(940, 150, 26)); r(6, ell(820, 260, 34)); r(6, ell(960, 280, 20));
  for (const [x, y, q] of [[110, 110, 34], [270, 220, 24], [330, 70, 22], [1130, 90, 26], [1120, 440, 28], [90, 380, 24]]) r(2, star(x, y, q));
  r(8, 'M-20 610 Q300 560 600 600 Q900 640 1220 580 L1220 650 Q900 706 600 662 Q300 630 -20 680 Z');
  const leaf = 'M0 0 C10 -50 70 -70 120 -50 C100 0 50 20 0 0 Z';
  for (const [x, y, a, n] of [[150, 610, -30, 9], [230, 640, 60, 7], [90, 650, 100, 9], [960, 610, -50, 9], [1050, 650, 40, 7], [1100, 598, -20, 9], [900, 672, 70, 9], [300, 594, -60, 7]]) { const t = { dx: x, dy: y, rot: a, cx: 0, cy: 0 }; r(n, tf(leaf, t)); d(tf('M8 -4 Q60 -20 104 -44', t), null, 3); }
  const b = r(4, 'M400 130 Q440 190 500 170 Q600 140 700 170 Q760 190 800 130 C830 230 830 330 820 430 C810 560 720 640 600 640 C480 640 390 560 380 430 C370 330 370 230 400 130 Z');
  r(5, 'M600 330 C740 330 760 470 730 540 C700 610 660 640 600 640 C540 640 500 610 470 540 C440 470 460 330 600 330 Z', b);
  const row = (y, xs, n) => xs.forEach((x, i) => r(Array.isArray(n) ? n[i % n.length] : n, `M${x - 34} ${y} L${x + 34} ${y} Q${x + 34} ${y + 56} ${x} ${y + 60} Q${x - 34} ${y + 56} ${x - 34} ${y} Z`));
  row(540, [566, 634], [7, 11]); row(490, [532, 600, 668], [10, 6]); row(440, [498, 566, 634, 702], [11, 7]);
  const wing = 'M392 330 C330 400 330 530 420 610 C470 560 480 440 440 340 Z';
  for (const m of [0, 1]) { const q = p => m ? mir(p, 600) : p; const w = r(3, q(wing)); r(10, q('M320 460 Q400 500 500 450 L500 520 Q400 560 320 520 Z'), w); r(8, q('M320 560 Q400 580 500 540 L500 640 L320 640 Z'), w); }
  r(3, 'M400 130 Q440 190 500 170 Q600 140 700 170 Q760 190 800 130 Q790 230 700 250 L600 330 L500 250 Q410 230 400 130 Z');
  for (const x of [500, 700]) { r(5, ell(x, 290, 88)); r(6, ell(x, 290, 58)); d(ell(x, 290, 30), INK, 0); d(ell(x + 10, 278, 10), '#FFFFFF', 0); }
  r(2, 'M572 330 L628 330 L600 396 Z');
  for (const x of [530, 670]) for (const k of [-24, 0, 24]) r(6, ell(x + k, 636, 13, 24));
});

motif('mandala', 'Mandala', 3, [['#FFF0D2', 'Creme'], ['#E4527A', 'Pink'], ['#FF8A3D', 'Orange'], ['#FFC83D', 'Gelb'], ['#4BB58B', 'Grün'], ['#35A7D9', 'Blau'], ['#7A5AF0', 'Lila'], ['#2F3E8C', 'Dunkelblau'], ['#F5A9C6', 'Rosa']], (r, d) => {
  const X = 600, Y = 375; r(8, bg);
  const ring = (n, k, off, dist, make) => { for (let i = 0; i < k; i++) r(Array.isArray(n) ? n[i % n.length] : n, tf(tf(make, { dx: X, dy: Y - dist }), { rot: off + i * 360 / k, cx: X, cy: Y })); };
  const petal = (w, h) => `M0 ${h} C${-w} ${h * .4} ${-w * .7} ${-h * .5} 0 ${-h} C${w * .7} ${-h * .5} ${w} ${h * .4} 0 ${h} Z`;
  for (const sx of [70, 1130]) for (const y of [95, 375, 655]) { for (let i = 0; i < 6; i++) r(i % 2 ? 9 : 4, tf(ell(sx, y - 40, 20, 34), { rot: i * 60, cx: sx, cy: y })); r(2, ell(sx, y, 20)); }
  for (const sx of [205, 995]) for (const y of [70, 680]) r(4, star(sx, y, 38));
  r(7, ell(X, Y, 352)); ring([6, 5], 16, 11.25, 300, petal(56, 58)); ring(4, 16, 0, 326, ell(0, 0, 17));
  r(1, ell(X, Y, 246)); ring([2, 9], 12, 0, 186, petal(50, 62)); ring(3, 12, 15, 218, ell(0, 0, 18));
  r(6, ell(X, Y, 138)); ring([4, 3], 8, 0, 92, petal(38, 46)); r(7, ell(X, Y, 56)); ring(9, 6, 0, 34, ell(0, 0, 13, 19)); r(4, ell(X, Y, 19));
});

// ---------- Sticker: Blatt 200 x 200, Farben fest ----------
// Hinter dem Namen steht, wie viele Formen je Lernschritt dazukommen.
const S = [], shape = ([d, fill, stroke, w]) => ({ d, f: fill || null, s: stroke || null, w: w || 0 });
const GROUP = { stern: 'Natur', herz: 'Gesichter', sonne: 'Natur', blume: 'Natur', regenbogen: 'Natur', krone: 'Fantasie', katze: 'Tiere', hund: 'Tiere', fisch: 'Tiere', dino: 'Tiere', rakete: 'Fahrzeuge', schmetterling: 'Tiere', ball: 'Dinge', auto: 'Fahrzeuge', wolke: 'Natur', smiley: 'Gesichter' };
const PARTS = { sonne: [1, 1, 2, 1], blume: [2, 2, 2, 1], regenbogen: [1, 1, 1, 2], krone: [1, 3, 1, 2], katze: [1, 1, 1, 2, 1, 9], hund: [1, 2, 1, 2, 9], fisch: [1, 1, 1, 1], dino: [1, 2, 1, 9], rakete: [1, 2, 1, 1, 1], schmetterling: [2, 2, 2, 9], ball: [1, 1, 1, 9], auto: [1, 2, 2, 2, 9], smiley: [1, 2, 1] };
const st = (id, name, ...sh) => { const parts = PARTS[id] || sh.map(() => 1), steps = []; let n = 0; for (const p of parts) if (n < sh.length) steps.push(n = Math.min(sh.length, n + p)); steps[steps.length - 1] = sh.length; S.push({ id, name, cat: GROUP[id], st: steps, sh: sh.map(shape) }); };
const O = '#1B2424';
st('stern', 'Stern', [star(100, 106, 88, 42), '#FFC83D', O, 6], [ell(78, 104, 7, 9), O], [ell(122, 104, 7, 9), O], ['M84 124 Q100 140 116 124', null, O, 6]);
st('herz', 'Herz', [heart(100, 100, 2.05), '#F2545B', O, 6], ['M52 66 Q56 44 74 42', null, '#FFFFFF', 9]);
st('sonne', 'Sonne', [star(100, 100, 92, 62, 12), '#FF9A3D', O, 5], [ell(100, 100, 52), '#FFD24A', O, 5], [ell(82, 92, 6, 8), O], [ell(118, 92, 6, 8), O], ['M80 114 Q100 134 120 114', null, O, 6]);
st('blume', 'Blume', ...Array.from({ length: 6 }, (_, i) => [tf(ell(100, 50, 26, 38), { rot: i * 60, cx: 100, cy: 100 }), '#F277A8', O, 5]), [ell(100, 100, 27), '#FFD24A', O, 5]);
st('regenbogen', 'Regenbogen', ['M10 150 C10 20 190 20 190 150 L166 150 C166 52 34 52 34 150 Z', '#F2545B', O, 4], ['M34 150 C34 52 166 52 166 150 L144 150 C144 82 56 82 56 150 Z', '#FFC83D', O, 4], ['M56 150 C56 82 144 82 144 150 L122 150 C122 112 78 112 78 150 Z', '#4C9BF0', O, 4], [cloud(28, 172, .5), '#FFFFFF', O, 5], [cloud(124, 172, .5), '#FFFFFF', O, 5]);
st('krone', 'Krone', ['M24 160 L14 62 L62 104 L100 38 L138 104 L186 62 L176 160 Z', '#FFC83D', O, 6], [ell(14, 58, 11), '#F2545B', O, 5], [ell(100, 34, 12), '#4C9BF0', O, 5], [ell(186, 58, 11), '#F2545B', O, 5], [ell(100, 134, 12), '#F277A8', O, 5], [ell(58, 138, 8), '#4BB58B', O, 4], [ell(142, 138, 8), '#4BB58B', O, 4]);
st('katze', 'Katze', ['M30 100 L34 22 L74 52 Q100 46 126 52 L166 22 L170 100 C174 150 138 180 100 180 C62 180 26 150 30 100 Z', '#F5A33C', O, 6], ['M88 48 L112 48 L100 78 Z', '#C8681A'], [ell(100, 138, 34, 24), '#FFF0D2'], [ell(70, 102, 9, 11), O], [ell(130, 102, 9, 11), O], ['M88 124 L112 124 L100 138 Z', '#E4527A'], ['M100 138 L100 146 Q90 156 80 146 M100 146 Q110 156 120 146', null, O, 4], ['M52 132 L16 126 M52 144 L16 148 M148 132 L184 126 M148 144 L184 148', null, O, 4]);
st('hund', 'Hund', [ell(100, 104, 66, 72), '#D9A066', O, 6], ['M46 48 C8 50 8 130 34 140 C56 130 60 80 62 50 Z', '#8A5A3B', O, 6], ['M154 48 C192 50 192 130 166 140 C144 130 140 80 138 50 Z', '#8A5A3B', O, 6], [ell(100, 132, 36, 30), '#FFF0D2', O, 4], [ell(78, 94, 8, 10), O], [ell(122, 94, 8, 10), O], [ell(100, 118, 13, 9), O], ['M100 126 L100 138 Q88 150 80 138 M100 138 Q112 150 120 138', null, O, 4]);
st('fisch', 'Fisch', ['M140 100 L190 56 Q174 100 190 144 Z', '#E2571E', O, 6], ['M14 100 C44 36 116 36 154 100 C116 164 44 164 14 100 Z', '#FF8A3D', O, 6], ['M72 56 Q56 100 72 144 L94 147 Q78 100 94 53 Z', '#FFFFFF', O, 4], [ell(44, 90, 7), O]);
st('dino', 'Dino', ['M8 150 C30 142 38 112 70 100 C102 90 124 98 134 88 C144 78 140 48 150 36 C160 22 188 26 192 42 C194 54 182 60 172 60 C164 62 166 84 162 104 C158 126 148 134 140 140 L140 174 L120 174 L116 148 L78 148 L74 174 L54 174 L52 144 C38 148 24 154 8 150 Z', '#4BB58B', O, 6], [ell(80, 118, 8), '#2F8F63'], [ell(102, 112, 6), '#2F8F63'], [ell(124, 118, 8), '#2F8F63'], [ell(172, 42, 5), O]);
st('rakete', 'Rakete', ['M80 142 L120 142 L100 194 Z', '#FFC83D', O, 5], ['M74 92 L42 148 L78 140 Z', '#F2545B', O, 5], ['M126 92 L158 148 L122 140 Z', '#F2545B', O, 5], ['M100 8 C134 40 138 96 128 144 L72 144 C62 96 66 40 100 8 Z', '#F4F6FF', O, 6], ['M100 8 C116 23 126 41 131 62 L69 62 C74 41 84 23 100 8 Z', '#F2545B', O, 5], [ell(100, 92, 17), '#7FD1F0', O, 6]);
st('schmetterling', 'Schmetterling', ['M96 96 C60 20 8 24 14 74 C18 108 64 112 96 100 Z', '#7A5AF0', O, 5], ['M104 96 C140 20 192 24 186 74 C182 108 136 112 104 100 Z', '#7A5AF0', O, 5], ['M96 102 C56 108 28 134 44 162 C62 188 92 150 98 112 Z', '#F277A8', O, 5], ['M104 102 C144 108 172 134 156 162 C138 188 108 150 102 112 Z', '#F277A8', O, 5], [ell(48, 68, 12), '#FFD24A'], [ell(152, 68, 12), '#FFD24A'], [ell(100, 112, 8, 42), O], ['M98 74 Q90 48 74 42 M102 74 Q110 48 126 42', null, O, 5]);
st('ball', 'Fußball', [ell(100, 100, 82), '#FFFFFF', O, 6], [star(100, 100, 32, 26, 5), O], ['M100 68 L100 22 M130 90 L176 76 M119 126 L148 164 M81 126 L52 164 M70 90 L24 76', null, O, 5], ['M78 20 L100 34 L122 20 Z', O], ['M180 76 L168 98 L182 118 Z', O], ['M20 76 L32 98 L18 118 Z', O], ['M150 164 L128 168 L134 176 Z', O], ['M50 164 L72 168 L66 176 Z', O]);
st('auto', 'Auto', ['M14 136 L18 104 Q20 94 34 92 L56 58 Q62 50 74 50 L124 50 Q136 50 142 58 L162 92 Q186 96 188 112 L188 136 Z', '#4C7DF0', O, 6], ['M66 64 L96 64 L96 92 L50 92 Z', '#D3F1FA', O, 4], ['M106 64 L128 64 L146 92 L106 92 Z', '#D3F1FA', O, 4], [ell(56, 138, 22), '#2B3340', O, 5], [ell(56, 138, 9), '#C9D2DC'], [ell(146, 138, 22), '#2B3340', O, 5], [ell(146, 138, 9), '#C9D2DC'], [ell(182, 110, 6), '#FFC83D']);
st('wolke', 'Wolke', [cloud(50, 150, 1.02), '#D3ECFA', O, 5], [ell(80, 112, 6, 8), O], [ell(122, 112, 6, 8), O], ['M88 128 Q101 140 114 128', null, O, 5]);
st('smiley', 'Smiley', [ell(100, 100, 84), '#FFD24A', O, 6], [ell(72, 84, 9, 13), O], [ell(128, 84, 9, 13), O], ['M54 116 C70 164 130 164 146 116 Z', '#FFFFFF', O, 6]);

for (const f of require('./figures.js')({ ell, rect, poly, star, cloud, heart, tf, mir })) { let n = 0; S.push({ id: f.id, name: f.name, cat: f.cat, st: f.steps.map(x => n += x.length), sh: f.steps.flat().map(shape) }); }
// Ragt etwas über das Blatt, wird die ganze Figur etwas kleiner und mittig gesetzt
for (const f of S) {
  const v = f.sh.map(x => ({ q: x.d.match(/-?\d*\.?\d+/g).map(Number), w: x.w / 2 })), xs = [], ys = [];
  for (const { q, w } of v) q.forEach((n, i) => (i % 2 ? ys : xs).push(n - w, n + w));
  const l = Math.min(...xs), r = Math.max(...xs), t = Math.min(...ys), b = Math.max(...ys);
  if (l >= 1 && t >= 1 && r <= 199 && b <= 199) continue;
  const k = Math.min(1, 196 / (r - l), 196 / (b - t)), cx = (l + r) / 2, cy = (t + b) / 2;
  for (const x of f.sh) x.d = map(x.d, (px, py) => [(px - cx) * k + 100, (py - cy) * k + 100]);
}
const ORDER = ['Tiere', 'Fahrzeuge', 'Fantasie', 'Figuren', 'Natur', 'Essen', 'Gesichter', 'Dinge'];
S.sort((a, b) => ORDER.indexOf(a.cat) - ORDER.indexOf(b.cat));
require('./scenes.js')({ motif, motifs, S, ell, rect, poly, star, cloud, heart, tf, mir, ground, bg, INK });

const out = path.join(__dirname, '..', 'app', 'src', 'main', 'assets');
fs.writeFileSync(path.join(out, 'motifs.json'), JSON.stringify(motifs));
fs.writeFileSync(path.join(out, 'stickers.json'), JSON.stringify(S));
for (const m of motifs) { const used = new Set(m.regions.map(r => r.n)); const missing = m.pal.map((_, i) => i + 1).filter(n => !used.has(n)); console.log(m.id.padEnd(15), 'Stufe', m.level, String(m.regions.length).padStart(3), 'Felder', m.pal.length, 'Farben', missing.length ? 'UNGENUTZT ' + missing : ''); }

if (process.argv[2]) {
  let k = 0;
  const pic = m => `<svg viewBox="0 0 1200 750" style="background:#fff">${m.regions.map(r => { const c = r.c ? `<clipPath id="c${++k}"><path d="${r.c}"/></clipPath>` : ''; return c + `<path d="${r.d}" fill="${m.pal[r.n - 1]}" stroke="${INK}" stroke-width="4" stroke-linejoin="round" ${r.c ? `clip-path="url(#c${k})"` : ''}/>`; }).join('')}${m.deco.map(x => `<path d="${x.d}" fill="${x.fill || 'none'}" stroke="${x.w ? INK : 'none'}" stroke-width="${x.w}" stroke-linecap="round" stroke-linejoin="round"/>`).join('')}</svg>`;
  const stk = s => `<svg viewBox="-6 -10 212 216" style="width:150px" data-id="${s.id}">${s.sh.map(x => `<path d="${x.d}" fill="${x.f || 'none'}" stroke="${x.s || 'none'}" stroke-width="${x.w}" stroke-linecap="round" stroke-linejoin="round"/>`).join('')}</svg>`;
  fs.writeFileSync(process.argv[2], `<body style="margin:8px;background:#ddd"><div style="display:grid;grid-template-columns:repeat(3,1fr);gap:8px">${motifs.map(pic).join('')}</div><div>${S.map(stk).join('')}</div>`);
}

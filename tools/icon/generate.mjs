// generate.mjs — makes every icon file of the app from ONE drawing, artwork/icon.svg.
//
// Writes (and nothing else):
//   app/src/main/res/values/ic_launcher_background.xml     launcher background colour
//   app/src/main/res/drawable/ic_launcher_foreground.xml    launcher foreground (vector, 108 dp)
//   app/src/main/res/drawable/ic_launcher_monochrome.xml    themed icon, Android 13+ (one colour, drawn by the phone)
//   app/src/main/res/drawable/ic_splash_icon.xml            splash screen icon (288 dp, same proportions)
//   app/src/main/res/drawable/ic_qs_adns.xml                Quick Settings tile + notification icon (24 dp, white)
//   app/src/main/res/drawable/ic_adns_filled.xml            large icon in Settings (96 dp, tinted by the app)
//   fastlane/metadata/android/en-US/images/icon.png         512 x 512 store icon (F-Droid)
//   tools/icon/preview.png                                  circle, rounded square, themed, tile (git-ignored)
// mipmap-anydpi-v26/ic_launcher*.xml (which put the layers together) are fixed and not generated. With minSdk 27
// every phone uses them, so the app ships no PNG/WebP launcher icons.
// (The drawables ic_qs_adns / ic_adns_filled keep ADNS's names so no code has to change.)
//
// Android can't use SVG files; it has its own "vector drawable" XML with the same path language ("d"), so paths
// are copied across unchanged. Chromium (through Playwright) measures the drawing and draws the PNGs.
//
// Run: cd tools/icon && npm install && npx playwright install chromium && npm run generate
// (Claude's sandbox: ln -sfn /opt/node-tools/node_modules node_modules && CHROMIUM_PATH=/opt/pw-browsers/chromium node generate.mjs; rm node_modules)
import { chromium } from 'playwright';
import { readFileSync, writeFileSync, mkdirSync } from 'fs';
import { fileURLToPath } from 'url';
import path from 'path';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../..');
const SVG_FILE = path.join(ROOT, 'artwork/icon.svg');
const RES = path.join(ROOT, 'app/src/main/res');
const STORE_ICON = path.join(ROOT, 'fastlane/metadata/android/en-US/images/icon.png');
const SAFE = { min: 21, max: 87 }; // the 66 dp circle's square; launchers may cut anything outside

function fail(message) {
    console.error('ERROR: ' + message);
    process.exit(1);
}

// Comments are dropped first: the SVG's own instructions show example tags that must not be read as the drawing.
const svg = readFileSync(SVG_FILE, 'utf8').replace(/<!--[\s\S]*?-->/g, '');
const attr = (tag, name) => { const m = tag.match(new RegExp('\\s' + name + '="([^"]*)"')); return m ? m[1] : null; };
const colour = (value, what) => {
    if (!/^#[0-9A-Fa-f]{6}$/.test(value || '')) fail(what + ' must be a colour like #2E6B5E, found "' + value + '"');
    return value.toUpperCase();
};

if (attr(svg.match(/<svg[^>]*>/)[0], 'viewBox') !== '0 0 108 108') fail('the <svg> needs viewBox="0 0 108 108"');

const bgTag = (svg.match(/<rect[^>]*id="background"[^>]*\/?>/) || [])[0] || fail('missing <rect id="background" …/>');
const background = colour(attr(bgTag, 'fill'), 'the background fill');

const fg = svg.match(/<g([^>]*)id="foreground"([^>]*)>([\s\S]*?)<\/g>/) || fail('missing <g id="foreground">…</g>');
const transform = attr(' ' + fg[1] + fg[2], 'transform') || fail('the foreground needs transform="translate(x y) scale(s)"');
const t = transform.match(/^\s*translate\(\s*([-\d.]+)[\s,]+([-\d.]+)\s*\)\s*scale\(\s*([-\d.]+)\s*\)\s*$/)
    || fail('the foreground transform must be "translate(x y) scale(s)", found "' + transform + '"');
const [tx, ty, scale] = [Number(t[1]), Number(t[2]), Number(t[3])];
const inner = fg[3];
const paths = [...inner.matchAll(/<path\b[^>]*\/?>/g)].map(m => m[0]);
if (!paths.length) fail('the foreground has no <path>');
if (inner.replace(/<path\b[^>]*\/?>/g, '').replace(/<\/path>/g, '').trim()) fail('the foreground may only contain <path> elements');
const layers = paths.map(p => ({
    d: attr(p, 'd') || fail('a <path> has no d'),
    fill: colour(attr(p, 'fill'), 'a path fill'),
    evenOdd: attr(p, 'fill-rule') === 'evenodd',
}));

const GENERATED = `<!-- GENERATED from artwork/icon.svg by tools/icon/generate.mjs. Don't edit by hand: edit the SVG and run the
     generator (BUILDING.md, "Development tools"). -->`;
const pathXml = (l, fill, indent) => `${indent}<path
${indent}    android:fillColor="${fill(l)}"${l.evenOdd ? `\n${indent}    android:fillType="evenOdd"` : ''}
${indent}    android:pathData="${l.d}" />
`;
// size: the drawable's size in dp; viewport 108 = adaptive-icon layout (with the SVG's transform), 24 = the bare glyph.
const vector = (size, viewport, fill) => {
    const grouped = viewport === 108;
    const body = layers.map(l => pathXml(l, fill, grouped ? '        ' : '    ')).join('');
    return `<?xml version="1.0" encoding="utf-8"?>
${GENERATED}
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="${size}dp"
    android:height="${size}dp"
    android:viewportWidth="${viewport}"
    android:viewportHeight="${viewport}">
` + (grouped ? `    <group
        android:scaleX="${scale}"
        android:scaleY="${scale}"
        android:translateX="${tx}"
        android:translateY="${ty}">
${body}    </group>
` : body) + '</vector>\n';
};
const own = l => '#FF' + l.fill.slice(1);
const files = {
    'values/ic_launcher_background.xml': `<?xml version="1.0" encoding="utf-8"?>
${GENERATED}
<resources>
    <color name="ic_launcher_background">${background}</color>
</resources>
`,
    'drawable/ic_launcher_foreground.xml': vector(108, 108, own),
    'drawable/ic_launcher_monochrome.xml': vector(108, 108, () => '@color/splash_icon_tint'),
    'drawable/ic_splash_icon.xml': vector(288, 108, () => '@color/splash_icon_tint'),
    'drawable/ic_qs_adns.xml': vector(24, 24, () => '@android:color/white'),
    'drawable/ic_adns_filled.xml': vector(96, 24, () => '@android:color/white'),
};

// Chromium: check the glyph stays in its 24 x 24 box and the icon in the safe zone; then draw the PNGs.
const browser = await chromium.launch(process.env.CHROMIUM_PATH ? { executablePath: process.env.CHROMIUM_PATH } : {});
const page = await browser.newPage({ viewport: { width: 512, height: 512 } });
const svgBody = svg.replace(/^[\s\S]*?(<svg)/, '$1');
await page.setContent(`<body style="margin:0">${svgBody.replace('<svg', '<svg id="art" style="width:512px;height:512px;display:block"')}</body>`);
const glyph = await page.evaluate(() => {
    const b = document.querySelector('#foreground').getBBox(); // untransformed: the 24 x 24 drawing space
    return { left: b.x, top: b.y, right: b.x + b.width, bottom: b.y + b.height };
});
if (glyph.left < -0.01 || glyph.top < -0.01 || glyph.right > 24.01 || glyph.bottom > 24.01) {
    await browser.close(); fail('the paths leave the 24 x 24 box: ' + JSON.stringify(glyph));
}
const box = { left: tx + glyph.left * scale, top: ty + glyph.top * scale, right: tx + glyph.right * scale, bottom: ty + glyph.bottom * scale };
console.log('Foreground spans x ' + box.left.toFixed(2) + '–' + box.right.toFixed(2) + ', y ' + box.top.toFixed(2) + '–'
    + box.bottom.toFixed(2) + ' (safe zone ' + SAFE.min + '–' + SAFE.max + ')');
if (Object.values(box).some(v => v < SAFE.min - 0.01 || v > SAFE.max + 0.01)) {
    await browser.close(); fail('the foreground reaches outside the safe zone: make it smaller');
}

mkdirSync(path.dirname(STORE_ICON), { recursive: true });
await page.screenshot({ path: STORE_ICON, clip: { x: 0, y: 0, width: 512, height: 512 } });

// Preview: circle, rounded square, themed (one colour on a light background), and the tile glyph on dark grey.
const shapes = ['<circle cx="54" cy="54" r="36"/>', '<rect x="18" y="18" width="72" height="72" rx="16"/>'];
const themed = svgBody.replace(/<rect[^>]*id="background"[^>]*\/?>/, '<rect width="108" height="108" fill="#D6E4FF"/>')
    .replace(/fill="#[0-9A-Fa-f]{6}"(?=[^>]*\sd=)/g, 'fill="#0B2545"');
const tile = svgBody.replace(/<rect[^>]*id="background"[^>]*\/?>/, '<rect width="108" height="108" fill="#303030"/>');
const clip = (art, shape, i) => art.replace(/<svg[^>]*>/, m => m + `<defs><clipPath id="s${i}">${shape}</clipPath></defs><g clip-path="url(#s${i})">`)
    .replace('</svg>', '</g></svg>').replace('<svg', '<svg style="width:200px;height:200px"');
await page.setViewportSize({ width: 880, height: 220 });
await page.setContent('<body style="margin:0;padding:10px;display:flex;gap:20px;background:#eee">'
    + clip(svgBody, shapes[0], 0) + clip(svgBody, shapes[1], 1) + clip(themed, shapes[0], 2) + clip(tile, shapes[1], 3) + '</body>');
await page.screenshot({ path: path.join(HERE, 'preview.png') });
await browser.close();

for (const [file, text] of Object.entries(files)) writeFileSync(path.join(RES, file), text);
console.log('Wrote ' + Object.keys(files).join(', ') + ', the store icon and preview.png');

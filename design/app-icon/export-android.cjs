// Export the selected SVG without depending on Android build tooling.
// Usage: node export-android.cjs <path-to-sharp-module>
const fs = require('node:fs/promises');
const path = require('node:path');
const sharp = require(process.argv[2] || 'sharp');
const design = __dirname;
const res = path.resolve(design, '../../h3-studio-android/app/src/main/res');

async function main() {
  const source = await fs.readFile(path.join(design, '03-three-frames.svg'), 'utf8');
  const definitions = source.match(/<defs>([\s\S]*?)<\/defs>/)[1];
  const start = source.indexOf('<g filter="url(#shadow)">');
  const end = source.indexOf('<rect x="1" y="1"', start);
  const art = source.slice(start, end);
  // 512 design units occupy the central 72dp of the 108dp adaptive layer.
  const svg = (defs, body) => '<svg xmlns="http://www.w3.org/2000/svg" width="768" height="768" viewBox="0 0 768 768"><defs>' + defs + '</defs><g transform="translate(128 128)">' + body + '</g></svg>';
  const foreground = svg(definitions, art);
  const brackets = '<path d="M227 263V232Q227 221 238 221H261M351 277V309Q351 320 340 320H317" fill="none" stroke="black" stroke-width="13" stroke-linecap="round" stroke-linejoin="round" transform="rotate(13 289 270)"/>';
  const monoDefs = '<mask id="details" maskUnits="userSpaceOnUse" x="0" y="0" width="512" height="512"><rect width="512" height="512" fill="white"/>' + brackets + '</mask>';
  const monoArt = '<g mask="url(#details)"><rect x="118" y="130" width="207" height="234" rx="39" transform="rotate(-17 221.5 247)" fill="black" opacity=".48"/><rect x="154" y="139" width="207" height="234" rx="39" transform="rotate(-2 257.5 256)" fill="black" opacity=".72"/><rect x="186" y="153" width="207" height="234" rx="39" transform="rotate(13 289 270)" fill="black"/></g>';
  const monochrome = svg(monoDefs, monoArt);
  await fs.mkdir(path.join(res, 'drawable-nodpi'), {recursive: true});
  await fs.writeFile(path.join(design, '03-foreground.svg'), foreground);
  await fs.writeFile(path.join(design, '03-monochrome.svg'), monochrome);
  await sharp(Buffer.from(foreground)).resize(648, 648).png().toFile(path.join(res, 'drawable-nodpi/ic_launcher_foreground.png'));
  await sharp(Buffer.from(monochrome)).resize(648, 648).png().toFile(path.join(res, 'drawable-nodpi/ic_launcher_monochrome.png'));
  await sharp(Buffer.from(monochrome)).trim().resize(320, 320, {fit: 'contain', background: '#00000000'}).png().toFile(path.join(res, 'drawable-nodpi/ic_about_logo.png'));
  await sharp(Buffer.from(source)).resize(512, 512).png().toFile(path.join(res, 'mipmap/ic_launcher.png'));
  console.log('Exported three-frame glass launcher assets.');
}
main().catch(error => { console.error(error); process.exitCode = 1; });

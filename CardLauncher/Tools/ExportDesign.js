// Turns the approved HTML prototype's icons and app lists into small text assets.
// Packages.txt goes to Git. PackagesPrivate.txt (same format, optional) names the apps on one person's own phone:
// it and the *Private.txt assets made from it stay on this computer.
// Run: node Tools/ExportDesign.js ../../LauncherCardsPrototype.html
const fs = require("fs"), path = require("path");
const html = fs.readFileSync(process.argv[2], "utf8");
const code = html.slice(html.indexOf("const GLYPHS="), html.indexOf("const state="));
const names = html.match(/^const FIXED_HUES=.*$/m)[0];
const design = new Function(code + names + ";return {GLYPHS,CATALOG,BOX_STYLE,QUICK,SHORT_NAMES,FIXED_HUES,HUES}")();
const round = value => String(Math.round(value * 100) / 100);

function arcToCurves(x1, y1, rx, ry, turn, large, sweep, x2, y2) {
  if (x1 === x2 && y1 === y2) return [];
  const phi = turn * Math.PI / 180, cos = Math.cos(phi), sin = Math.sin(phi);
  const dx = (x1 - x2) / 2, dy = (y1 - y2) / 2, px = cos * dx + sin * dy, py = -sin * dx + cos * dy;
  const grow = px * px / (rx * rx) + py * py / (ry * ry);
  if (grow > 1) { rx *= Math.sqrt(grow); ry *= Math.sqrt(grow); }
  const top = rx * rx * ry * ry - rx * rx * py * py - ry * ry * px * px;
  const factor = (large === sweep ? -1 : 1) * Math.sqrt(Math.max(0, top / (rx * rx * py * py + ry * ry * px * px)));
  const cxp = factor * rx * py / ry, cyp = -factor * ry * px / rx;
  const cx = cos * cxp - sin * cyp + (x1 + x2) / 2, cy = sin * cxp + cos * cyp + (y1 + y2) / 2;
  const start = Math.atan2((py - cyp) / ry, (px - cxp) / rx);
  let delta = Math.atan2((-py - cyp) / ry, (-px - cxp) / rx) - start;
  if (sweep && delta < 0) delta += 2 * Math.PI;
  if (!sweep && delta > 0) delta -= 2 * Math.PI;
  const count = Math.ceil(Math.abs(delta) / (Math.PI / 2) - 1e-9), step = delta / count, k = 4 / 3 * Math.tan(step / 4), out = [];
  const point = (a, b) => [cx + rx * a * cos - ry * b * sin, cy + rx * a * sin + ry * b * cos];
  for (let index = 0; index < count; index++) {
    const a = start + index * step, b = a + step;
    out.push([...point(Math.cos(a) - k * Math.sin(a), Math.sin(a) + k * Math.cos(a)), ...point(Math.cos(b) + k * Math.sin(b), Math.sin(b) - k * Math.cos(b)), ...point(Math.cos(b), Math.sin(b))]);
  }
  return out;
}
function flatten(d) {
  const SIZE = { M: 2, L: 2, H: 1, V: 1, C: 6, S: 4, Q: 4, A: 7, Z: 0 };
  let at = 0, command = "", x = 0, y = 0, startX = 0, startY = 0, lastX = 0, lastY = 0, out = "", previous = "";
  const skip = () => { while (/[\s,]/.test(d[at] || "")) at++; };
  const number = () => { skip(); const match = /^[+-]?(\d+\.?\d*|\.\d+)(e[+-]?\d+)?/.exec(d.slice(at)); if (!match) throw new Error("number at " + at + " in " + d); at += match[0].length; return +match[0]; };
  const flag = () => { skip(); return +d[at++]; };
  const emit = (letter, values) => { out += letter + values.map(round).join(" ") + " "; };
  for (skip(); at < d.length; skip()) {
    if (/[a-zA-Z]/.test(d[at])) command = d[at++]; else if (command === "M") command = "L"; else if (command === "m") command = "l";
    const upper = command.toUpperCase(), relative = command !== upper, baseX = relative ? x : 0, baseY = relative ? y : 0;
    if (!(upper in SIZE) || upper === "Q") throw new Error("command " + command);
    if (upper === "Z") { emit("Z", []); x = startX; y = startY; previous = upper; continue; }
    if (upper === "A") {
      const rx = number(), ry = number(), turn = number(), large = flag(), sweep = flag(), endX = number() + baseX, endY = number() + baseY;
      arcToCurves(x, y, rx, ry, turn, large, sweep, endX, endY).forEach(curve => emit("C", curve)); x = endX; y = endY;
    } else {
      const v = Array.from({ length: SIZE[upper] }, number);
      if (upper === "H") { x = v[0] + baseX; emit("L", [x, y]); }
      else if (upper === "V") { y = v[0] + baseY; emit("L", [x, y]); }
      else if (upper === "M" || upper === "L") { x = v[0] + baseX; y = v[1] + baseY; emit(upper, [x, y]); if (upper === "M") { startX = x; startY = y; } }
      else {
        const p = v.map((value, index) => value + (index % 2 ? baseY : baseX));
        if (upper === "S") p.unshift(...(/[CS]/.test(previous) ? [2 * x - lastX, 2 * y - lastY] : [x, y]));
        emit("C", p); lastX = p[2]; lastY = p[3]; x = p[4]; y = p[5];
      }
    }
    previous = upper;
  }
  return out.trim();
}
function toPath(svg) {
  return [...svg.matchAll(/<(\w+)([^>]*)\/>/g)].map(([, tag, rest]) => {
    const a = Object.fromEntries([...rest.matchAll(/([\w-]+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
    if (tag === "path") return flatten(a.d);
    if (tag === "circle" || tag === "ellipse") { const rx = +(a.r || a.rx), ry = +(a.r || a.ry); return flatten(`M${+a.cx - rx} ${a.cy}a${rx} ${ry} 0 1 0 ${2 * rx} 0a${rx} ${ry} 0 1 0 ${-2 * rx} 0z`); }
    if (tag === "rect") { const x = +a.x, y = +a.y, w = +a.width, h = +a.height, r = +(a.rx || 0), arc = (dx, dy) => r ? `a${r} ${r} 0 0 1 ${dx} ${dy}` : ""; return flatten(`M${x + r} ${y}h${w - 2 * r}${arc(r, r)}v${h - 2 * r}${arc(-r, r)}h${2 * r - w}${arc(-r, -r)}v${2 * r - h}${arc(r, -r)}z`); }
    throw new Error("tag " + tag);
  }).join(" ");
}
const assets = path.join(__dirname, "../App/src/main/assets");
const glyphs = { ...design.GLYPHS };
Object.entries(design.BOX_STYLE).forEach(([box, [, mark]]) => glyphs["Box " + box] = mark);
Object.assign(glyphs, {
  "Ui Search": '<circle cx="11" cy="11" r="6.500"/><path d="m16 16 4.500 4.500"/>', "Ui Back": '<path d="M15 5l-7 7 7 7"/>', "Ui Next": '<path d="m9 5 7 7-7 7"/>',
  "Ui List": '<path d="M4.500 6.500h.01M4.500 12h.01M4.500 17.500h.01M9 6.500h11M9 12h11M9 17.500h11"/>', "Ui Grid": '<path d="M4.500 4.500h5.500v5.500h-5.500zM14 4.500h5.500v5.500h-5.500zM4.500 14h5.500v5.500h-5.500zM14 14h5.500v5.500h-5.500z"/>',
  "Ui Up": '<path d="M12 19V5M6 11l6-6 6 6"/>', "Ui Down": '<path d="M12 5v14M6 13l6 6 6-6"/>', "Ui Here": '<path d="M12 2.500 20 21l-8-4-8 4z"/>',
  "Ui Gear": '<circle cx="12" cy="12" r="3.200"/><path d="M12 2.800v2.700M12 18.500v2.700M2.800 12h2.700M18.500 12h2.700M5.500 5.500l1.900 1.900M16.600 16.600l1.900 1.900M18.500 5.500l-1.900 1.900M7.400 16.600l-1.900 1.900"/><circle cx="12" cy="12" r="6.500"/>' });
const boxOf = {}, rank = {};
Object.entries(design.CATALOG).forEach(([box, list]) => list.split(",").forEach((name, index) => { boxOf[name] = box; rank[name] = index; }));
const hueOf = name => design.FIXED_HUES[name] ?? [...name].reduce((sum, char) => sum + char.charCodeAt(0), 0) % design.HUES.length;
const seen = new Set();
const read = file => { const full = path.join(__dirname, file); return fs.existsSync(full) ? fs.readFileSync(full, "utf8").trim().split(/\r?\n/).filter(Boolean) : []; };
const toLine = line => {
  const [id, name] = line.split("="); if (!(name in boxOf)) throw new Error("no category: " + name); seen.add(name);
  return [id, name, boxOf[name], rank[name], hueOf(name), design.SHORT_NAMES[name] || ""].join("|");
};
const open = read("Packages.txt").map(toLine), hidden = read("PackagesPrivate.txt").map(toLine);
const nameOf = line => line.split("|")[1], openNames = new Set(open.map(nameOf));
const isPrivate = name => name in boxOf && !openNames.has(name);
const signs = keep => Object.entries(glyphs).filter(([name]) => keep(name)).map(([name, svg]) => name + "=" + toPath(svg)).join("\n");
const save = (file, text) => { const full = path.join(assets, file); if (text) fs.writeFileSync(full, text); else fs.rmSync(full, { force: true }); };
save("Apps.txt", open.join("\n"));
save("Glyphs.txt", signs(name => !isPrivate(name)));
save("AppsPrivate.txt", hidden.join("\n"));
save("GlyphsPrivate.txt", hidden.length ? signs(isPrivate) : "");
console.log("glyphs", Object.keys(glyphs).length, "apps", open.length, "private apps", hidden.length, "not mapped:", Object.keys(boxOf).filter(name => !seen.has(name)).length);

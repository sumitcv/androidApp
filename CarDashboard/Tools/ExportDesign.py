"""Copies the colours and icons of CarDashboardDesign.html into the app, so both always look the same.
Run: python Tools/ExportDesign.py ../../CarInfotainment/CarDashboardDesign.html"""
import re, sys, pathlib
ROOT = pathlib.Path(__file__).resolve().parent.parent
MAIN = ROOT / 'App/src/main'
html = open(sys.argv[1], encoding='utf-8').read()

KEYS = ['bg', 'surface', 'sunken', 'ink', 'muted', 'line', 'accent', 'accentInk', 'dome', 'domeInk', 'domeTrack', 'route', 'danger', 'float', 'land']
NAMES = {'bg': 'page', 'float': 'floating'}
def readPalette(name):
    block = re.search(r'\[data-palette="%s"\] \{(.*?)\}' % name, html, re.S).group(1)
    values = dict(re.findall(r'--(\w+): (#[0-9A-Fa-f]{6})', block))
    return ', '.join('%s = 0x%s' % (NAMES.get(key, key), values[key][1:].upper()) for key in KEYS)
sets = re.search(r'const PALETTES = \{ light: \[(.*?)\], dark: \[(.*?)\] \};', html)
rows = []
for index, isDark in ((1, False), (2, True)):
    for name, label in re.findall(r"\['(\w+)', '([^']+)'\]", sets.group(index)):
        rows.append('    Palette("%s", "%s", isDark = %s, %s),' % (name, label, str(isDark).lower(), readPalette(name)))
(MAIN / 'java/com/local/cardashboard/Palettes.kt').write_text(
    'package com.local.cardashboard\n\n// Written by Tools/ExportDesign.py from the approved design. Change the design, not this file.\nval PALETTES = listOf(\n' + '\n'.join(rows) + '\n)\n', encoding='utf-8', newline='\n')

def number(text): return ('%.3f' % float(text)).rstrip('0').rstrip('.')
def toPath(tag, values):
    if tag == 'path': return values['d']
    if tag == 'circle':
        x, y, r = (float(values[key]) for key in ('cx', 'cy', 'r'))
        return 'M%s %sa%s %s 0 1 0 %s 0a%s %s 0 1 0 %s 0z' % tuple(map(number, (x - r, y, r, r, 2 * r, r, r, -2 * r)))
    x, y, w, h = (float(values[key]) for key in ('x', 'y', 'width', 'height')); r = float(values.get('rx', 0))
    return 'M%s %sh%sa%s %s 0 0 1 %s %sv%sa%s %s 0 0 1 %s %sh%sa%s %s 0 0 1 %s %sv%sa%s %s 0 0 1 %s %sz' % tuple(map(number, (
        x + r, y, w - 2 * r, r, r, r, r, h - 2 * r, r, r, -r, r, -(w - 2 * r), r, r, -r, -r, -(h - 2 * r), r, r, r, -r)))
def snake(name): return re.sub(r'([A-Z])', r'_\1', name).lower()  # Android only accepts lower-case resource names
icons = re.search(r'const ICONS = \{(.*?)\n\};', html, re.S).group(1)
for name, body in re.findall(r"(\w+): '(<.*?>)'", icons):
    parts = []
    for tag, attributes in re.findall(r'<(path|circle|rect) (.*?)/>', body):
        values = dict(re.findall(r'([\w-]+)="([^"]*)"', attributes))
        fill = ' android:fillColor="#FFFFFF"' if values.get('class') == 'filled' else ''
        parts.append('    <path android:pathData="%s"%s android:strokeColor="#FFFFFF" android:strokeWidth="%s" android:strokeLineCap="round" android:strokeLineJoin="round" />' % (toPath(tag, values), fill, values.get('stroke-width', '2')))
    (MAIN / ('res/drawable/icon_%s.xml' % snake(name))).write_text('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n' + '\n'.join(parts) + '\n</vector>\n', encoding='utf-8', newline='\n')
print(len(rows), 'palettes')

"""Puts test screens in a grid: MakeGrid.py <output> <columns> <width of one> <name> [name...]"""
import sys
from PIL import Image
output, columns, width, names = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4:]
pictures = [Image.open(f'App/build/Screens/{name}.png').convert('RGB') for name in names]
pictures = [p.resize((width, p.height * width // p.width), Image.LANCZOS) for p in pictures]
height = max(p.height for p in pictures); rows = -(-len(pictures) // columns)
sheet = Image.new('RGB', (columns * (width + 12), rows * (height + 12)), (128, 128, 128))
for i, p in enumerate(pictures): sheet.paste(p, (i % columns * (width + 12), i // columns * (height + 12)))
sheet.save(output)

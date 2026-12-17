"""Prueba rápida del motor (se corre en la compilación): crea un PDF con una imagen grande y lo comprime."""
import os
import tempfile

import pymupdf

import compresor

carpeta = tempfile.mkdtemp()
ruta = os.path.join(carpeta, "prueba.pdf")
doc = pymupdf.open()
pagina = doc.new_page()
pix = pymupdf.Pixmap(pymupdf.csRGB, pymupdf.IRect(0, 0, 2400, 3000), False)
pix.set_rect(pix.irect, (40, 120, 200))
for x in range(0, 2400, 7):
    pix.set_rect(pymupdf.IRect(x, 0, x + 3, 3000), (240, (x * 7) % 255, 30))
pagina.insert_image(pagina.rect, pixmap=pix)
doc.save(ruta)
for nombre, nivel in compresor.NIVELES.items():
    salida, antes, despues = compresor.comprimir(ruta, nivel)
    print(nombre, compresor.tamano(antes), "->", compresor.tamano(despues))
    assert salida and despues < antes, "no se redujo el tamaño"
print("OK")

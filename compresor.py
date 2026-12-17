"""Compresor de PDF: ventana sencilla para reducir el peso de archivos PDF en Windows.

Elige uno o varios PDF, el nivel de compresión y listo: el resultado se guarda junto
al original como "<nombre> (comprimido).pdf". Nunca se modifica el archivo original.
"""

import os
import sys
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

import pymupdf

# (dpi por encima del cual se reduce, dpi final, calidad JPEG)
NIVELES = {
    "Alta calidad (compresión ligera)": (200, 150, 85),
    "Equilibrado (recomendado)": (150, 120, 70),
    "Máxima compresión (archivo más ligero)": (110, 90, 55),
}
AZUL = "#0b5cad"


def tamano(n: int) -> str:
    for unidad in ("B", "KB", "MB", "GB"):
        if n < 1024 or unidad == "GB":
            return f"{n:.0f} {unidad}" if unidad == "B" else f"{n:.1f} {unidad}"
        n /= 1024
    return f"{n:.1f} GB"


def destino_para(ruta: str) -> str:
    base, _ = os.path.splitext(ruta)
    salida = f"{base} (comprimido).pdf"
    i = 2
    while os.path.exists(salida):
        salida = f"{base} (comprimido {i}).pdf"
        i += 1
    return salida


def comprimir(ruta: str, nivel: tuple[int, int, int]) -> tuple[str, int, int]:
    """Comprime un PDF. Devuelve (ruta_salida, bytes_antes, bytes_despues)."""
    umbral, dpi, calidad = nivel
    antes = os.path.getsize(ruta)
    doc = pymupdf.open(ruta)
    if doc.needs_pass:
        doc.close()
        raise ValueError("El PDF tiene contraseña.")
    # Re-muestrea y re-comprime las imágenes (lo que más pesa en escaneos y fotos).
    doc.rewrite_images(dpi_threshold=umbral, dpi_target=dpi, quality=calidad, lossy=True, lossless=True, bitonal=True, color=True, gray=True, set_to_gray=False)
    try:
        doc.subset_fonts()
    except Exception:
        pass
    salida = destino_para(ruta)
    doc.save(salida, garbage=4, deflate=True, deflate_images=True, deflate_fonts=True, clean=True, use_objstms=1)
    doc.close()
    despues = os.path.getsize(salida)
    if despues >= antes:
        # No se logró reducir: se descarta el resultado para no entregar un archivo más pesado.
        os.remove(salida)
        return "", antes, antes
    return salida, antes, despues


class App(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title("Compresor de PDF")
        self.geometry("640x460")
        self.minsize(560, 420)
        self.configure(bg="white")
        self.archivos: list[str] = []
        try:
            if sys.platform == "win32":
                self.iconbitmap(default=recurso("icono.ico"))
            else:
                self.iconphoto(True, tk.PhotoImage(file=recurso("icono.png")))
        except Exception:
            pass

        estilo = ttk.Style(self)
        for tema in ("vista", "clam"):  # "vista" en Windows; "clam" se ve limpio en Linux
            try:
                estilo.theme_use(tema)
                break
            except tk.TclError:
                continue
        estilo.configure("Titulo.TLabel", font=("Segoe UI", 18, "bold"), foreground=AZUL, background="white")
        estilo.configure("Sub.TLabel", font=("Segoe UI", 10), foreground="#555", background="white")
        estilo.configure("TLabel", background="white", font=("Segoe UI", 10))
        estilo.configure("TFrame", background="white")
        estilo.configure("Grande.TButton", font=("Segoe UI", 11, "bold"), padding=(14, 8))

        raiz = ttk.Frame(self, padding=20)
        raiz.pack(fill="both", expand=True)

        ttk.Label(raiz, text="Compresor de PDF", style="Titulo.TLabel").pack(anchor="w")
        ttk.Label(raiz, text="Reduce el peso de tus PDF. El original nunca se modifica.", style="Sub.TLabel").pack(anchor="w", pady=(0, 14))

        fila = ttk.Frame(raiz)
        fila.pack(fill="x")
        ttk.Button(fila, text="Elegir PDF…", command=self.elegir).pack(side="left")
        ttk.Button(fila, text="Quitar todos", command=self.limpiar).pack(side="left", padx=8)

        self.lista = tk.Listbox(raiz, height=8, font=("Segoe UI", 10), activestyle="none", borderwidth=1, relief="solid", highlightthickness=0)
        self.lista.pack(fill="both", expand=True, pady=10)

        fila2 = ttk.Frame(raiz)
        fila2.pack(fill="x")
        ttk.Label(fila2, text="Nivel:").pack(side="left")
        self.nivel = tk.StringVar(value="Equilibrado (recomendado)")
        ttk.Combobox(fila2, textvariable=self.nivel, values=list(NIVELES), state="readonly", width=40).pack(side="left", padx=8)

        self.progreso = ttk.Progressbar(raiz, mode="determinate")
        self.progreso.pack(fill="x", pady=(14, 6))
        self.estado = ttk.Label(raiz, text="Elige uno o varios archivos PDF para empezar.")
        self.estado.pack(anchor="w")

        self.boton = ttk.Button(raiz, text="Comprimir", style="Grande.TButton", command=self.iniciar)
        self.boton.pack(anchor="e", pady=(12, 0))

        # Permite abrir el programa arrastrando PDFs sobre el .exe.
        for arg in sys.argv[1:]:
            if arg.lower().endswith(".pdf") and os.path.isfile(arg):
                self.agregar(arg)

    def agregar(self, ruta: str) -> None:
        if ruta not in self.archivos:
            self.archivos.append(ruta)
            self.lista.insert("end", f"{os.path.basename(ruta)}   —   {tamano(os.path.getsize(ruta))}")

    def elegir(self) -> None:
        rutas = filedialog.askopenfilenames(title="Elige los PDF", filetypes=[("Archivos PDF", "*.pdf")])
        for r in rutas:
            self.agregar(r)
        if self.archivos:
            self.estado.config(text=f"{len(self.archivos)} archivo(s) listo(s).")

    def limpiar(self) -> None:
        self.archivos.clear()
        self.lista.delete(0, "end")
        self.progreso["value"] = 0
        self.estado.config(text="Elige uno o varios archivos PDF para empezar.")

    def iniciar(self) -> None:
        if not self.archivos:
            messagebox.showinfo("Compresor de PDF", "Primero elige al menos un PDF.")
            return
        self.boton.state(["disabled"])
        self.progreso.config(maximum=len(self.archivos), value=0)
        threading.Thread(target=self.trabajar, args=(list(self.archivos), NIVELES[self.nivel.get()]), daemon=True).start()

    def trabajar(self, archivos: list[str], nivel: tuple[int, int, int]) -> None:
        resultados = []
        for i, ruta in enumerate(archivos):
            self.after(0, self.estado.config, {"text": f"Comprimiendo {os.path.basename(ruta)}…"})
            try:
                salida, antes, despues = comprimir(ruta, nivel)
                if salida:
                    ahorro = 100 * (1 - despues / antes)
                    resultados.append(f"✔ {os.path.basename(ruta)}: {tamano(antes)} → {tamano(despues)} (−{ahorro:.0f}%)")
                else:
                    resultados.append(f"• {os.path.basename(ruta)}: ya estaba optimizado, no se pudo reducir más.")
            except Exception as e:  # noqa: BLE001
                resultados.append(f"✖ {os.path.basename(ruta)}: {e}")
            self.after(0, self.progreso.config, {"value": i + 1})
        self.after(0, self.terminar, resultados, os.path.dirname(archivos[0]))

    def terminar(self, resultados: list[str], carpeta: str) -> None:
        self.boton.state(["!disabled"])
        self.estado.config(text="Listo. Los archivos comprimidos están junto a los originales.")
        if messagebox.askyesno("Compresor de PDF", "\n".join(resultados) + "\n\n¿Abrir la carpeta?"):
            abrir_carpeta(carpeta)


def abrir_carpeta(carpeta: str) -> None:
    try:
        if sys.platform == "win32":
            os.startfile(carpeta)  # type: ignore[attr-defined]
        else:
            import subprocess

            subprocess.Popen(["xdg-open", carpeta])
    except Exception:
        pass


def recurso(nombre: str) -> str:
    base = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(base, nombre)


if __name__ == "__main__":
    App().mainloop()

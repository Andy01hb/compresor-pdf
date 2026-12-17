#!/usr/bin/env bash
# Arma el paquete .deb a partir del binario de PyInstaller (dist/CompresorPDF).
set -euo pipefail
VERSION="${1:-1.0.0}"
R=paquete
rm -rf "$R"
install -Dm755 dist/CompresorPDF "$R/opt/compresor-pdf/CompresorPDF"
install -Dm644 empaquetado/compresor-pdf.desktop "$R/usr/share/applications/compresor-pdf.desktop"
install -Dm644 icono.png "$R/usr/share/icons/hicolor/512x512/apps/compresor-pdf.png"
mkdir -p "$R/usr/bin" "$R/DEBIAN"
ln -s /opt/compresor-pdf/CompresorPDF "$R/usr/bin/compresor-pdf"
cat > "$R/DEBIAN/control" <<CTRL
Package: compresor-pdf
Version: ${VERSION}
Section: utils
Priority: optional
Architecture: amd64
Maintainer: Andy Herrera
Description: Compresor de PDF
 Reduce el peso de archivos PDF (escaneos, fotos, documentos con imágenes).
 El archivo original nunca se modifica.
CTRL
dpkg-deb --root-owner-group --build "$R" "compresor-pdf_${VERSION}_amd64.deb"

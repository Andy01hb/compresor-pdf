package mx.andy.compresorpdf

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.max

/** Nivel de compresión: lado máximo de cada imagen (px) y calidad JPEG. */
data class Nivel(val nombre: String, val maxLado: Int, val calidad: Float)

val NIVELES = listOf(
    Nivel("Alta calidad (compresión ligera)", 2200, 0.85f),
    Nivel("Equilibrado (recomendado)", 1600, 0.70f),
    Nivel("Máxima compresión (más ligero)", 1100, 0.55f),
)

const val AZUL = 0xFF0B5CAD.toInt()
const val CARPETA = "Compresor PDF"

class MainActivity : Activity() {
    private val archivos = mutableListOf<Uri>()
    private lateinit var lista: TextView
    private lateinit var estado: TextView
    private lateinit var progreso: ProgressBar
    private lateinit var boton: Button
    private var nivel = NIVELES[1]
    private var trabajando = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        setContentView(construirPantalla())
        recibir(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recibir(intent)
    }

    // ---------- Pantalla ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun boton(texto: String, primario: Boolean, accion: () -> Unit) = Button(this).apply {
        text = texto
        isAllCaps = false
        textSize = 16f
        setTextColor(if (primario) Color.WHITE else AZUL)
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            if (primario) setColor(AZUL) else { setColor(Color.WHITE); setStroke(dp(2), AZUL) }
        }
        setPadding(dp(20), dp(12), dp(20), dp(12))
        setOnClickListener { accion() }
    }

    private fun construirPantalla(): View {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(24))
            setBackgroundColor(Color.WHITE)
        }
        raiz.addView(TextView(this).apply {
            text = "Compresor de PDF"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(AZUL)
        })
        raiz.addView(TextView(this).apply {
            text = "Reduce el peso de tus PDF. El original nunca se modifica; el resultado se guarda en Descargas › $CARPETA."
            textSize = 14f
            setTextColor(0xFF555555.toInt())
            setPadding(0, dp(4), 0, dp(16))
        })

        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fila.addView(boton("Elegir PDF", false) { elegir() })
        fila.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        fila.addView(boton("Quitar todos", false) { limpiar() })
        raiz.addView(fila)

        lista = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFF222222.toInt())
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xFFF3F6FA.toInt())
            }
        }
        raiz.addView(
            ScrollView(this).apply { addView(lista) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(14); bottomMargin = dp(14) },
        )

        raiz.addView(TextView(this).apply { text = "Nivel de compresión"; textSize = 14f; setTextColor(0xFF555555.toInt()) })
        raiz.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, NIVELES.map { it.nombre })
            setSelection(1)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { nivel = NIVELES[pos] }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })

        progreso = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { progressTintList = android.content.res.ColorStateList.valueOf(AZUL) }
        raiz.addView(progreso, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        estado = TextView(this).apply { textSize = 14f; setTextColor(0xFF333333.toInt()); setPadding(0, dp(6), 0, dp(12)) }
        raiz.addView(estado)

        boton = boton("Comprimir", true) { comprimirTodo() }
        raiz.addView(boton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER })

        refrescar()
        return raiz
    }

    // ---------- Archivos ----------

    private fun elegir() {
        if (trabajando) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK || data == null) return
        val clip = data.clipData
        if (clip != null) for (k in 0 until clip.itemCount) agregar(clip.getItemAt(k).uri)
        else data.data?.let { agregar(it) }
    }

    @Suppress("DEPRECATION")
    private fun recibir(i: Intent?) {
        when (i?.action) {
            Intent.ACTION_SEND -> i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { agregar(it) }
            Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { agregar(it) }
        }
    }

    private fun agregar(uri: Uri) {
        if (uri !in archivos) archivos.add(uri)
        refrescar()
    }

    private fun limpiar() {
        if (trabajando) return
        archivos.clear()
        progreso.progress = 0
        refrescar()
    }

    private fun refrescar() {
        lista.text = if (archivos.isEmpty()) "Aún no hay archivos.\nToca «Elegir PDF» (puedes seleccionar varios) o comparte PDFs hacia esta app."
        else archivos.joinToString("\n") { "• ${nombre(it)}  —  ${tamano(tamanoDe(it))}" }
        estado.text = if (archivos.isEmpty()) "" else "${archivos.size} archivo(s) listo(s)."
    }

    private fun nombre(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment ?: "documento.pdf"

    private fun tamanoDe(uri: Uri): Long =
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else -1L
        } ?: -1L

    // ---------- Compresión ----------

    private fun comprimirTodo() {
        if (trabajando) return
        if (archivos.isEmpty()) { estado.text = "Primero elige al menos un PDF."; return }
        trabajando = true
        boton.isEnabled = false
        boton.alpha = .5f
        val trabajo = archivos.toList()
        val n = nivel
        progreso.max = trabajo.size
        progreso.progress = 0
        thread {
            val resultados = mutableListOf<String>()
            trabajo.forEachIndexed { k, uri ->
                val nom = nombre(uri)
                runOnUiThread { estado.text = "Comprimiendo ${k + 1} de ${trabajo.size}: $nom…" }
                resultados += try {
                    val (antes, despues) = comprimir(uri, nom, n)
                    if (despues < antes) "✔ $nom: ${tamano(antes)} → ${tamano(despues)} (−${(100 * (1 - despues.toDouble() / antes)).toInt()}%)"
                    else "• $nom: ya estaba optimizado, no se pudo reducir más."
                } catch (e: Throwable) {
                    "✖ $nom: ${e.message ?: e.javaClass.simpleName}"
                }
                runOnUiThread { progreso.progress = k + 1 }
            }
            runOnUiThread {
                trabajando = false
                boton.isEnabled = true
                boton.alpha = 1f
                lista.text = resultados.joinToString("\n")
                estado.text = "Listo. Los archivos están en Descargas › $CARPETA."
            }
        }
    }

    /** Comprime un PDF y lo guarda en Descargas. Devuelve (bytes antes, bytes después). */
    private fun comprimir(uri: Uri, nom: String, n: Nivel): Pair<Long, Long> {
        val entrada = File(cacheDir, "entrada.pdf")
        val salida = File(cacheDir, "salida.pdf")
        contentResolver.openInputStream(uri)!!.use { i -> entrada.outputStream().use { i.copyTo(it) } }
        val antes = entrada.length()
        PDDocument.load(entrada, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true
            val hechos = HashMap<COSBase, PDImageXObject?>()
            for (pagina in doc.pages) procesar(doc, pagina.resources, n, hechos, HashSet())
            doc.save(salida)
        }
        val despues = salida.length()
        if (despues < antes) guardarEnDescargas(salida, nom)
        entrada.delete()
        salida.delete()
        return antes to despues
    }

    /** Recorre los recursos de una página (y sus formularios anidados) y re-comprime las imágenes. */
    private fun procesar(doc: PDDocument, res: PDResources?, n: Nivel, hechos: HashMap<COSBase, PDImageXObject?>, formas: HashSet<COSBase>) {
        if (res == null) return
        for (clave in res.xObjectNames.toList()) {
            val xo = try { res.getXObject(clave) } catch (e: Exception) { null } ?: continue
            if (xo is PDFormXObject) {
                if (formas.add(xo.cosObject)) procesar(doc, xo.resources, n, hechos, formas)
                continue
            }
            if (xo !is PDImageXObject) continue
            val original = xo.cosObject
            if (hechos.containsKey(original)) {
                hechos[original]?.let { res.put(clave, it) } // imagen compartida entre páginas
                continue
            }
            hechos[original] = null
            // Se dejan intactas las de 1 bit (escaneos en blanco y negro), las máscaras y las que tienen transparencia.
            if (xo.isStencil || xo.bitsPerComponent == 1) continue
            if (original.containsKey(com.tom_roush.pdfbox.cos.COSName.SMASK) || original.containsKey(com.tom_roush.pdfbox.cos.COSName.MASK)) continue
            val bmp: Bitmap = try { xo.image } catch (e: Throwable) { null } ?: continue
            try {
                val lado = max(bmp.width, bmp.height)
                val escala = if (lado > n.maxLado) n.maxLado.toFloat() / lado else 1f
                val chico = if (escala < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * escala).toInt().coerceAtLeast(1), (bmp.height * escala).toInt().coerceAtLeast(1), true) else bmp
                val jpg = JPEGFactory.createFromImage(doc, chico, n.calidad)
                if (chico !== bmp) chico.recycle()
                if (jpg.cosObject.length < original.length) {
                    res.put(clave, jpg)
                    hechos[original] = jpg
                }
            } catch (e: OutOfMemoryError) {
                // Imagen demasiado grande para la memoria del teléfono: se conserva tal cual.
            } finally {
                bmp.recycle()
            }
        }
    }

    private fun guardarEnDescargas(archivo: File, nom: String) {
        val base = nom.removeSuffix(".pdf").removeSuffix(".PDF")
        val valores = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "$base (comprimido).pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$CARPETA")
        }
        val destino = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valores)
            ?: throw IllegalStateException("No se pudo guardar en Descargas")
        contentResolver.openOutputStream(destino)!!.use { out -> archivo.inputStream().use { it.copyTo(out) } }
    }
}

fun tamano(b: Long): String {
    if (b < 0) return "?"
    var n = b.toDouble()
    for (u in listOf("B", "KB", "MB")) {
        if (n < 1024) return if (u == "B") "${n.toInt()} B" else String.format("%.1f %s", n, u)
        n /= 1024
    }
    return String.format("%.1f GB", n)
}

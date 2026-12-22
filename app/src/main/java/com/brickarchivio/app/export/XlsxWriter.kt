package com.brickarchivio.app.export

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.max

/**
 * Scrive l'inventario in Excel (.xlsx) senza librerie esterne: un .xlsx è uno zip di XML.
 *
 * Stessa struttura del modello Word, adattata al foglio di calcolo:
 *  - riga 1: titolo "INVENTARIO gg/mm/aaaa – Nome" in grassetto;
 *  - riga 2: intestazione Scatola | Contenuto | Andata | Ritorno (grassetto, sfondo grigio);
 *  - poi una riga per ogni voce del contenuto; le celle Scatola, Andata e Ritorno sono
 *    unite verticalmente su tutte le righe del contenitore, così resta "una riga per scatola";
 *  - bordi sottili, testo a capo automatico, stampa A4 verticale adattata alla larghezza
 *    con l'intestazione ripetuta su ogni pagina.
 * Ogni inventario va in un foglio separato.
 *
 * Codice Kotlin puro (nessuna dipendenza Android), verificato dal test JVM XlsxWriterTest.
 */
object XlsxWriter {

    /** Larghezze colonne in caratteri, nella stessa proporzione del modello Word. */
    private val COL_WIDTHS = doubleArrayOf(18.0, 56.0, 11.0, 10.0)
    private const val LINE_HEIGHT_PT = 15.0

    // indici degli stili in styles.xml (cellXfs)
    private const val S_TITLE = 1
    private const val S_HEADER = 2
    private const val S_BOX = 3
    private const val S_CONTENT = 4
    private const val S_CHECK = 5
    private const val S_HEADER_CENTER = 6
    // voci del contenuto senza bordo orizzontale interno: la scatola appare come un unico riquadro
    private const val S_CONTENT_FIRST = 7
    private const val S_CONTENT_MIDDLE = 8
    private const val S_CONTENT_LAST = 9

    fun write(reports: List<InventoryReport>, out: OutputStream) {
        val names = sheetNames(reports)
        ZipOutputStream(out).use { zip ->
            zip.entry("[Content_Types].xml", contentTypes(reports.size))
            zip.entry("_rels/.rels", ROOT_RELS)
            zip.entry("xl/workbook.xml", workbook(names))
            zip.entry("xl/_rels/workbook.xml.rels", workbookRels(reports.size))
            zip.entry("xl/styles.xml", STYLES)
            reports.forEachIndexed { i, r -> zip.entry("xl/worksheets/sheet${i + 1}.xml", sheet(r)) }
        }
    }

    private fun ZipOutputStream.entry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    // --- Foglio ------------------------------------------------------------------------

    internal fun sheet(r: InventoryReport): String {
        val rows = StringBuilder()
        val merges = mutableListOf<String>()

        rows.append(row(1, LINE_HEIGHT_PT * 1.4, cell("A1", r.title, S_TITLE)))
        rows.append(
            row(
                2, null,
                ReportLayout.headers.mapIndexed { c, h -> cell("${col(c)}2", h, if (c >= 2) S_HEADER_CENTER else S_HEADER) }.joinToString("")
            )
        )

        var rowNo = 3
        for (box in r.boxes) {
            val lines = box.lines.ifEmpty { listOf("") }
            val first = rowNo
            lines.forEachIndexed { i, line ->
                val content = if (line.isEmpty()) "" else "• $line"
                // altezza riga: quante righe di testo servono nella colonna Contenuto
                // (e nella colonna Scatola per la prima riga, se il nome è lungo)
                val contentLines = wrappedLines(content, COL_WIDTHS[1])
                val boxLines = if (i == 0) ceil(wrappedLines(box.name, COL_WIDTHS[0]).toDouble() / lines.size).toInt() else 1
                val height = max(contentLines, boxLines) * LINE_HEIGHT_PT
                val cells = cell("A$rowNo", if (i == 0) box.name else "", S_BOX) +
                    cell("B$rowNo", content, when {
                        lines.size == 1 -> S_CONTENT
                        i == 0 -> S_CONTENT_FIRST
                        i == lines.size - 1 -> S_CONTENT_LAST
                        else -> S_CONTENT_MIDDLE
                    }) +
                    cell("C$rowNo", if (i == 0) box.outbound else "", S_CHECK) +
                    cell("D$rowNo", if (i == 0) box.returned else "", S_CHECK)
                rows.append(row(rowNo, height, cells))
                rowNo++
            }
            val last = rowNo - 1
            if (last > first) {
                merges += "A$first:A$last"
                merges += "C$first:C$last"
                merges += "D$first:D$last"
            }
        }

        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="$NS_MAIN" xmlns:r="$NS_REL">""")
            append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>""")
            append("""<dimension ref="A1:D${max(2, rowNo - 1)}"/>""")
            // intestazione bloccata durante lo scorrimento
            append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="15"/>""")
            append("<cols>")
            COL_WIDTHS.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
            append("</cols>")
            append("<sheetData>").append(rows).append("</sheetData>")
            if (merges.isNotEmpty()) {
                append("""<mergeCells count="${merges.size}">""")
                merges.forEach { append("""<mergeCell ref="$it"/>""") }
                append("</mergeCells>")
            }
            // margini come il modello: 2 cm ai lati (0,79"), 2,5 cm sopra e sotto (0,98")
            append("""<pageMargins left="0.79" right="0.79" top="0.98" bottom="0.98" header="0.3" footer="0.3"/>""")
            append("""<pageSetup paperSize="9" orientation="portrait" fitToWidth="1" fitToHeight="0"/>""")
            append("</worksheet>")
        }
    }

    private fun row(n: Int, heightPt: Double?, cells: String): String {
        val ht = heightPt?.let { """ ht="${"%.1f".format(java.util.Locale.ROOT, it)}" customHeight="1"""" } ?: ""
        return """<row r="$n"$ht>$cells</row>"""
    }

    private fun cell(ref: String, text: String, style: Int): String =
        if (text.isEmpty()) """<c r="$ref" s="$style"/>"""
        else """<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${escape(text)}</t></is></c>"""

    private fun col(i: Int) = ('A' + i).toString()

    /** Stima delle righe occupate da un testo a capo automatico in una colonna larga [widthChars]. */
    internal fun wrappedLines(text: String, widthChars: Double): Int {
        if (text.isEmpty()) return 1
        val perLine = max(1.0, widthChars * 1.1) // in Calibri 11 entrano ~1,1 caratteri medi per unità
        return text.split('\n').sumOf { part -> max(1, ceil(part.length / perLine).toInt()) }
    }

    // --- Cartella di lavoro --------------------------------------------------------------

    /** Nomi dei fogli: max 31 caratteri, senza caratteri vietati, univoci. */
    internal fun sheetNames(reports: List<InventoryReport>): List<String> {
        val used = mutableSetOf<String>()
        return reports.mapIndexed { i, r ->
            // nome dell'esposizione (dopo " – "); se manca, la data
            val base = (r.title.substringAfter(" – ", "").ifBlank { r.title.removePrefix("INVENTARIO") })
                .trim(' ', '–', '-')
                .replace(Regex("[\\[\\]:*?/\\\\']"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { "Inventario" }
                .take(31)
            var name = base
            var n = 2
            while (name.lowercase() in used) {
                val suffix = " ($n)"
                name = base.take(31 - suffix.length) + suffix
                n++
            }
            used += name.lowercase()
            name.ifBlank { "Foglio${i + 1}" }
        }
    }

    private fun workbook(names: List<String>) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="$NS_MAIN" xmlns:r="$NS_REL"><sheets>""")
        names.forEachIndexed { i, n ->
            append("""<sheet name="${escape(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""")
        }
        append("</sheets><definedNames>")
        // riga di intestazione ripetuta in stampa
        names.forEachIndexed { i, n ->
            val quoted = "'" + n.replace("'", "''") + "'"
            append("""<definedName name="_xlnm.Print_Titles" localSheetId="$i">${escape(quoted)}!${'$'}2:${'$'}2</definedName>""")
        }
        append("</definedNames></workbook>")
    }

    private fun workbookRels(count: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..count) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${count + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun contentTypes(count: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..count) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun escape(s: String) = buildString {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n') append(ch)
            }
        }
    }

    private const val NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    private const val ROOT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    /**
     * Stili: 0 normale, 1 titolo, 2 intestazione, 3 scatola, 4 contenuto, 5 andata/ritorno,
     * 6 intestazione centrata, 7-9 voce prima/intermedia/ultima di una scatola.
     * Il riempimento 1 (gray125) è obbligatorio per Excel anche se non usato.
     */
    private val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="$NS_MAIN">
<fonts count="3">
<font><sz val="11"/><name val="Calibri"/><family val="2"/></font>
<font><b/><sz val="11"/><name val="Calibri"/><family val="2"/></font>
<font><b/><sz val="13"/><name val="Calibri"/><family val="2"/></font>
</fonts>
<fills count="3">
<fill><patternFill patternType="none"/></fill>
<fill><patternFill patternType="gray125"/></fill>
<fill><patternFill patternType="solid"><fgColor rgb="FF${ReportLayout.HEADER_FILL}"/><bgColor indexed="64"/></patternFill></fill>
</fills>
<borders count="5">
<border><left/><right/><top/><bottom/><diagonal/></border>
<border><left style="thin"><color auto="1"/></left><right style="thin"><color auto="1"/></right><top style="thin"><color auto="1"/></top><bottom style="thin"><color auto="1"/></bottom><diagonal/></border>
<border><left style="thin"><color auto="1"/></left><right style="thin"><color auto="1"/></right><top style="thin"><color auto="1"/></top><bottom/><diagonal/></border>
<border><left style="thin"><color auto="1"/></left><right style="thin"><color auto="1"/></right><top/><bottom/><diagonal/></border>
<border><left style="thin"><color auto="1"/></left><right style="thin"><color auto="1"/></right><top/><bottom style="thin"><color auto="1"/></bottom><diagonal/></border>
</borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="10">
<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
<xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"><alignment vertical="center"/></xf>
<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>
<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="2" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="3" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="4" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
</cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>"""
}

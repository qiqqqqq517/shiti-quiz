package com.shiti.quiz.importer.parser

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipEntryLimitRegressionTest {
    @Test fun workbookAtEntryLimitKeepsBothSheets() {
        val result = TextImportDecoder.decodeDetailed(workbookWithParts(494), "two-sheets.xlsx")
        assertTrue(result is TextImportDecoder.DecodeResult.Success)
        val text = (result as TextImportDecoder.DecodeResult.Success).text
        assertTrue(text.contains("FIRST_SHEET_QUESTION"))
        assertTrue(text.contains("SECOND_SHEET_QUESTION"))
    }

    @Test fun workbookAboveEntryLimitFailsInsteadOfSilentlyDroppingSecondSheet() {
        val result = TextImportDecoder.decodeDetailed(workbookWithParts(495), "two-sheets.xlsx")
        assertTrue("超限文件不能成功返回部分题库", result is TextImportDecoder.DecodeResult.Failure)
    }
}

/** 完整 OPC 包结构；两个工作表之间插入有 workbook 关系的 customXml 部件。 */
internal fun workbookWithParts(customParts: Int): ByteArray {
    val relationships = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val contentTypes = """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
        <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
        <Default Extension="xml" ContentType="application/xml"/>
        <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
        <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
        <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
        </Types>"""
    val parts = linkedMapOf(
        "[Content_Types].xml" to contentTypes,
        "_rels/.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="office" Type="$relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        "xl/workbook.xml" to """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="$relationships"><sheets><sheet name="First" sheetId="1" r:id="first"/><sheet name="Second" sheetId="2" r:id="second"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to buildString {
            append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="first" Type="$relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="second" Type="$relationships/worksheet" Target="worksheets/sheet2.xml"/>""")
            repeat(customParts) { append("""<Relationship Id="custom$it" Type="$relationships/customXml" Target="../customXml/item$it.xml"/>""") }
            append("</Relationships>")
        },
        "xl/worksheets/sheet1.xml" to worksheet("FIRST_SHEET_QUESTION")
    )
    repeat(customParts) { parts["customXml/item$it.xml"] = "<custom/>" }
    parts["xl/worksheets/sheet2.xml"] = worksheet("SECOND_SHEET_QUESTION")
    return ByteArrayOutputStream().use { output ->
        ZipOutputStream(output).use { zip -> parts.forEach { (name, xml) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(xml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        } }
        output.toByteArray()
    }
}

private fun worksheet(question: String) = """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
    <row r="1"><c r="A1" t="inlineStr"><is><t>题干</t></is></c><c r="B1" t="inlineStr"><is><t>答案</t></is></c></row>
    <row r="2"><c r="A2" t="inlineStr"><is><t>$question</t></is></c><c r="B2" t="inlineStr"><is><t>参考答案</t></is></c></row>
    </sheetData></worksheet>"""

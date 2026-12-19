package com.stragent.data.review

import com.stragent.core.review.ReviewBlock
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReviewParserTest {

    private fun zipFile(suffix: String, entries: Map<String, String>): File {
        val file = File.createTempFile("str-agent-review-", suffix)
        file.deleteOnExit()
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    private fun docx(): File = zipFile(
        ".docx",
        mapOf(
            "word/document.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                  xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math"
                  xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">
                  <w:body>
                    <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>方案标题</w:t></w:r></w:p>
                    <w:p><w:r><w:t>正文 100 万元</w:t></w:r><w:r><w:rPr><w:vanish/></w:rPr><w:t>隐藏说明</w:t></w:r>
                      <w:hyperlink r:id="rId1"><w:r><w:t>参考链接</w:t></w:r></w:hyperlink>
                      <m:oMath><m:t>x=1</m:t></m:oMath></w:p>
                    <w:p><w:ins w:id="1" w:author="李四" w:date="2026-01-01"><w:r><w:t>新增文字</w:t></w:r></w:ins></w:p>
                    <w:p><w:r><w:t>图片</w:t></w:r><w:drawing><wp:docPr id="1" name="pic" descr="架构图"/></w:drawing></w:p>
                    <w:p><w:del w:id="2" w:author="李四" w:date="2026-01-01"><w:r><w:delText>删除文字</w:delText></w:r></w:del></w:p>
                    <w:tbl>
                      <w:tr><w:tc><w:tcPr><w:gridSpan w:val="2"/></w:tcPr><w:p><w:r><w:t>合并表头</w:t></w:r></w:p></w:tc></w:tr>
                      <w:tr><w:tc><w:p><w:r><w:t>A</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>1</w:t></w:r></w:p></w:tc></w:tr>
                      <w:tr><w:tc><w:tcPr><w:vMerge w:val="restart"/></w:tcPr><w:p><w:r><w:t>纵向</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>2</w:t></w:r></w:p></w:tc></w:tr>
                      <w:tr><w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p/></w:tc><w:tc><w:p><w:r><w:t>3</w:t></w:r></w:p></w:tc></w:tr>
                    </w:tbl>
                  </w:body>
                </w:document>""".trimIndent(),
            "word/_rels/document.xml.rels" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="hyperlink" Target="https://example.com" TargetMode="External"/>
                </Relationships>""".trimIndent(),
            "word/comments.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <w:comments xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                  xmlns:w15="http://schemas.microsoft.com/office/word/2012/wordml">
                  <w:comment w:id="0" w:author="张三" w:date="2026-01-02" w15:done="1"><w:p><w:r><w:t>请确认口径</w:t></w:r></w:p></w:comment>
                </w:comments>""".trimIndent(),
            "word/header1.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:p><w:r><w:t>页眉文字</w:t></w:r></w:p>
                </w:hdr>""".trimIndent(),
            "word/charts/chart1.xml" to chartXml(),
            "docProps/core.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                  xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <dc:title>方案标题</dc:title><dc:creator>李四</dc:creator>
                </cp:coreProperties>""".trimIndent(),
            "docProps/app.xml" to
                """<?xml version="1.0" encoding="UTF-8"?><Properties><Pages>3</Pages><Slides>0</Slides></Properties>""",
        ),
    )

    private fun pptx(): File = zipFile(
        ".pptx",
        mapOf(
            "ppt/presentation.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst>
                </p:presentation>""".trimIndent(),
            "ppt/_rels/presentation.xml.rels" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="slide" Target="slides/slide1.xml"/>
                </Relationships>""".trimIndent(),
            "ppt/slides/slide1.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                  xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                  xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart"
                  xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math" show="0">
                  <p:cSld><p:spTree>
                    <p:sp><p:txBody><a:p><a:r><a:t>季度复盘</a:t></a:r></a:p></p:txBody></p:sp>
                    <p:sp><p:txBody><a:p><a:r><a:t>公式</a:t></a:r><m:oMath><m:t>E=mc^2</m:t></m:oMath></a:p></p:txBody></p:sp>
                    <p:pic><p:nvPicPr><p:cNvPr id="4" name="pic" descr="架构图"/></p:nvPicPr></p:pic>
                    <p:graphicFrame><a:graphic><a:graphicData><a:tbl>
                      <a:tr><a:tc><a:txBody><a:p><a:r><a:t>区域</a:t></a:r></a:p></a:txBody></a:tc><a:tc><a:txBody><a:p><a:r><a:t>销售额</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
                      <a:tr><a:tc><a:txBody><a:p><a:r><a:t>华东</a:t></a:r></a:p></a:txBody></a:tc><a:tc><a:txBody><a:p><a:r><a:t>100</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
                    </a:tbl></a:graphicData></a:graphic></p:graphicFrame>
                    <p:graphicFrame><a:graphic><a:graphicData><c:chart r:id="rId2"/></a:graphicData></a:graphic></p:graphicFrame>
                  </p:spTree></p:cSld>
                </p:sld>""".trimIndent(),
            "ppt/slides/_rels/slide1.xml.rels" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId2" Type="chart" Target="../charts/chart1.xml"/>
                  <Relationship Id="rId3" Type="notesSlide" Target="../notesSlides/notesSlide1.xml"/>
                </Relationships>""".trimIndent(),
            "ppt/charts/chart1.xml" to chartXml(),
            "ppt/notesSlides/notesSlide1.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                  xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <a:t>备注内容</a:t>
                </p:notes>""".trimIndent(),
            "ppt/commentAuthors.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:cmAuthorLst xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                  <p:cmAuthor id="0" name="王五"/>
                </p:cmAuthorLst>""".trimIndent(),
            "ppt/comments/comment1.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:cmLst xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                  <p:cm authorId="0" dt="2026-01-03"><p:text>这里要补来源</p:text></p:cm>
                </p:cmLst>""".trimIndent(),
            "docProps/core.xml" to
                """<?xml version="1.0" encoding="UTF-8"?>
                <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                  xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <dc:title>季度复盘</dc:title><dc:creator>王五</dc:creator>
                </cp:coreProperties>""".trimIndent(),
            "docProps/app.xml" to
                """<?xml version="1.0" encoding="UTF-8"?><Properties><Slides>1</Slides></Properties>""",
        ),
    )

    private fun chartXml(): String =
        """<?xml version="1.0" encoding="UTF-8"?>
        <c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart"
          xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
          <c:chart>
            <c:title><c:tx><c:rich><a:p><a:r><a:t>销售图</a:t></a:r></a:p></c:rich></c:tx></c:title>
            <c:plotArea><c:barChart><c:ser>
              <c:tx><c:strRef><c:strCache><c:pt idx="0"><c:v>华东</c:v></c:pt></c:strCache></c:strRef></c:tx>
              <c:cat><c:strRef><c:strCache><c:pt idx="0"><c:v>1月</c:v></c:pt></c:strCache></c:strRef></c:cat>
              <c:val><c:numRef><c:numCache><c:pt idx="0"><c:v>100</c:v></c:pt></c:numCache></c:numRef></c:val>
            </c:ser></c:barChart></c:plotArea>
          </c:chart>
        </c:chartSpace>""".trimIndent()

    @Test
    fun `docx 解析出标题段落表格合并隐藏文字修订批注链接公式与图表`() {
        val doc = parseDocxReview(docx())
        assertEquals("方案标题", doc.title)
        assertTrue(doc.headings.any { it.text == "方案标题" })
        assertTrue(doc.tables.isNotEmpty())
        assertTrue(doc.tables.first().merges.size >= 2)
        assertTrue(doc.hidden.any { it.kind == "text" })
        assertTrue(doc.revisions.any { it.kind == "ins" })
        assertTrue(doc.comments.any { it.text.contains("请确认口径") && it.resolved })
        assertTrue(doc.images.any { it.altText == "架构图" })
        assertTrue(doc.revisions.any { it.kind == "del" && it.text.contains("删除文字") })
        assertTrue(doc.tables.first().merges.any { it.rowSpan >= 2 })
        assertTrue(doc.links.any { it.url == "https://example.com" })
        assertTrue(doc.formulas.any { it.data.expression == "x=1" })
        assertTrue(doc.charts.any { it.data.title == "销售图" })
        assertTrue(doc.warnings.isNotEmpty())
    }

    @Test
    fun `pptx 解析出隐藏幻灯片表格图表备注与批注`() {
        val doc = parsePptxReview(pptx())
        assertEquals(1, doc.slideCount)
        assertTrue(doc.hidden.any { it.kind == "slide" })
        assertTrue(doc.tables.any { it.rows.size == 2 })
        assertTrue(doc.charts.any { it.data.title == "销售图" })
        assertTrue(doc.paragraphs.any { it.text == "备注内容" })
        assertTrue(doc.comments.any { it.text.contains("补来源") })
        assertTrue(doc.paragraphs.any { it.text == "季度复盘" })
        assertTrue(doc.images.any { it.altText == "架构图" })
        assertTrue(doc.formulas.any { it.data.expression == "E=mc^2" })
    }

    @Test
    fun `xlsx 解析出公式合并隐藏行与批注`() {
        val file = zipFile(
            ".xlsx",
            mapOf(
                "xl/workbook.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets>
                    </workbook>""".trimIndent(),
                "xl/_rels/workbook.xml.rels" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/>
                    </Relationships>""".trimIndent(),
                "xl/worksheets/sheet1.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1"><c r="A1" t="inlineStr"><is><t>项目</t></is></c><c r="B1" t="inlineStr"><is><t>金额</t></is></c></row>
                        <row r="2" hidden="1"><c r="A2" t="inlineStr"><is><t>A</t></is></c><c r="B2"><v>10</v></c></row>
                        <row r="3"><c r="A3" t="inlineStr"><is><t>合计</t></is></c><c r="B3"><f>SUM(B2:B2)</f><v>10</v></c></row>
                      </sheetData>
                      <mergeCells count="1"><mergeCell ref="A4:B4"/></mergeCells>
                    </worksheet>""".trimIndent(),
                "xl/worksheets/_rels/sheet1.xml.rels" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="comments" Target="../comments1.xml"/>
                    </Relationships>""".trimIndent(),
                "xl/comments1.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <comments xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <authors><author>张三</author></authors>
                      <commentList><comment ref="B2" authorId="0"><text><t>核对</t></text></comment></commentList>
                    </comments>""".trimIndent(),
            ),
        )
        val doc = parseXlsxReview(file)
        assertEquals(1, doc.sheetCount)
        assertTrue(doc.formulas.any { it.data.expression.contains("SUM") })
        assertTrue(doc.tables.first().hiddenRows.contains(1))
        assertTrue(doc.tables.first().merges.any { it.rowStart == 3 && it.colStart == 0 })
        assertTrue(doc.comments.any { it.text == "核对" })
    }

    @Test
    fun `xlsx 共享字符串隐藏表列定义名称孤立批注与图表`() {
        val file = zipFile(
            ".xlsx",
            mapOf(
                "xl/sharedStrings.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>项目</t></si><si><t>金额</t></si><si><t>A</t></si>
                    </sst>""".trimIndent(),
                "xl/workbook.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="隐藏表" sheetId="1" state="hidden" r:id="rId1"/></sheets>
                      <definedNames><definedName name="Total">隐藏表!B2</definedName></definedNames>
                    </workbook>""".trimIndent(),
                "xl/_rels/workbook.xml.rels" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/>
                    </Relationships>""".trimIndent(),
                "xl/worksheets/sheet1.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <cols><col min="1" max="1" hidden="1"/></cols>
                      <sheetData>
                        <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
                        <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>10</v></c></row>
                        <row r="3"><c r="A3" t="s"><v>2</v></c><c r="B3"><f>SUM(B2:B2)</f><v>10</v></c></row>
                      </sheetData>
                      <mergeCells count="1"><mergeCell ref="A4:B4"/></mergeCells>
                    </worksheet>""".trimIndent(),
                "xl/comments1.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <comments xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <authors><author>李四</author></authors>
                      <commentList><comment ref="A1" authorId="0"><text><t>孤立批注</t></text></comment></commentList>
                    </comments>""".trimIndent(),
                "xl/worksheets/_rels/sheet1.xml.rels" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdD" Type="drawing" Target="../drawings/drawing1.xml"/>
                    </Relationships>""".trimIndent(),
                "xl/drawings/_rels/drawing1.xml.rels" to
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdC" Type="chart" Target="../charts/chart1.xml"/>
                    </Relationships>""".trimIndent(),
                "xl/charts/chart1.xml" to chartXml(),
            ),
        )
        val doc = parseXlsxReview(file)
        assertEquals(1, doc.sheetCount)
        assertTrue(doc.hidden.any { it.kind == "sheet" })
        assertTrue(doc.tables.first().hiddenColumns.contains(0))
        assertTrue(doc.formulas.any { it.data.expression.contains("SUM") })
        assertTrue(doc.comments.any { it.text == "孤立批注" })
        assertTrue(doc.charts.any { it.data.title == "销售图" })
        assertEquals("隐藏表", doc.charts.first().locator.sheet)
        assertTrue(doc.metadata.keys.any { it.contains("Total") })
        assertTrue(doc.warnings.any { it.contains("批注未找到工作表归属") })
    }
}

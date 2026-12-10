package org.fossify.filemanager

import org.fossify.filemanager.helpers.DocxText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream

class DocxTextTest {
    private fun parse(xml: String): String {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), null)
        return DocxText.read(parser)
    }

    @Test
    fun readsParagraphsAsLines() {
        val xml = """
            <w:document xmlns:w="x"><w:body>
              <w:p><w:r><w:t>عقد إيجار</w:t></w:r></w:p>
              <w:p><w:r><w:t>الطرف الأول</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        assertEquals("عقد إيجار\nالطرف الأول", parse(xml))
    }

    @Test
    fun splitsRunsInsideTheSameParagraph() {
        val xml = """<w:document><w:body><w:p><w:r><w:t>Hello </w:t></w:r><w:r><w:t>world</w:t></w:r></w:p></w:body></w:document>"""
        assertEquals("Hello world", parse(xml))
    }

    @Test
    fun turnsBreaksAndTabsIntoWhitespace() {
        val xml = """<w:document><w:body><w:p><w:r><w:t>a</w:t><w:tab/><w:t>b</w:t><w:br/><w:t>c</w:t></w:r></w:p></w:body></w:document>"""
        assertEquals("a\tb\nc", parse(xml))
    }

    @Test
    fun ignoresTextOutsideTheDocumentTextNodes() {
        val xml = """<w:document><w:body><w:pPr><w:jc w:val="both"/></w:pPr><w:p><w:r><w:t>only this</w:t></w:r></w:p></w:body></w:document>"""
        assertEquals("only this", parse(xml))
    }

    @Test
    fun collapsesRunawayBlankLines() {
        val xml = """<w:document><w:body><w:p><w:r><w:t>a</w:t></w:r></w:p><w:p/><w:p/><w:p/><w:p><w:r><w:t>b</w:t></w:r></w:p></w:body></w:document>"""
        val text = parse(xml)
        assertTrue(text, !text.contains("\n\n\n"))
    }
}

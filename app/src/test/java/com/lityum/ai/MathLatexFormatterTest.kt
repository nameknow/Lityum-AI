package com.lityum.ai.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathLatexFormatterTest {

    @Test
    fun formatsQuadraticFormulaAndSymbolsCleanly() {
        val formatted = formatInlineLatex("""x_{1,2} = \frac{-b \pm \sqrt{\Delta}}{2a}""").text
        assertTrue(formatted.contains("x1,2"))
        assertTrue(formatted.contains("±"))
        assertTrue(formatted.contains("√Δ"))
        assertTrue(formatted.contains("/"))
        assertFalse(formatted.contains("\\frac"))
        assertFalse(formatted.contains("\\Delta"))
    }

    @Test
    fun formatsBoldDotAndSuperscript() {
        val formatted = formatInlineLatex("""\Delta = (-6)^2 - 4 \cdot (3) \cdot (15) = \mathbf{-144}""").text
        assertTrue(formatted.contains("Δ"))
        assertTrue(formatted.contains("·"))
        assertTrue(formatted.contains("-144"))
        assertFalse(formatted.contains("\\mathbf"))
        assertFalse(formatted.contains("\\cdot"))
    }

    @Test
    fun inlineMathEndSkipsCurrencyAndMatchesMultilineFormulas() {
        val currency = "Fiyat \$10 ile \$25 arasında değişiyor."
        assertEquals(-1, findInlineMathEnd(currency, currency.indexOf('$')))

        val formula = "Kök: \$a = 3\$ ve \$\\Delta < 0\$ olur."
        val firstStart = formula.indexOf('$')
        val firstEnd = findInlineMathEnd(formula, firstStart)
        assertEquals("a = 3", formula.substring(firstStart + 1, firstEnd))

        val wrapped = "(Bu noktada \$g(2.09455148) \\approx -1.72 \\times\n10^{-8}\$ olup sıfıra yakındır)."
        val wStart = wrapped.indexOf('$')
        val wEnd = findInlineMathEnd(wrapped, wStart)
        assertTrue(wEnd > wStart)
        val rendered = formatInlineLatex(wrapped.substring(wStart + 1, wEnd)).text
        assertTrue(rendered.contains("×"))
        assertTrue(rendered.contains("≈"))
        assertFalse(rendered.contains("\\times"))
    }

    @Test
    fun parsesBlockAndInlineMathInMarkdown() {
        val md = """
            Diskriminant: $\Delta = b^2 - 4ac$

            $$
            x_{1,2} = \frac{-b \pm \sqrt{\Delta}}{2a}
            $$

            \[ a^2 + b^2 = c^2 \]
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is MdBlock.Paragraph)
        assertTrue(blocks[1] is MdBlock.MathBlock)
        assertTrue(blocks[2] is MdBlock.MathBlock)
        assertEquals("""x_{1,2} = \frac{-b \pm \sqrt{\Delta}}{2a}""", (blocks[1] as MdBlock.MathBlock).latex)
        assertEquals("a^2 + b^2 = c^2", (blocks[2] as MdBlock.MathBlock).latex)
    }

    @Test
    fun splitsBlockFractionsIntoTokens() {
        val tokens = splitMathTokensForBlock("""x = \frac{-b \pm \sqrt{\Delta}}{2a}""")
        assertEquals(2, tokens.size)
        assertTrue(tokens[0] is MathToken.Plain)
        val frac = tokens[1] as MathToken.Fraction
        assertEquals("""-b \pm \sqrt{\Delta}""", frac.numerator)
        assertEquals("2a", frac.denominator)
    }
}

package app.stickerhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SearchNormalizerTest {

    @Test
    fun normalizesFullWidthAndCase() {
        assertEquals(SearchNormalizer.normalize("？"), SearchNormalizer.normalize("?"))
        assertEquals("hello world", SearchNormalizer.normalize("  ＨＥＬＬＯ　　World  "))
    }

    @Test
    fun convertsKatakanaToHiraganaAndPreservesDakuten() {
        assertEquals(SearchNormalizer.normalize("ガッコウ"), SearchNormalizer.normalize("がっこう"))
        assertNotEquals(SearchNormalizer.normalize("が"), SearchNormalizer.normalize("か"))
        assertNotEquals(SearchNormalizer.normalize("ぱ"), SearchNormalizer.normalize("は"))
    }

    @Test
    fun escapesSqlLikeWildcards() {
        assertEquals("a\\%b\\_c\\\\d", SearchNormalizer.escapeLike("a%b_c\\d"))
    }

    @Test
    fun tokenizesMultipleWords() {
        assertEquals(listOf("貓咪", "開心"), SearchNormalizer.tokenize("  貓咪   開心 "))
    }
}

package app.stickerhub.domain

/**
 * Case-insensitive natural sort comparator: numeric chunks are compared by numeric value
 * (so "2" < "10" and "img_02.png" < "img_10.png") without overflowing Long.
 */
object NaturalSort : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val lenA = a.length
        val lenB = b.length

        while (ia < lenA && ib < lenB) {
            val ca = a[ia]
            val cb = b[ib]

            if (ca.isAsciiDigit() && cb.isAsciiDigit()) {
                val startA = ia
                while (ia < lenA && a[ia].isAsciiDigit()) ia++
                val startB = ib
                while (ib < lenB && b[ib].isAsciiDigit()) ib++

                val cmp = compareNumberChunks(a, startA, ia, b, startB, ib)
                if (cmp != 0) return cmp
            } else {
                val la = ca.lowercaseChar()
                val lb = cb.lowercaseChar()
                if (la != lb) return la.compareTo(lb)
                ia++
                ib++
            }
        }

        if (ia < lenA) return 1
        if (ib < lenB) return -1
        return a.compareTo(b)
    }

    private fun compareNumberChunks(
        a: String, startA: Int, endA: Int,
        b: String, startB: Int, endB: Int
    ): Int {
        var nzA = startA
        while (nzA < endA && a[nzA] == '0') nzA++
        var nzB = startB
        while (nzB < endB && b[nzB] == '0') nzB++

        val sigLenA = endA - nzA
        val sigLenB = endB - nzB
        if (sigLenA != sigLenB) return sigLenA.compareTo(sigLenB)

        for (i in 0 until sigLenA) {
            val da = a[nzA + i]
            val db = b[nzB + i]
            if (da != db) return da.compareTo(db)
        }

        // Same numeric value: shorter leading-zero run sorts first ("2" before "02")
        val totalLenA = endA - startA
        val totalLenB = endB - startB
        return totalLenA.compareTo(totalLenB)
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}

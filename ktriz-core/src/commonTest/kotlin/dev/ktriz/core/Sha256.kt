package dev.ktriz.core

/** SHA-256 (FIPS 180-4) in plain Kotlin, for the tests only: main code uses no own cryptography. */
internal fun sha256Hex(data: ByteArray): String {
    val padded = ByteArray((data.size + 8) / 64 * 64 + 64)
    data.copyInto(padded)
    padded[data.size] = 0x80.toByte()
    val bits = data.size.toLong() * 8
    for (i in 0 until 8) padded[padded.size - 1 - i] = (bits ushr (8 * i)).toByte()

    val hash = INITIAL.copyOf()
    val w = IntArray(64)
    for (block in padded.indices step 64) {
        for (t in 0 until 16) {
            var word = 0
            for (i in 0 until 4) word = (word shl 8) or (padded[block + 4 * t + i].toInt() and 0xFF)
            w[t] = word
        }
        for (t in 16 until 64) {
            val s0 = w[t - 15].rotateRight(7) xor w[t - 15].rotateRight(18) xor (w[t - 15] ushr 3)
            val s1 = w[t - 2].rotateRight(17) xor w[t - 2].rotateRight(19) xor (w[t - 2] ushr 10)
            w[t] = w[t - 16] + s0 + w[t - 7] + s1
        }
        val v = hash.copyOf()
        for (t in 0 until 64) {
            val s1 = v[4].rotateRight(6) xor v[4].rotateRight(11) xor v[4].rotateRight(25)
            val choice = (v[4] and v[5]) xor (v[4].inv() and v[6])
            val first = v[7] + s1 + choice + K[t] + w[t]
            val s0 = v[0].rotateRight(2) xor v[0].rotateRight(13) xor v[0].rotateRight(22)
            val majority = (v[0] and v[1]) xor (v[0] and v[2]) xor (v[1] and v[2])
            for (i in 7 downTo 1) v[i] = v[i - 1]
            v[4] += first
            v[0] = first + s0 + majority
        }
        for (i in 0 until 8) hash[i] += v[i]
    }
    return hash.joinToString("") { it.toUInt().toString(16).padStart(8, '0') }
}

@OptIn(ExperimentalUnsignedTypes::class)
private val INITIAL =
    uintArrayOf(0x6a09e667u, 0xbb67ae85u, 0x3c6ef372u, 0xa54ff53au, 0x510e527fu, 0x9b05688cu, 0x1f83d9abu, 0x5be0cd19u)
        .toIntArray()

@OptIn(ExperimentalUnsignedTypes::class)
private val K =
    uintArrayOf(
        0x428a2f98u,
        0x71374491u,
        0xb5c0fbcfu,
        0xe9b5dba5u,
        0x3956c25bu,
        0x59f111f1u,
        0x923f82a4u,
        0xab1c5ed5u,
        0xd807aa98u,
        0x12835b01u,
        0x243185beu,
        0x550c7dc3u,
        0x72be5d74u,
        0x80deb1feu,
        0x9bdc06a7u,
        0xc19bf174u,
        0xe49b69c1u,
        0xefbe4786u,
        0x0fc19dc6u,
        0x240ca1ccu,
        0x2de92c6fu,
        0x4a7484aau,
        0x5cb0a9dcu,
        0x76f988dau,
        0x983e5152u,
        0xa831c66du,
        0xb00327c8u,
        0xbf597fc7u,
        0xc6e00bf3u,
        0xd5a79147u,
        0x06ca6351u,
        0x14292967u,
        0x27b70a85u,
        0x2e1b2138u,
        0x4d2c6dfcu,
        0x53380d13u,
        0x650a7354u,
        0x766a0abbu,
        0x81c2c92eu,
        0x92722c85u,
        0xa2bfe8a1u,
        0xa81a664bu,
        0xc24b8b70u,
        0xc76c51a3u,
        0xd192e819u,
        0xd6990624u,
        0xf40e3585u,
        0x106aa070u,
        0x19a4c116u,
        0x1e376c08u,
        0x2748774cu,
        0x34b0bcb5u,
        0x391c0cb3u,
        0x4ed8aa4au,
        0x5b9cca4fu,
        0x682e6ff3u,
        0x748f82eeu,
        0x78a5636fu,
        0x84c87814u,
        0x8cc70208u,
        0x90befffau,
        0xa4506cebu,
        0xbef9a3f7u,
        0xc67178f2u,
    ).toIntArray()

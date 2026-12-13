package com.example.vault

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Pure-Kotlin RFC 9106 Argon2id Key Derivation Function (with BLAKE2b-512).
 * Zero native dependencies; runs deterministically on Android 8+ and JVM unit tests.
 */
object Argon2id {

  private const val BLOCK_SIZE_BYTES = 1024
  private const val QWORDS_IN_BLOCK = 128
  private const val ARGON2_VERSION = 0x13
  private const val TYPE_ARGON2ID = 2

  fun deriveKey(
    password: CharArray,
    salt: ByteArray,
    memoryCostKiB: Int = 16 * 1024, // 16 MiB balanced for 4 GB RAM phones (<150ms)
    iterations: Int = 2,
    parallelism: Int = 1,
    outputLengthBytes: Int = 32,
  ): ByteArray {
    val passBytes = password.concatToString().toByteArray(Charsets.UTF_8)
    try {
      return hash(
        password = passBytes,
        salt = salt,
        memoryCostKiB = memoryCostKiB,
        iterations = iterations,
        parallelism = parallelism,
        outputLengthBytes = outputLengthBytes,
      )
    } finally {
      passBytes.fill(0)
    }
  }

  fun hash(
    password: ByteArray,
    salt: ByteArray,
    memoryCostKiB: Int,
    iterations: Int,
    parallelism: Int,
    outputLengthBytes: Int,
  ): ByteArray {
    val lanes = parallelism.coerceAtLeast(1)
    val minBlocks = 8 * lanes
    val mPrime = (memoryCostKiB.coerceAtLeast(minBlocks) / (4 * lanes)) * (4 * lanes)
    val segmentLength = mPrime / (4 * lanes)
    val laneLength = segmentLength * 4

    val h0 =
      initialHash(
        lanes = lanes,
        tagLen = outputLengthBytes,
        memoryKiB = mPrime,
        iterations = iterations,
        password = password,
        salt = salt,
      )

    // Flat LongArray storage avoids 16k tiny object allocations on 4 GB devices
    val memory = LongArray(mPrime * QWORDS_IN_BLOCK)

    for (lane in 0 until lanes) {
      val base = lane * laneLength
      fillFirstBlock(h0, 0, lane, memory, base * QWORDS_IN_BLOCK)
      fillFirstBlock(h0, 1, lane, memory, (base + 1) * QWORDS_IN_BLOCK)
    }

    val tmp = LongArray(QWORDS_IN_BLOCK)
    val addrBlock = LongArray(QWORDS_IN_BLOCK)
    val zeroBlock = LongArray(QWORDS_IN_BLOCK)
    val inputBlock = LongArray(QWORDS_IN_BLOCK)

    for (pass in 0 until iterations) {
      for (slice in 0 until 4) {
        for (lane in 0 until lanes) {
          val dataIndependent = (pass == 0 && slice < 2)
          var addrCounter = 0L
          val startIndex = if (pass == 0 && slice == 0) 2 else 0
          val laneBase = lane * laneLength

          if (dataIndependent) {
            inputBlock.fill(0L)
            inputBlock[0] = pass.toLong()
            inputBlock[1] = lane.toLong()
            inputBlock[2] = slice.toLong()
            inputBlock[3] = mPrime.toLong()
            inputBlock[4] = iterations.toLong()
            inputBlock[5] = TYPE_ARGON2ID.toLong()
          }

          for (idxInSlice in startIndex until segmentLength) {
            val currOffset = slice * segmentLength + idxInSlice
            val currAbs = (laneBase + currOffset) * QWORDS_IN_BLOCK
            val prevOffset = if (currOffset == 0) laneLength - 1 else currOffset - 1
            val prevAbs = (laneBase + prevOffset) * QWORDS_IN_BLOCK

            val pseudoRand: Long =
              if (dataIndependent) {
                val modIdx = idxInSlice % QWORDS_IN_BLOCK
                if (modIdx == 0 || idxInSlice == startIndex) {
                  if (idxInSlice == startIndex && modIdx != 0) {
                    // Generate initial address block if starting at index 2
                    addrCounter = 1L
                    inputBlock[6] = addrCounter
                    compressBlocks(zeroBlock, 0, inputBlock, 0, addrBlock, 0)
                    compressBlocks(zeroBlock, 0, addrBlock, 0, addrBlock, 0)
                  } else {
                    addrCounter++
                    inputBlock[6] = addrCounter
                    compressBlocks(zeroBlock, 0, inputBlock, 0, addrBlock, 0)
                    compressBlocks(zeroBlock, 0, addrBlock, 0, addrBlock, 0)
                  }
                }
                addrBlock[modIdx]
              } else {
                memory[prevAbs]
              }

            val j1 = (pseudoRand and 0xFFFFFFFFL)
            val j2 = ((pseudoRand ushr 32) and 0xFFFFFFFFL)
            val refLane = if (pass == 0 && slice == 0) lane else (j2 % lanes).toInt()

            val sameLane = refLane == lane
            val refAreaSize: Long =
              if (pass == 0) {
                if (slice == 0) idxInSlice.toLong() - 1L
                else if (sameLane) (slice * segmentLength + idxInSlice - 1).toLong()
                else (slice * segmentLength - if (idxInSlice == 0) 1 else 0).toLong()
              } else {
                if (sameLane) (laneLength - segmentLength + idxInSlice - 1).toLong()
                else (laneLength - segmentLength - if (idxInSlice == 0) 1 else 0).toLong()
              }

            var relPos = (j1 * j1) ushr 32
            relPos = refAreaSize - 1L - ((refAreaSize * relPos) ushr 32)
            val startPos =
              if (pass != 0 && slice != 3) (slice + 1) * segmentLength else 0
            val refOffset = ((startPos + relPos) % laneLength).toInt()
            val refAbs = (refLane * laneLength + refOffset) * QWORDS_IN_BLOCK

            compressBlocks(memory, prevAbs, memory, refAbs, tmp, 0)
            if (pass == 0) {
              System.arraycopy(tmp, 0, memory, currAbs, QWORDS_IN_BLOCK)
            } else {
              for (k in 0 until QWORDS_IN_BLOCK) {
                memory[currAbs + k] = memory[currAbs + k] xor tmp[k]
              }
            }
          }
        }
      }
    }

    val finalBlock = LongArray(QWORDS_IN_BLOCK)
    val lastBase = (laneLength - 1) * QWORDS_IN_BLOCK
    System.arraycopy(memory, lastBase, finalBlock, 0, QWORDS_IN_BLOCK)
    for (lane in 1 until lanes) {
      val laneLast = (lane * laneLength + laneLength - 1) * QWORDS_IN_BLOCK
      for (k in 0 until QWORDS_IN_BLOCK) {
        finalBlock[k] = finalBlock[k] xor memory[laneLast + k]
      }
    }

    val finalBytes = ByteArray(BLOCK_SIZE_BYTES)
    val bb = ByteBuffer.wrap(finalBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (q in finalBlock) bb.putLong(q)

    return variableLengthHash(finalBytes, outputLengthBytes)
  }

  private fun initialHash(
    lanes: Int,
    tagLen: Int,
    memoryKiB: Int,
    iterations: Int,
    password: ByteArray,
    salt: ByteArray,
  ): ByteArray {
    val buf = ByteBuffer.allocate(40 + password.size + salt.size).order(ByteOrder.LITTLE_ENDIAN)
    buf.putInt(lanes)
    buf.putInt(tagLen)
    buf.putInt(memoryKiB)
    buf.putInt(iterations)
    buf.putInt(ARGON2_VERSION)
    buf.putInt(TYPE_ARGON2ID)
    buf.putInt(password.size)
    buf.put(password)
    buf.putInt(salt.size)
    buf.put(salt)
    buf.putInt(0) // secret length
    buf.putInt(0) // associated data length
    return Blake2b.digest64(buf.array())
  }

  private fun fillFirstBlock(
    h0: ByteArray,
    blockIndex: Int,
    lane: Int,
    memory: LongArray,
    destOffset: Int,
  ) {
    val input = ByteArray(h0.size + 8)
    System.arraycopy(h0, 0, input, 0, h0.size)
    ByteBuffer.wrap(input, h0.size, 8).order(ByteOrder.LITTLE_ENDIAN).apply {
      putInt(blockIndex)
      putInt(lane)
    }
    val blockBytes = variableLengthHash(input, BLOCK_SIZE_BYTES)
    val bb = ByteBuffer.wrap(blockBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until QWORDS_IN_BLOCK) {
      memory[destOffset + i] = bb.getLong()
    }
  }

  private fun variableLengthHash(input: ByteArray, outLen: Int): ByteArray {
    val lenPrefix = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(outLen).array()
    if (outLen <= 64) {
      return Blake2b.digest(lenPrefix + input, outLen)
    }
    val out = ByteArray(outLen)
    var vi = Blake2b.digest64(lenPrefix + input)
    System.arraycopy(vi, 0, out, 0, 32)
    var offset = 32
    while (outLen - offset > 64) {
      vi = Blake2b.digest64(vi)
      System.arraycopy(vi, 0, out, offset, 32)
      offset += 32
    }
    val rem = outLen - offset
    val last = Blake2b.digest(vi, rem)
    System.arraycopy(last, 0, out, offset, rem)
    return out
  }

  private fun compressBlocks(
    x: LongArray,
    xOff: Int,
    y: LongArray,
    yOff: Int,
    out: LongArray,
    outOff: Int,
  ) {
    val r = LongArray(QWORDS_IN_BLOCK)
    val z = LongArray(QWORDS_IN_BLOCK)
    for (i in 0 until QWORDS_IN_BLOCK) {
      val v = x[xOff + i] xor y[yOff + i]
      r[i] = v
      z[i] = v
    }

    // Apply Blake2b round function P across 8 rows of 16 qwords
    for (row in 0 until 8) {
      val b = row * 16
      blake2Round(
        z, b, b + 1, b + 2, b + 3, b + 4, b + 5, b + 6, b + 7,
        b + 8, b + 9, b + 10, b + 11, b + 12, b + 13, b + 14, b + 15,
      )
    }
    // Apply P across 8 columns of 2x8 qwords
    for (col in 0 until 8) {
      val c = col * 2
      blake2Round(
        z, c, c + 1, c + 16, c + 17, c + 32, c + 33, c + 48, c + 49,
        c + 64, c + 65, c + 80, c + 81, c + 96, c + 97, c + 112, c + 113,
      )
    }

    for (i in 0 until QWORDS_IN_BLOCK) {
      out[outOff + i] = z[i] xor r[i]
    }
  }

  private fun blake2Round(
    v: LongArray,
    i0: Int, i1: Int, i2: Int, i3: Int, i4: Int, i5: Int, i6: Int, i7: Int,
    i8: Int, i9: Int, i10: Int, i11: Int, i12: Int, i13: Int, i14: Int, i15: Int,
  ) {
    gb(v, i0, i4, i8, i12)
    gb(v, i1, i5, i9, i13)
    gb(v, i2, i6, i10, i14)
    gb(v, i3, i7, i11, i15)
    gb(v, i0, i5, i10, i15)
    gb(v, i1, i6, i11, i12)
    gb(v, i2, i7, i8, i13)
    gb(v, i3, i4, i9, i14)
  }

  private fun gb(v: LongArray, a: Int, b: Int, c: Int, d: Int) {
    v[a] = fBlaMka(v[a], v[b])
    v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 32)
    v[c] = fBlaMka(v[c], v[d])
    v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 24)
    v[a] = fBlaMka(v[a], v[b])
    v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 16)
    v[c] = fBlaMka(v[c], v[d])
    v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 63)
  }

  private fun fBlaMka(x: Long, y: Long): Long {
    val xLow = x and 0xFFFFFFFFL
    val yLow = y and 0xFFFFFFFFL
    return x + y + 2L * (xLow * yLow)
  }
}

internal object Blake2b {
  private val IV =
    longArrayOf(
      0x6a09e667f3bcc908L, -0x4498517a7b3558c5L, 0x3c6ef372fe94f82bL, -0x5ab00ac5a0e2c90fL,
      0x510e527fade682d1L, -0x64fa9773d4c193e1L, 0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L,
    )

  private val SIGMA =
    arrayOf(
      intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
      intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
      intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
      intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
      intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
      intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
      intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
      intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
      intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
      intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0),
      intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
      intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
    )

  fun digest64(input: ByteArray): ByteArray = digest(input, 64)

  fun digest(input: ByteArray, outLen: Int): ByteArray {
    val h = IV.copyOf()
    h[0] = h[0] xor (0x01010000L or outLen.toLong())

    var bytesCompressed = 0L
    var offset = 0
    val block = ByteArray(128)

    while (offset + 128 < input.size) {
      System.arraycopy(input, offset, block, 0, 128)
      bytesCompressed += 128L
      compress(h, block, bytesCompressed, isLast = false)
      offset += 128
    }

    val remaining = input.size - offset
    block.fill(0)
    if (remaining > 0) {
      System.arraycopy(input, offset, block, 0, remaining)
    }
    bytesCompressed += remaining.toLong()
    compress(h, block, bytesCompressed, isLast = true)

    val out = ByteArray(64)
    val bb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
    for (word in h) bb.putLong(word)
    return out.copyOf(outLen)
  }

  private fun compress(h: LongArray, block: ByteArray, t: Long, isLast: Boolean) {
    val m = LongArray(16)
    val bb = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until 16) m[i] = bb.getLong()

    val v = LongArray(16)
    System.arraycopy(h, 0, v, 0, 8)
    System.arraycopy(IV, 0, v, 8, 8)
    v[12] = v[12] xor t
    if (isLast) v[14] = v[14] xor -1L

    for (r in 0 until 12) {
      val s = SIGMA[r]
      g(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
      g(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
      g(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
      g(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
      g(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
      g(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
      g(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
      g(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
    }

    for (i in 0 until 8) {
      h[i] = h[i] xor v[i] xor v[i + 8]
    }
  }

  private fun g(v: LongArray, a: Int, b: Int, c: Int, d: Int, x: Long, y: Long) {
    v[a] = v[a] + v[b] + x
    v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 32)
    v[c] = v[c] + v[d]
    v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 24)
    v[a] = v[a] + v[b] + y
    v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 16)
    v[c] = v[c] + v[d]
    v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 63)
  }
}

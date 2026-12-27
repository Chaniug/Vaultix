package io.vaultix.data.repository

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KdbxRoomPayloadTest {

    @Test
    fun `无加速器与带加速器两种载荷都能往返`() {
        val composite = ByteArray(32) { (it + 1).toByte() }
        val noAcc = KdbxRoomPayload.encode(composite)
        assertTrue(KdbxRoomPayload.isKeyMaterialPayload(noAcc))
        val decodedNo = KdbxRoomPayload.decode(noAcc) as KdbxRoomPayload.Decode.Ok
        assertArrayEquals(composite, decodedNo.compositeKey)
        assertNull(decodedNo.transformedKey)
        assertNull(decodedNo.kdfDigest)

        val key = ByteArray(32) { 0x44 }
        val digest = ByteArray(32) { 0x55 }
        val withAcc = KdbxRoomPayload.encode(composite, key, digest)
        val decodedWith = KdbxRoomPayload.decode(withAcc) as KdbxRoomPayload.Decode.Ok
        assertArrayEquals(composite, decodedWith.compositeKey)
        assertArrayEquals(key, decodedWith.transformedKey)
        assertArrayEquals(digest, decodedWith.kdfDigest)
        assertFalse(KdbxRoomPayload.isKeyMaterialPayload(KdbxUnlockPayload.encode("pw", null)))
    }

    @Test
    fun `坏载荷一律Malformed不抛异常`() {
        val composite = ByteArray(32) { 0x33 }
        val full = KdbxRoomPayload.encode(composite)
        val badMagic = full.copyOf().apply { this[0] = 0 }
        val badDigestLen = ByteBuffer.wrap(full.copyOf()).apply { putInt(36, 16) }.array()
        val withAcc = KdbxRoomPayload.encode(composite, ByteArray(32), ByteArray(32))
        val mismatchedKey = ByteBuffer.wrap(withAcc).apply { putInt(72, 16) }.array()
        val trailingGarbage = full + byteArrayOf(1)
        val truncated = full.copyOfRange(0, full.size - 2)

        assertTrue(KdbxRoomPayload.decode(ByteArray(0)) is KdbxRoomPayload.Decode.Malformed)
        assertTrue(KdbxRoomPayload.decode(badMagic) is KdbxRoomPayload.Decode.Malformed)
        assertTrue(KdbxRoomPayload.decode(badDigestLen) is KdbxRoomPayload.Decode.Malformed)
        assertTrue(KdbxRoomPayload.decode(mismatchedKey) is KdbxRoomPayload.Decode.Malformed)
        assertTrue(KdbxRoomPayload.decode(trailingGarbage) is KdbxRoomPayload.Decode.Malformed)
        assertTrue(KdbxRoomPayload.decode(truncated) is KdbxRoomPayload.Decode.Malformed)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `只给一个加速器参数时直接拒绝编码`() {
        KdbxRoomPayload.encode(ByteArray(32), transformedKey = ByteArray(32), kdfDigest = null)
    }
}

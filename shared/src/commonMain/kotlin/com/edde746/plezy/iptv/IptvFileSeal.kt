package com.edde746.plezy.iptv

import com.edde746.plezy.crypto.cryptoProvider
import com.edde746.plezy.secrets.SecretStore
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HMAC
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * Plebz: the IPTV files the app keeps (stored channels and guides, imported playlists), encrypted: a provider can hide its
 * login anywhere in a stream's address or headers, so the whole file is sealed, not only what is known to be a secret.
 *
 * The key is 32 random bytes in the [SecretStore] (on Android sealed under the Keystore, as the sources themselves); the
 * files are too large for the Keystore's own cipher. A file is [MAGIC], a 32-byte salt and AES-256-GCM blocks of
 * [BLOCK_BYTES] of text, each with its tag. Its own key is HMAC-SHA256(key, `plebz-iptv-file|` salt), its nonces the
 * block's number and whether it is the last: a block moved, left out or cut off at the end fails to open.
 */
class IptvFileSeal(private val secrets: SecretStore) {
    private val lock = Mutex()
    private var held: ByteArray? = null

    /** A store that fails throws, and no new key takes the place of one that is only out of reach for now. */
    private suspend fun key(): ByteArray = lock.withLock {
        held ?: (secrets.get(KEY)?.takeIf { it.size == KEY_BYTES } ?: CryptographyRandom.nextBytes(KEY_BYTES).also { secrets.put(KEY, it) })
            .also { held = it }
    }

    /** Writes a sealed file at [path]. It is whole only once closed. */
    suspend fun sink(path: Path): Sink {
        val salt = CryptographyRandom.nextBytes(SALT_BYTES)
        val cipher = BlockCipher(key(), salt)
        val out = SystemFileSystem.sink(path).buffered()
        try {
            out.write(MAGIC)
            out.write(salt)
        } catch (e: Exception) {
            out.close()
            throw e
        }
        return SealingSink(out, cipher).buffered()
    }

    /** The text of the sealed file at [path]; reading throws an [IOException] when it is damaged or another key's. */
    suspend fun source(path: Path): Source {
        val key = key()
        val input = SystemFileSystem.source(path).buffered()
        try {
            if (!input.request((MAGIC.size + SALT_BYTES).toLong()) || !input.readByteArray(MAGIC.size).contentEquals(MAGIC)) {
                throw IOException("not a sealed file")
            }
            return OpeningSource(input, BlockCipher(key, input.readByteArray(SALT_BYTES))).buffered()
        } catch (e: Exception) {
            input.close()
            throw e
        }
    }

    /** Whether the file at [path] is one of [sink]'s, by its first bytes. */
    fun isSealed(path: Path): Boolean = SystemFileSystem.source(path).buffered().use { input ->
        input.request(MAGIC.size.toLong()) && input.readByteArray(MAGIC.size).contentEquals(MAGIC)
    }

    @OptIn(DelicateCryptographyApi::class)
    private class BlockCipher(key: ByteArray, salt: ByteArray) {
        private val cipher = cryptoProvider.get(AES.GCM).keyDecoder().decodeFromByteArrayBlocking(
            AES.Key.Format.RAW,
            cryptoProvider.get(HMAC).keyDecoder(SHA256).decodeFromByteArrayBlocking(HMAC.Key.Format.RAW, key)
                .signatureGenerator().generateSignatureBlocking("plebz-iptv-file|".encodeToByteArray() + salt),
        ).cipher()
        private var block = 0L

        private fun nonce(last: Boolean): ByteArray {
            val nonce = ByteArray(12)
            if (last) nonce[0] = 1
            for (i in 0..7) nonce[4 + i] = (block ushr (56 - 8 * i)).toByte()
            block++
            return nonce
        }

        fun seal(text: ByteArray, last: Boolean): ByteArray = cipher.encryptWithIvBlocking(nonce(last), text)

        fun open(sealed: ByteArray, last: Boolean): ByteArray = try {
            cipher.decryptWithIvBlocking(nonce(last), sealed)
        } catch (e: Exception) {
            throw IOException("a sealed block does not open", e)
        }
    }

    private class SealingSink(private val out: Sink, private val cipher: BlockCipher) : RawSink {
        private val pending = Buffer()
        private var closed = false

        override fun write(source: Buffer, byteCount: Long) {
            pending.write(source, byteCount)
            // A full block waits until more follows: the last one is marked.
            while (pending.size > BLOCK_BYTES) out.write(cipher.seal(pending.readByteArray(BLOCK_BYTES), last = false))
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            out.use { it.write(cipher.seal(pending.readByteArray(), last = true)) }
        }
    }

    private class OpeningSource(private val input: Source, private val cipher: BlockCipher) : RawSource {
        private val text = Buffer()
        private var ended = false

        override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
            while (text.exhausted()) {
                if (ended) return -1
                val sealed = if (input.request(SEALED_BYTES)) input.readByteArray(SEALED_BYTES.toInt()) else input.readByteArray()
                ended = input.exhausted()
                text.write(cipher.open(sealed, last = ended))
            }
            return text.readAtMostTo(sink, byteCount)
        }

        override fun close() = input.close()
    }

    companion object {
        /** Where the files' key is kept in the secret store. */
        internal const val KEY = "plebz.iptv.files"

        // A zero byte first: no playlist and none of the files of before starts with one.
        private val MAGIC = byteArrayOf(0) + "PLEBZ1".encodeToByteArray()
        private const val KEY_BYTES = 32
        private const val SALT_BYTES = 32
        internal const val BLOCK_BYTES = 64 * 1024
        private const val SEALED_BYTES = BLOCK_BYTES + 16L
    }
}

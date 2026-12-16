package app.leggio.hosting

import app.leggio.core.port.AccessRandom
import app.leggio.core.port.SecretHasher
import java.security.MessageDigest
import java.security.SecureRandom

class SecureAccessRandom : AccessRandom {
    private val random = SecureRandom()

    override fun newCode(): String = "%06d".format(random.nextInt(1_000_000))

    override fun newSecret(): String = hex32()

    override fun newToken(): String = hex32()

    private fun hex32() = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
}

class Sha256SecretHasher : SecretHasher {
    override fun sha256Hex(secret: String): String =
        MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

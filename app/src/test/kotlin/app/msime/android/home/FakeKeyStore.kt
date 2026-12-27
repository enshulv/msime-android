package app.msime.android.home

import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.cert.Certificate
import java.util.Collections
import java.util.Date
import java.util.Enumeration

class FakeKeyStore : KeyStoreSpi() {
    class Provider : java.security.Provider("AndroidKeyStore", 1.0, "keystore of the test") {
        init {
            put("KeyStore.AndroidKeyStore", FakeKeyStore::class.java.name)
        }
    }

    override fun engineDeleteEntry(alias: String) {
        if (broken) throw KeyStoreException("refused")
        deleted.add(alias)
    }

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    override fun engineGetKey(alias: String, password: CharArray?): Key? = null
    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
    override fun engineGetCertificate(alias: String): Certificate? = null
    override fun engineGetCreationDate(alias: String): Date? = null
    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = Unit
    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = Unit
    override fun engineSetCertificateEntry(alias: String, cert: Certificate) = Unit
    override fun engineAliases(): Enumeration<String> = Collections.emptyEnumeration()
    override fun engineContainsAlias(alias: String) = false
    override fun engineSize() = 0
    override fun engineIsKeyEntry(alias: String) = false
    override fun engineIsCertificateEntry(alias: String) = false
    override fun engineGetCertificateAlias(cert: Certificate): String? = null
    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    companion object {
        val deleted = mutableListOf<String>()
        var broken = false
    }
}

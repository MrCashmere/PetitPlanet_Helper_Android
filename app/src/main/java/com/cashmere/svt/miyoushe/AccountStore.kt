package com.cashmere.svt.miyoushe

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.accountDataStore by preferencesDataStore("star_valley_accounts")

data class AccountCookie(
    val accountIdV2: String = "",
    val ltuidV2: String = "",
    val ltokenV2: String = "",
    val ltmidV2: String = "",
    val cookieTokenV2: String = "",
    val ltuid: String = "",
    val ltoken: String = "",
    val accountId: String = "",
    val cookieToken: String = "",
    val stuid: String = "",
    val stoken: String = "",
    val mid: String = "",
    val bbsUid: String = "",
    val nickname: String = "",
    val savedAt: Long = 0L
)

data class AccountSummary(
    val key: String,
    val nickname: String,
    val bbsUid: String,
    val mid: String,
    val savedAt: Long,
    val tier: String,
    val active: Boolean
)

data class AccountSnapshot(
    val ready: Boolean = false,
    val loggedIn: Boolean = false,
    val activeKey: String = "",
    val nickname: String = "",
    val bbsUid: String = "",
    val tier: String = "none",
    val persisted: Boolean = true,
    val revision: Long = 0L,
    val accounts: List<AccountSummary> = emptyList()
)

private object KeystoreSecretCipher {
    private const val PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "svt_account_secrets_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    @Volatile
    private var unavailable = false

    private fun secretKey(): SecretKey? {
        if (unavailable) return null
        return try {
            val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generator.generateKey()
        } catch (_: Throwable) {
            unavailable = true
            null
        }
    }

    fun encrypt(plaintext: String): String? {
        val key = secretKey() ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = Base64.getEncoder().encodeToString(cipher.iv)
            val ct = Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
            "$iv:$ct"
        } catch (_: Throwable) {
            null
        }
    }

    fun decrypt(payload: String): String? {
        if (payload.isEmpty()) return null
        val sep = payload.indexOf(':')
        if (sep <= 0) return null
        val key = secretKey() ?: return null
        return try {
            val iv = Base64.getDecoder().decode(payload.substring(0, sep))
            val ct = Base64.getDecoder().decode(payload.substring(sep + 1))
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }
}

class AccountStore(private val context: Context) {
    private val dataStore = context.accountDataStore
    private val mutex = Mutex()
    private val memorySecrets = ConcurrentHashMap<String, String>()

    private val deviceIdKey = stringPreferencesKey("device_id")
    private val activeKeyPref = stringPreferencesKey("account_active_key")
    private val indexPref = stringPreferencesKey("account_index_v1")
    private fun publicKey(key: String) = stringPreferencesKey("account_pub_$key")
    private fun secretPrefKey(key: String, field: String) = stringPreferencesKey("account_sec_${key}_$field")

    @Volatile
    private var hydrated = false

    @Volatile
    private var cachedDeviceId = ""

    @Volatile
    private var activeAccount: AccountCookie? = null

    @Volatile
    private var activeKey = ""

    @Volatile
    private var index: List<AccountCookie> = emptyList()

    @Volatile
    private var lastPersisted = true

    @Volatile
    private var revision = 0L

    private val _snapshot = MutableStateFlow(AccountSnapshot())
    val snapshot: StateFlow<AccountSnapshot> = _snapshot.asStateFlow()

    suspend fun ensureReady() {
        if (hydrated) return
        mutex.withLock {
            if (hydrated) return
            hydrateLocked()
        }
    }

    suspend fun deviceId(): String {
        val existing = cachedDeviceId
        if (existing.length == 32) return existing
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                if (cachedDeviceId.length == 32) return@withLock cachedDeviceId
                val prefs = dataStore.data.first()
                val stored = prefs[deviceIdKey].orEmpty()
                if (stored.length == 32) {
                    cachedDeviceId = stored
                    stored
                } else {
                    val fresh = MiyousheSign.randomDeviceId()
                    dataStore.edit { it[deviceIdKey] = fresh }
                    cachedDeviceId = fresh
                    fresh
                }
            }
        }
    }

    fun current(): AccountCookie? = activeAccount

    fun activeAccountKey(): String = activeKey

    fun isLoggedIn(): Boolean = activeAccount?.let(::hasUsableCredential) == true

    fun hasStoken(): Boolean = !activeAccount?.stoken.isNullOrEmpty()

    fun hasWebCredential(): Boolean {
        val a = activeAccount ?: return false
        return a.cookieToken.isNotEmpty() || a.cookieTokenV2.isNotEmpty()
    }

    fun cookieHeader(profile: HostProfile): String =
        activeAccount?.let { assembleCookie(it, profile.isCommunity) }.orEmpty()

    fun cookieHeader(isCommunity: Boolean): String =
        activeAccount?.let { assembleCookie(it, isCommunity) }.orEmpty()

    fun isPersisted(): Boolean = lastPersisted

    suspend fun save(account: AccountCookie): Boolean = withContext(Dispatchers.IO) {
        if (!hasUsableCredential(account)) return@withContext false
        mutex.withLock {
            if (!hydrated) hydrateLocked()
            val normalized = account.copy(
                bbsUid = account.bbsUid.ifEmpty {
                    resolveAccountUid(account.ltuidV2, account.ltuid, account.accountId, account.stuid)
                },
                savedAt = System.currentTimeMillis()
            )
            val key = accountKeyOf(normalized)
            val persisted = writeSecretsLocked(key, normalized)
            val nextIndex = index.filterNot { accountKeyOf(it) == key } + normalized.copy(
                stoken = "", cookieToken = "", cookieTokenV2 = "", ltoken = "", ltokenV2 = ""
            )
            if (persisted) {
                dataStore.edit { prefs ->
                    prefs[publicKey(key)] = encodePublic(normalized)
                    prefs[indexPref] = encodeIndex(nextIndex)
                    prefs[activeKeyPref] = key
                }
            }
            index = nextIndex
            activeKey = key
            activeAccount = normalized
            lastPersisted = persisted
            revision++
            emitSnapshotLocked()
            persisted
        }
    }

    suspend fun switchTo(key: String): Boolean = withContext(Dispatchers.IO) {
        if (key.isEmpty()) return@withContext false
        mutex.withLock {
            if (!hydrated) hydrateLocked()
            if (key == activeKey && activeAccount != null) return@withLock true
            val target = loadAccountLocked(key) ?: return@withLock false
            if (lastPersisted || index.any { accountKeyOf(it) == key }) {
                dataStore.edit { it[activeKeyPref] = key }
            }
            activeKey = key
            activeAccount = target
            revision++
            emitSnapshotLocked()
            true
        }
    }

    suspend fun remove(key: String) = withContext(Dispatchers.IO) {
        if (key.isEmpty()) return@withContext
        mutex.withLock {
            if (!hydrated) hydrateLocked()
            eraseSecretsLocked(key)
            val remaining = index.filterNot { accountKeyOf(it) == key }
            val nextActiveKey = if (activeKey == key) remaining.firstOrNull()?.let(::accountKeyOf).orEmpty() else activeKey
            dataStore.edit { prefs ->
                prefs.remove(publicKey(key))
                SECRET_FIELDS.forEach { prefs.remove(secretPrefKey(key, it)) }
                prefs[indexPref] = encodeIndex(remaining)
                if (nextActiveKey.isEmpty()) prefs.remove(activeKeyPref) else prefs[activeKeyPref] = nextActiveKey
            }
            index = remaining
            activeKey = nextActiveKey
            activeAccount = if (nextActiveKey.isEmpty()) null else loadAccountLocked(nextActiveKey)
            revision++
            emitSnapshotLocked()
        }
    }

    suspend fun clearActive() = withContext(Dispatchers.IO) {
        val currentKey = mutex.withLock {
            if (!hydrated) hydrateLocked()
            activeKey
        }
        if (currentKey.isNotEmpty()) remove(currentKey)
    }

    suspend fun clearAll(): List<AccountCookie> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!hydrated) hydrateLocked()
            val removed = index.mapNotNull { loadAccountLocked(accountKeyOf(it)) }
                .ifEmpty { listOfNotNull(activeAccount) }
            val keys = index.map(::accountKeyOf).toMutableSet()
            if (activeKey.isNotEmpty()) keys.add(activeKey)
            keys.forEach { eraseSecretsLocked(it) }
            dataStore.edit { prefs ->
                keys.forEach { key ->
                    prefs.remove(publicKey(key))
                    SECRET_FIELDS.forEach { prefs.remove(secretPrefKey(key, it)) }
                }
                prefs.remove(indexPref)
                prefs.remove(activeKeyPref)
            }
            memorySecrets.clear()
            index = emptyList()
            activeKey = ""
            activeAccount = null
            lastPersisted = true
            revision++
            emitSnapshotLocked()
            removed
        }
    }

    suspend fun updateCookieToken(value: String) {
        if (value.isEmpty()) return
        updateActive { acc ->
            acc.copy(
                cookieToken = value,
                cookieTokenV2 = if (value.startsWith("v2_") && acc.cookieTokenV2.isEmpty()) value else acc.cookieTokenV2
            )
        }
    }

    suspend fun updateLToken(value: String) {
        if (value.isEmpty()) return
        updateActive { acc ->
            acc.copy(
                ltoken = value,
                ltokenV2 = if (value.startsWith("v2_") && acc.ltokenV2.isEmpty()) value else acc.ltokenV2
            )
        }
    }

    suspend fun updateV2Credentials(ltokenV2: String, cookieTokenV2: String) {
        if (ltokenV2.isEmpty() && cookieTokenV2.isEmpty()) return
        updateActive { acc ->
            val uid = acc.bbsUid.ifEmpty { acc.stuid }
            acc.copy(
                ltokenV2 = ltokenV2.ifEmpty { acc.ltokenV2 },
                ltoken = acc.ltoken.ifEmpty { ltokenV2 },
                cookieTokenV2 = cookieTokenV2.ifEmpty { acc.cookieTokenV2 },
                cookieToken = acc.cookieToken.ifEmpty { cookieTokenV2 },
                ltuidV2 = acc.ltuidV2.ifEmpty { uid },
                ltuid = acc.ltuid.ifEmpty { uid },
                accountIdV2 = acc.accountIdV2.ifEmpty { uid },
                accountId = acc.accountId.ifEmpty { uid },
                stuid = acc.stuid.ifEmpty { uid },
                ltmidV2 = acc.ltmidV2.ifEmpty { acc.mid }
            )
        }
    }

    suspend fun updateNickname(value: String) {
        if (value.isEmpty()) return
        updateActive { acc -> acc.copy(nickname = value) }
    }

    private suspend fun updateActive(transform: (AccountCookie) -> AccountCookie) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = activeAccount ?: return@withLock
            val updated = transform(current).copy(savedAt = System.currentTimeMillis())
            if (updated == current) return@withLock
            val key = activeKey.ifEmpty { accountKeyOf(updated) }
            val persisted = writeSecretsLocked(key, updated)
            val nextIndex = index.map {
                if (accountKeyOf(it) == key) {
                    updated.copy(stoken = "", cookieToken = "", cookieTokenV2 = "", ltoken = "", ltokenV2 = "")
                } else it
            }
            if (persisted && lastPersisted) {
                dataStore.edit { prefs ->
                    prefs[publicKey(key)] = encodePublic(updated)
                    prefs[indexPref] = encodeIndex(nextIndex)
                }
            }
            index = nextIndex
            activeAccount = updated
            lastPersisted = lastPersisted && persisted
            revision++
            emitSnapshotLocked()
        }
    }

    private suspend fun hydrateLocked() {
        val prefs = dataStore.data.first()
        val storedDevice = prefs[deviceIdKey].orEmpty()
        if (storedDevice.length == 32) {
            cachedDeviceId = storedDevice
        }
        val parsedIndex = decodeIndex(prefs[indexPref].orEmpty())
        val storedActiveKey = prefs[activeKeyPref].orEmpty()
        val chosenKey = when {
            storedActiveKey.isNotEmpty() && parsedIndex.any { accountKeyOf(it) == storedActiveKey } -> storedActiveKey
            else -> parsedIndex.firstOrNull()?.let(::accountKeyOf).orEmpty()
        }
        index = parsedIndex
        activeKey = chosenKey
        activeAccount = if (chosenKey.isEmpty()) null else loadAccountFromPrefs(prefs, chosenKey)
        hydrated = true
        emitSnapshotLocked()
    }

    private suspend fun loadAccountLocked(key: String): AccountCookie? {
        val prefs = dataStore.data.first()
        return loadAccountFromPrefs(prefs, key)
    }

    private fun loadAccountFromPrefs(prefs: androidx.datastore.preferences.core.Preferences, key: String): AccountCookie? {
        val pubText = prefs[publicKey(key)].orEmpty()
        val pub = if (pubText.isNotEmpty()) decodePublic(pubText) else index.firstOrNull { accountKeyOf(it) == key }
        pub ?: return null
        fun readSecret(field: String): String {
            memorySecrets[secretMapKey(key, field)]?.let { return it }
            val encrypted = prefs[secretPrefKey(key, field)].orEmpty()
            return if (encrypted.isNotEmpty()) KeystoreSecretCipher.decrypt(encrypted).orEmpty() else ""
        }
        return pub.copy(
            stoken = readSecret("stoken"),
            cookieToken = readSecret("cookie_token"),
            cookieTokenV2 = readSecret("cookie_token_v2"),
            ltoken = readSecret("ltoken"),
            ltokenV2 = readSecret("ltoken_v2")
        )
    }

    private suspend fun writeSecretsLocked(key: String, account: AccountCookie): Boolean {
        val values = mapOf(
            "stoken" to account.stoken,
            "cookie_token" to account.cookieToken,
            "cookie_token_v2" to account.cookieTokenV2,
            "ltoken" to account.ltoken,
            "ltoken_v2" to account.ltokenV2
        )
        val encryptedMap = HashMap<String, String>()
        var allEncrypted = true
        for ((field, value) in values) {
            if (value.isEmpty()) {
                memorySecrets.remove(secretMapKey(key, field))
            } else {
                memorySecrets[secretMapKey(key, field)] = value
                val encrypted = KeystoreSecretCipher.encrypt(value)
                if (encrypted == null) {
                    allEncrypted = false
                } else {
                    encryptedMap[field] = encrypted
                }
            }
        }
        if (allEncrypted) {
            // Only write ciphertext to DataStore; never persist plaintext credentials on disk.
            dataStore.edit { prefs ->
                for ((field, value) in values) {
                    if (value.isEmpty()) prefs.remove(secretPrefKey(key, field))
                    else prefs[secretPrefKey(key, field)] = encryptedMap.getValue(field)
                }
            }
        }
        return allEncrypted
    }

    private fun eraseSecretsLocked(key: String) {
        SECRET_FIELDS.forEach { memorySecrets.remove(secretMapKey(key, it)) }
    }

    private fun emitSnapshotLocked() {
        val acc = activeAccount
        val loggedIn = acc != null && hasUsableCredential(acc)
        val summaries = index.map { entry ->
            val key = accountKeyOf(entry)
            val isActive = key == activeKey
            val tier = if (isActive && acc != null) tierOf(acc) else "saved"
            AccountSummary(
                key = key,
                nickname = entry.nickname,
                bbsUid = entry.bbsUid,
                mid = entry.mid,
                savedAt = entry.savedAt,
                tier = tier,
                active = isActive
            )
        }
        _snapshot.value = AccountSnapshot(
            ready = hydrated,
            loggedIn = loggedIn,
            activeKey = if (loggedIn) activeKey else "",
            nickname = acc?.nickname.orEmpty(),
            bbsUid = acc?.bbsUid.orEmpty(),
            tier = if (acc != null) tierOf(acc) else "none",
            persisted = lastPersisted,
            revision = revision,
            accounts = summaries
        )
    }

    private fun secretMapKey(key: String, field: String) = "$key:$field"

    private fun encodePublic(account: AccountCookie): String = JsonObject().apply {
        addProperty("accountIdV2", account.accountIdV2)
        addProperty("ltuidV2", account.ltuidV2)
        addProperty("ltmidV2", account.ltmidV2)
        addProperty("ltuid", account.ltuid)
        addProperty("accountId", account.accountId)
        addProperty("stuid", account.stuid)
        addProperty("mid", account.mid)
        addProperty("bbsUid", account.bbsUid)
        addProperty("nickname", account.nickname)
        addProperty("savedAt", account.savedAt)
    }.toString()

    private fun decodePublic(json: String): AccountCookie? = runCatching {
        val obj = JsonParser.parseString(json).asJsonObject
        AccountCookie(
            accountIdV2 = obj.str("accountIdV2"),
            ltuidV2 = obj.str("ltuidV2"),
            ltmidV2 = obj.str("ltmidV2"),
            ltuid = obj.str("ltuid"),
            accountId = obj.str("accountId"),
            stuid = obj.str("stuid"),
            mid = obj.str("mid"),
            bbsUid = obj.str("bbsUid"),
            nickname = obj.str("nickname"),
            savedAt = obj.long("savedAt")
        )
    }.getOrNull()

    private fun encodeIndex(list: List<AccountCookie>): String = JsonArray().apply {
        list.forEach { entry ->
            add(JsonObject().apply {
                addProperty("accountIdV2", entry.accountIdV2)
                addProperty("ltuidV2", entry.ltuidV2)
                addProperty("ltmidV2", entry.ltmidV2)
                addProperty("ltuid", entry.ltuid)
                addProperty("accountId", entry.accountId)
                addProperty("stuid", entry.stuid)
                addProperty("mid", entry.mid)
                addProperty("bbsUid", entry.bbsUid)
                addProperty("nickname", entry.nickname)
                addProperty("savedAt", entry.savedAt)
            })
        }
    }.toString()

    private fun decodeIndex(json: String): List<AccountCookie> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            JsonParser.parseString(json).asJsonArray.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                AccountCookie(
                    accountIdV2 = obj.str("accountIdV2"),
                    ltuidV2 = obj.str("ltuidV2"),
                    ltmidV2 = obj.str("ltmidV2"),
                    ltuid = obj.str("ltuid"),
                    accountId = obj.str("accountId"),
                    stuid = obj.str("stuid"),
                    mid = obj.str("mid"),
                    bbsUid = obj.str("bbsUid"),
                    nickname = obj.str("nickname"),
                    savedAt = obj.long("savedAt")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun JsonObject.str(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString else ""
    }

    private fun JsonObject.long(key: String): Long {
        val el = get(key) ?: return 0L
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asLong else 0L
    }

    companion object {
        private val SECRET_FIELDS = listOf("stoken", "cookie_token", "cookie_token_v2", "ltoken", "ltoken_v2")
        private val COOKIE_ATTRIBUTES = setOf(
            "path", "domain", "expires", "max-age", "samesite", "httponly", "secure",
            "priority", "partitioned", "comment", "version"
        )
        private const val FALLBACK_KEY = "default"

        fun resolveAccountUid(
            ltuidV2: String,
            ltuid: String,
            accountId: String,
            stuid: String,
            accountIdV2: String = ""
        ): String = listOf(ltuidV2, ltuid, accountId, accountIdV2, stuid).firstOrNull { it.isNotEmpty() }.orEmpty()

        fun accountKeyOf(account: AccountCookie): String {
            if (account.bbsUid.isNotEmpty()) return account.bbsUid
            val uid = resolveAccountUid(account.ltuidV2, account.ltuid, account.accountId, account.stuid, account.accountIdV2)
            if (uid.isNotEmpty()) return uid
            return account.mid.ifEmpty { FALLBACK_KEY }
        }

        fun hasUsableCredential(account: AccountCookie): Boolean =
            account.stoken.isNotEmpty() || account.ltokenV2.isNotEmpty() ||
                account.ltoken.isNotEmpty() || account.cookieTokenV2.isNotEmpty() ||
                account.cookieToken.isNotEmpty()

        fun tierOf(account: AccountCookie): String = when {
            account.stoken.isNotEmpty() -> "root"
            hasUsableCredential(account) -> "derived"
            else -> "none"
        }

        fun assembleCookie(account: AccountCookie, isCommunity: Boolean): String {
            val parts = ArrayList<String>()
            fun has(prefix: String) = parts.any { it.startsWith(prefix) }

            pushLTokenPair(account, parts)
            if (account.cookieTokenV2.isNotEmpty() && !has("cookie_token_v2=")) {
                parts.add("cookie_token_v2=${account.cookieTokenV2}")
                val idV2 = account.accountIdV2.ifEmpty { account.ltuidV2.ifEmpty { account.accountId } }
                if (idV2.isNotEmpty() && !has("account_id_v2=")) {
                    parts.add("account_id_v2=$idV2")
                }
            }
            if (account.cookieToken.isNotEmpty() && !has("cookie_token=")) {
                if (account.accountId.isNotEmpty() && !has("account_id=")) {
                    parts.add("account_id=${account.accountId}")
                }
                parts.add("cookie_token=${account.cookieToken}")
            }
            if (isCommunity) {
                if (account.stuid.isNotEmpty()) parts.add("stuid=${account.stuid}")
                if (account.stoken.isNotEmpty()) {
                    parts.add("stoken=${account.stoken}")
                    if (account.stoken.startsWith("v2_") && account.mid.isNotEmpty()) {
                        parts.add("mid=${account.mid}")
                    }
                }
            } else if (account.stoken.isNotEmpty()) {
                if (account.stuid.isNotEmpty() && !has("stuid=")) parts.add("stuid=${account.stuid}")
                if (!has("stoken=")) parts.add("stoken=${account.stoken}")
                if (account.mid.isNotEmpty() && !has("mid=")) parts.add("mid=${account.mid}")
            }
            return parts.joinToString("; ")
        }

        private fun pushLTokenPair(account: AccountCookie, parts: MutableList<String>) {
            if (account.ltokenV2.isNotEmpty() && account.ltuidV2.isNotEmpty()) {
                parts.add("ltuid_v2=${account.ltuidV2}")
                parts.add("ltoken_v2=${account.ltokenV2}")
                if (account.ltmidV2.isNotEmpty()) {
                    parts.add("ltmid_v2=${account.ltmidV2}")
                    parts.add("account_mid_v2=${account.ltmidV2}")
                }
                if (account.cookieTokenV2.isNotEmpty()) {
                    parts.add("cookie_token_v2=${account.cookieTokenV2}")
                    parts.add("account_id_v2=${account.accountIdV2.ifEmpty { account.ltuidV2 }}")
                }
            }
            if (account.ltoken.isNotEmpty() && account.ltuid.isNotEmpty()) {
                parts.add("ltuid=${account.ltuid}")
                parts.add("ltoken=${account.ltoken}")
                if (account.accountId.isNotEmpty()) parts.add("account_id=${account.accountId}")
            }
        }

        fun parseCookieInput(raw: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            collectCookies(raw, out)
            return out
        }

        fun collectCookies(raw: String, out: MutableMap<String, String>) {
            if (raw.isBlank()) return
            for (fragment in raw.split(';', '\n', '\r')) {
                val piece = fragment.trim()
                val eq = piece.indexOf('=')
                if (eq <= 0) continue
                val name = piece.substring(0, eq).trim()
                val value = piece.substring(eq + 1).trim()
                if (name.isEmpty() || value.isEmpty() || name.lowercase() in COOKIE_ATTRIBUTES) continue
                out.putIfAbsent(name, value)
            }
        }

        fun collectSetCookies(setCookieList: List<String>, out: MutableMap<String, String>) {
            for (header in setCookieList) {
                val firstPart = header.substringBefore(';').trim()
                val eq = firstPart.indexOf('=')
                if (eq <= 0) continue
                val name = firstPart.substring(0, eq).trim()
                val value = firstPart.substring(eq + 1).trim()
                if (name.isEmpty() || value.isEmpty() || name.lowercase() in COOKIE_ATTRIBUTES) continue
                out.putIfAbsent(name, value)
            }
        }

        fun fromCookies(cookies: Map<String, String>): AccountCookie {
            fun get(key: String) = cookies[key].orEmpty()
            val account = AccountCookie(
                accountIdV2 = get("account_id_v2").ifEmpty { get("account_id") },
                ltuidV2 = get("ltuid_v2"),
                ltokenV2 = get("ltoken_v2"),
                ltmidV2 = get("ltmid_v2").ifEmpty { get("account_mid_v2").ifEmpty { get("mid") } },
                cookieTokenV2 = get("cookie_token_v2"),
                ltuid = get("ltuid"),
                ltoken = get("ltoken"),
                accountId = get("account_id").ifEmpty { get("account_id_v2") },
                cookieToken = get("cookie_token"),
                stuid = get("stuid"),
                stoken = get("stoken").ifEmpty { get("stoken_v2") },
                mid = get("mid").ifEmpty { get("account_mid_v2").ifEmpty { get("ltmid_v2") } }
            )
            return account.copy(
                bbsUid = resolveAccountUid(account.ltuidV2, account.ltuid, account.accountId, account.stuid, account.accountIdV2)
            )
        }
    }
}

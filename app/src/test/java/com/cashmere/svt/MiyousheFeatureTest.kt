package com.cashmere.svt

import androidx.compose.runtime.saveable.SaverScope
import com.cashmere.svt.miyoushe.*
import com.cashmere.svt.ui.CdkConfirmRequest
import com.cashmere.svt.ui.CdkConfirmRequestSaver
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.Base64
import javax.crypto.Cipher

class MiyousheFeatureTest {
    @Test fun signHelpersProduceExpectedCanonicalQueryAndDigests() {
        assertEquals("ab=2&a=1".split("&").sorted().joinToString("&"), MiyousheSign.canonicalizeQuery("?ab=2&a=1"))
        assertEquals("a=1&ab=2", MiyousheSign.canonicalizeQuery("?a=1&ab=2"))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", MiyousheSign.md5Hex("abc"))
        assertEquals(6, MiyousheSign.randomString(6).length)
        val devId = MiyousheSign.randomDeviceId()
        assertTrue(Regex("^[0-9A-F]{32}$").matches(devId))

        val ds1 = MiyousheSign.buildDs1(salt = "testSalt1", timestampSeconds = 1700000000L, nonce = "AbCd12")
        assertEquals("1700000000,AbCd12,${MiyousheSign.md5Hex("salt=testSalt1&t=1700000000&r=AbCd12")}", ds1)

        val ds2 = MiyousheSign.buildDs2(
            query = "b=2&a=1",
            body = "{\"ok\":true}",
            salt = "testSalt2",
            timestampSeconds = 1700000001L,
            nonce = 123456
        )
        assertEquals(
            "1700000001,123456,${MiyousheSign.md5Hex("salt=testSalt2&t=1700000001&r=123456&b={\"ok\":true}&q=a=1&b=2")}",
            ds2
        )
    }

    @Test fun passportCryptoRoundTripsSyntheticRsa1024Key() {
        val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }
        val pair = gen.generateKeyPair()
        val pubBase64 = Base64.getEncoder().encodeToString(pair.public.encoded)
        val encrypted = PassportCrypto.encryptField("13800000000", pubBase64)
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply {
            init(Cipher.DECRYPT_MODE, pair.private)
        }
        assertEquals("13800000000", String(cipher.doFinal(Base64.getDecoder().decode(encrypted)), Charsets.UTF_8))
        assertEquals("YWJj", PassportCrypto.base64Utf8("abc"))
    }

    @Test fun passportAigisParsesV3AndV4AndBuildsRetryHeader() {
        val v3Header = """{"session_id":"sess-3","data":"{\"gt\":\"gt3\",\"challenge\":\"ch3\",\"new_captcha\":true}"}"""
        val v3 = PassportAigis.parse(v3Header)!!
        assertEquals("sess-3", v3.sessionId)
        assertFalse(v3.useV4)
        assertEquals("gt3", v3.gt)
        assertEquals("ch3", v3.challenge)
        assertTrue(v3.newCaptcha)

        val v4Header = """{"session_id":"sess-4","data":"{\"gt\":\"gt4\",\"risk_type\":\"slide\"}"}"""
        val v4 = PassportAigis.parse(v4Header)!!
        assertTrue(v4.useV4)
        assertEquals("slide", v4.riskType)
        assertEquals("sess-4;${PassportCrypto.base64Utf8("{\"ok\":1}")}", PassportAigis.buildRetryHeader(v4, "{\"ok\":1}"))

        assertEquals(v4Header, PassportAigis.findHeader(mapOf("X-RPC-Aigis" to v4Header)))
        assertNull(PassportAigis.parse("""{"session_id":""}"""))
    }

    @Test fun qrEncoderProducesValidSquareMatricesAndFinderPatterns() {
        val matrix = QrEncoder.encode("https://example.invalid/login?tk=abc123")
        assertTrue(matrix.size >= 21 && (matrix.size - 17) % 4 == 0)
        assertTrue(matrix.all { it.size == matrix.size })
        // Top-left 7x7 finder outer ring should be dark.
        for (i in 0..6) {
            assertTrue(matrix[0][i])
            assertTrue(matrix[6][i])
            assertTrue(matrix[i][0])
            assertTrue(matrix[i][6])
        }
        assertTrue(matrix[3][3])
        assertEquals(0, QrEncoder.alignmentPositions(21).size)
        assertArrayEquals(intArrayOf(6, 18), QrEncoder.alignmentPositions(25))
    }

    @Test fun errorClassificationSeparatesAmbiguousCodes() {
        assertEquals(ApiErrorKind.NEED_LOGIN, classifyRetcode(-100, "登录失效"))
        assertEquals(ApiErrorKind.NOT_OPEN, classifyRetcode(-100, "请在游戏内打开"))
        assertEquals(ApiErrorKind.VERSION_TOO_LOW, classifyRetcode(-1, "请升级版本查看"))
        assertEquals(ApiErrorKind.CAPTCHA, classifyRetcode(-1, "拼图已过期"))
        assertEquals(ApiErrorKind.UNKNOWN, classifyRetcode(-1, ""))
        assertEquals(ApiErrorKind.ACCOUNT_RISK, classifyRetcode(10041, "risk"))
        assertEquals(ApiErrorKind.CAPTCHA, classifyRetcode(1034, "verify"))
        assertEquals(ApiErrorKind.TOO_FREQUENT, classifyRetcode(-110, "visit too frequently"))
        assertEquals(ApiErrorKind.RATE_LIMITED, classifyRetcode(10101, "limit"))
        assertEquals(ApiErrorKind.ACCOUNT_RESTRICTED, classifyRetcode(-3208, "locked"))
    }

    @Test fun cookieParsingAndAssemblyFollowPairRules() {
        val parsed = AccountStore.parseCookieInput("ltuid_v2=1001; ltoken_v2=v2_tok; Path=/; HttpOnly; Max-Age=3600; stoken=v2_st; mid=m1")
        assertEquals(setOf("ltuid_v2", "ltoken_v2", "stoken", "mid"), parsed.keys)

        val setCookies = LinkedHashMap<String, String>()
        AccountStore.collectSetCookies(
            listOf("cookie_token_v2=v2_ct; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/", "account_id_v2=1001; Secure"),
            setCookies
        )
        assertEquals(mapOf("cookie_token_v2" to "v2_ct", "account_id_v2" to "1001"), setCookies)

        val account = AccountStore.fromCookies(parsed + setCookies + mapOf("ltuid" to "1001", "ltoken" to "v1_lt", "cookie_token" to "v1_ct", "stuid" to "1001"))
        val gameCookie = AccountStore.assembleCookie(account, isCommunity = false)
        assertTrue("ltuid_v2=1001" in gameCookie && "account_id_v2=1001" in gameCookie)
        assertTrue("ltuid=1001" in gameCookie && "ltoken=v1_lt" in gameCookie)
        assertTrue("stoken=v2_st" in gameCookie && "mid=m1" in gameCookie)
        val bbsCookie = AccountStore.assembleCookie(account, isCommunity = true)
        assertTrue("cookie_token_v2=v2_ct" in bbsCookie && "mid=m1" in bbsCookie)
        assertEquals("root", AccountStore.tierOf(account))
    }

    @Test fun authCredentialFoldingAndRoleParsingHandleAllShapes() {
        val flat = LinkedHashMap<String, String>()
        AuthRepository.foldBodyCredentials(
            JsonParser.parseString("""{"stoken":"st_flat","mid":"m_flat","account_id":12345}""").asJsonObject,
            flat
        )
        assertEquals("st_flat", flat["stoken"])
        assertEquals("m_flat", flat["mid"])
        assertEquals("12345", flat["stuid"])

        val single = LinkedHashMap<String, String>()
        AuthRepository.foldBodyCredentials(
            JsonParser.parseString("""{"token":{"token_type":1,"token":"st_one"},"user_info":{"aid":"77","mid":"m77"}}""").asJsonObject,
            single
        )
        assertEquals("st_one", single["stoken"])
        assertEquals("77", single["ltuid"])

        val array = LinkedHashMap<String, String>()
        AuthRepository.foldBodyCredentials(
            JsonParser.parseString("""{"tokens":[{"token_type":1,"token":"st_arr"}],"user_info":{"aid":"88","mid":"m88"}}""").asJsonObject,
            array
        )
        assertEquals("st_arr", array["stoken"])
        assertEquals("m88", array["mid"])

        val roles = AuthRepository.parseRoles(
            """{"list":[{"game_biz":"demo_cn","game_uid":"10001","region":"cn_1","nickname":"A","level":5},{"game_biz":"demo_cn","role_id":"10001","region":"cn_1","nickname":"Dup"}]}"""
        )
        assertEquals(1, roles.size)
        assertEquals("10001", roles.single().roleId)
        assertEquals("tk123", AuthRepository.paramOf("https://example.invalid/?expire=10&tk=tk123#/qr", "tk"))
    }

    @Test fun houseAndAchievementScoresNeverBorrowEachOthersValues() {
        val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
        fun scores(index: String): Pair<Int, Int> {
            val result = PlanetRecordRepository.buildOverview(
                role, JsonParser.parseString(index).asJsonObject, JsonParser.parseString("{}").asJsonObject
            )
            return result.houseScore to result.achievementScore
        }
        assertEquals(-1 to 456, scores("""{"achievement":{"most_recent_score":321,"score":456}}"""))
        assertEquals(-1 to 321, scores("""{"achievement":{"most_recent_score":321}}"""))
        assertEquals(0 to 0, scores("""{"house_score":0,"achievement_score":0,"achievement":{"most_recent_score":321}}"""))
        assertEquals(80 to -1, scores("""{"house":{"most_recent_score":80}}"""))
        assertEquals(-1 to -1, scores("{}"))
    }

    @Test fun planetRecordParsingPreservesZeroAndMissingSemantics() {
        val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
        val index = JsonParser.parseString(
            """{
                "codex":{"codex_score":0,"total_progress":{"cur":12,"total":24},"list":[{"name":"<b>昆虫</b>","cur":3,"total":10}]},
                "house":{"score":420},
                "background":{"current":{"url":"https://example.invalid/bg.png"}},
                "npc_list":[{"name_mi18n":"露米","icon":"https://example.invalid/n.png","favor_level":0}]
            }"""
        ).asJsonObject
        val basic = JsonParser.parseString(
            """{"nickname":"星友","level":7,"galaxy_name":"星系","main_land_name":"谷地","cumulative_login_days":15,"planet_tree_level":4}"""
        ).asJsonObject
        val overview = PlanetRecordRepository.buildOverview(role, index, basic)
        assertTrue(overview.belongsTo(role))
        assertFalse(overview.belongsTo(role.copy(roleId = "10002")))
        assertFalse(overview.belongsTo(role.copy(region = "cn_2")))
        assertFalse(overview.belongsTo(null))
        assertTrue(overview.nativeAvailable)
        assertEquals(0, overview.codexScore)
        assertEquals(420, overview.houseScore)
        assertEquals(-1, overview.achievementScore)
        assertEquals(15, overview.loginDays)
        assertEquals(4, overview.planetTreeLevel)
        assertEquals("昆虫", overview.categories.single().name)
        assertEquals(50.0, PlanetRecordRepository.collectionPercent(overview.codexPercent, overview.codexCur, overview.codexTotal), 0.01)
        assertEquals("12 / 24", PlanetRecordRepository.collectionCount(overview.codexCur, overview.codexTotal))
        assertEquals(0, overview.neighbors.single().favorLevel)
    }

    @Test fun cancelledBatchIgnoresLateSuccessAndFailureEvenAfterRestart() = runBlocking {
        for (fail in listOf(false, true)) {
            var owner = 1
            val attempts = mutableListOf<String>()
            val updates = mutableListOf<String>()
            runCdkBatch(listOf("FIRST", "SECOND"), object : CdkBatchHooks {
                override fun isCurrent() = owner == 1
                override suspend fun wait(code: String, durationMs: Long) = true
                override suspend fun redeem(code: String): CdkRedeemResult {
                    attempts.add(code)
                    owner = 2
                    if (fail) throw MiyousheException(ApiErrorKind.NEED_LOGIN, "expired", -100)
                    return CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
                }
                override fun onResult(code: String, result: CdkRedeemResult) { updates.add(code) }
                override fun onError(code: String, error: MiyousheException) { updates.add(code) }
            })
            assertEquals(listOf("FIRST"), attempts)
            assertTrue(updates.isEmpty())
        }
    }

    @Test fun cdkValidationSplittingAndBatchQueueBehaveCorrectly() = runBlocking {
        assertEquals("中文礼包码2026", CdkRepository.normalizeCode("  中文礼包码2026  "))
        assertTrue(runCatching { CdkRepository.normalizeCode("BAD CODE") }.isFailure)
        assertTrue(runCatching { CdkRepository.normalizeCode("A".repeat(65)) }.isFailure)
        assertTrue(CdkRepository.usableRole(GameRole("demo_cn", "P", "10001", "cn_1", "Z", 1)))
        assertFalse(CdkRepository.usableRole(GameRole("demo_cn", "P", "0", "cn_1", "Z", 1)))

        assertEquals(
            listOf("CODE1", "CODE2", "CODE3", "CODE4"),
            splitCdkBatch("CODE1, CODE2\nCODE1；CODE3/CODE4")
        )
        assertTrue(isCdkCooldown(CdkRedeemResult(false, -110, "too fast", "", "demo_cn", "C1")))
        assertTrue(isCdkCooldown(CdkRedeemResult(false, -1, "冷却中", "", "demo_cn", "C1")))
        assertFalse(isCdkCooldown(CdkRedeemResult(false, 10101, "冷却中", "", "demo_cn", "C1")))

        val attempts = mutableMapOf<String, Int>()
        val results = mutableListOf<Pair<String, CdkRedeemResult>>()
        val waits = mutableListOf<Pair<String, Long>>()
        runCdkBatch(
            listOf("COOL", "OK", "AUTH", "SKIP"),
            object : CdkBatchHooks {
                override fun isCurrent(): Boolean = true
                override suspend fun wait(code: String, durationMs: Long): Boolean {
                    waits.add(code to durationMs)
                    return true
                }
                override suspend fun redeem(code: String): CdkRedeemResult {
                    val count = (attempts[code] ?: 0) + 1
                    attempts[code] = count
                    return when (code) {
                        "COOL" -> if (count == 1) CdkRedeemResult(false, -110, "cooldown", "", "demo_cn", code)
                        else CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
                        "OK" -> CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
                        "AUTH" -> throw MiyousheException(ApiErrorKind.NEED_LOGIN, "need login", -100)
                        else -> CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
                    }
                }
                override fun onResult(code: String, result: CdkRedeemResult) { results.add(code to result) }
                override fun onError(code: String, error: MiyousheException) {}
            },
            delayPicker = { 10L }
        )
        assertEquals("COOL", results[0].first)
        assertEquals(2, attempts["COOL"])
        assertEquals(listOf("COOL", "OK"), results.map { it.first })
        assertNull(attempts["SKIP"])
        assertTrue(waits.any { it.first == "COOL" && it.second == 5500L })
    }

    @Test fun cookieTokenV2AndAliasesAssembleForNonCommunityEndpoints() {
        val parsed = AccountStore.fromCookies(
            AccountStore.parseCookieInput("cookie_token_v2=ctv2_abc; account_id_v2=778899; stoken_v2=v2_st_xyz; account_mid_v2=mid_01")
        )
        assertEquals("778899", parsed.bbsUid)
        assertEquals("v2_st_xyz", parsed.stoken)
        assertEquals("mid_01", parsed.mid)
        assertEquals("mid_01", parsed.ltmidV2)
        val nonCommunity = AccountStore.assembleCookie(parsed, isCommunity = false)
        assertTrue(nonCommunity.contains("cookie_token_v2=ctv2_abc"))
        assertTrue(nonCommunity.contains("account_id_v2=778899"))
        assertTrue(nonCommunity.contains("stoken=v2_st_xyz"))
        assertTrue(nonCommunity.contains("mid=mid_01"))
    }

    @Test fun cdkBatchSessionSurvivesSameContextResyncWithoutDuplicateRedeem() = runBlocking {
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
            val roleKey = "${role.region}:${role.roleId}"
            val firstDone = CompletableDeferred<Unit>()
            val resumeSecond = CompletableDeferred<Unit>()
            val calls = mutableListOf<String>()
            val marked = mutableListOf<String>()
            val session = CdkRedeemSession(
                scope = vmScope,
                redeemCode = { _, code, _ ->
                    calls.add(code)
                    if (code == "CODE_B") {
                        firstDone.complete(Unit)
                        resumeSecond.await()
                    }
                    CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
                },
                bundledCodes = setOf("CODE_A", "CODE_C"),
                onMarkUsed = { marked.add(it) },
                delayPicker = { 0L }
            )
            session.syncContext(true, "acc1", roleKey)
            session.selectRole(roleKey)
            session.startBatch("acc1", role, listOf("CODE_A", "CODE_B", "CODE_C"))
            firstDone.await()

            session.onPaneDisposed(changingConfigurations = true)
            session.syncContext(true, "acc1", roleKey)
            assertTrue(session.state.value.batchRunning)
            assertEquals("CODE_A", session.state.value.batchResults["CODE_A"]?.code)

            resumeSecond.complete(Unit)
            var waited = 0
            while (session.state.value.batchRunning && waited < 200) {
                delay(10)
                waited++
            }
            assertFalse(session.state.value.batchRunning)
            assertEquals(listOf("CODE_A", "CODE_B", "CODE_C"), calls)
            assertEquals(setOf("CODE_A", "CODE_B", "CODE_C"), session.state.value.batchResults.keys)
            assertEquals(listOf("CODE_A", "CODE_C"), marked)

            val completed = session.state.value.batchResults
            session.onPaneDisposed(false)
            session.syncContext(true, "acc1", roleKey)
            assertEquals(completed, session.state.value.batchResults)
            assertEquals(3, calls.size)
            session.syncContext(true, "acc1", "cn_1:20002")
            assertTrue(session.state.value.batchResults.isEmpty())

            val saverScope = SaverScope { true }
            val confirm = CdkConfirmRequest(listOf("CODE_A", "CODE_B"), isBatch = true, fromPasteTab = false, accountKey = "acc1", roleKey = roleKey)
            assertEquals(confirm, CdkConfirmRequestSaver.restore(requireNotNull(with(CdkConfirmRequestSaver) { saverScope.save(confirm) })))
            assertNull(CdkConfirmRequestSaver.restore(requireNotNull(with(CdkConfirmRequestSaver) { saverScope.save(null) })))
        } finally {
            vmScope.cancel()
        }
    }

    @Test fun stoppingRetryBeforeNetworkKeepsMatchingReceiptsUntilReplaced() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
            var wait = 0L
            var calls = 0
            val session = CdkRedeemSession(scope, { _, code, _ ->
                calls++
                CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
            }, setOf("A"), {}, { wait })
            session.startBatch("acc", role, listOf("A", "B", "C"))
            val before = session.state.value.batchResults
            wait = 5000L
            session.startBatch("acc", role, listOf("A", "B", "D"))
            assertTrue(session.state.value.batchRunning)
            session.stopBatch()
            assertEquals(3, calls)
            assertEquals(before - "C", session.state.value.batchResults)
            wait = 0L
            session.startBatch("acc", role, listOf("A"))
            assertNotEquals(before["A"], session.state.value.batchResults["A"])
            wait = 5000L
            session.startBatch("another", role, listOf("A"))
            session.stopBatch()
            assertTrue(session.state.value.batchResults.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test fun latestReceiptReplacesEarlierResultsAcrossTabsIncludingFailures() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
            var fail = false
            val session = CdkRedeemSession(scope, { _, code, _ ->
                if (fail) throw MiyousheException(ApiErrorKind.NETWORK, "网络异常", -1)
                CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
            }, setOf("A"), {}, { 0L })
            session.startSingle("acc", role, "A", true)
            fail = true
            session.startBatch("acc", role, listOf("A", "B"))
            with(session.state.value) {
                val error = batchResults.getValue("A")
                assertFalse(error.success)
                assertEquals(error, inlineResults["A"])
                assertEquals(error, pasteFeedback)
                assertEquals(error, recentReceipts.single())
            }
            fail = false
            session.startSingle("acc", role, "A", false)
            with(session.state.value) {
                val success = inlineResults.getValue("A")
                assertTrue(success.success)
                assertEquals(success, batchResults["A"])
                assertEquals(success, pasteFeedback)
                assertEquals(success, recentReceipts.single())
                assertFalse(batchResults.getValue("B").success)
            }
            session.onPaneDisposed(true)
            assertEquals(2, session.state.value.batchResults.size)
        } finally {
            scope.cancel()
        }
    }

    @Test fun pastingManyCodesDoesNotGrowInlineResults() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
            val session = CdkRedeemSession(scope, { _, code, _ ->
                CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
            }, setOf("A"), {}, { 0L })
            session.startSingle("acc", role, "A", false)
            repeat(1000) { session.startSingle("acc", role, "x$it", true) }
            with(session.state.value) {
                assertEquals(12, recentReceipts.size)
                assertEquals("x999", recentReceipts.first().code)
                assertEquals(setOf("A"), inlineResults.keys)
                assertTrue(batchResults.isEmpty())
            }
        } finally {
            scope.cancel()
        }
    }

    @Test fun cdkBatchSessionCancelsRemainingCodesWhenLeavingCodesPage() = runBlocking {
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
            val roleKey = "${role.region}:${role.roleId}"
            val enteredSecond = CompletableDeferred<Unit>()
            val holdSecond = CompletableDeferred<Unit>()
            val calls = mutableListOf<String>()
            val session = CdkRedeemSession(
                scope = vmScope,
                redeemCode = { _, code, _ ->
                    calls.add(code)
                    if (code == "CODE_2") {
                        enteredSecond.complete(Unit)
                        holdSecond.await()
                    }
                    CdkRedeemResult(true, 0, "ok", "兑换成功", "demo_cn", code)
                },
                bundledCodes = emptySet(),
                onMarkUsed = {},
                delayPicker = { 0L }
            )
            session.syncContext(true, "acc1", roleKey)
            session.startBatch("acc1", role, listOf("CODE_1", "CODE_2", "CODE_3"))
            enteredSecond.await()
            assertEquals(setOf("CODE_1"), session.state.value.batchResults.keys)

            session.onPaneDisposed(changingConfigurations = false)
            holdSecond.complete(Unit)
            delay(50)

            assertFalse(session.state.value.batchRunning)
            assertTrue(session.state.value.batchQueue.isEmpty())
            assertEquals(listOf("CODE_1", "CODE_2"), calls)
            session.syncContext(true, "acc1", roleKey)
            assertEquals(setOf("CODE_1"), session.state.value.batchResults.keys)
            session.syncContext(true, "acc2", roleKey)
            assertTrue(session.state.value.batchResults.isEmpty())
        } finally {
            vmScope.cancel()
        }
    }
}

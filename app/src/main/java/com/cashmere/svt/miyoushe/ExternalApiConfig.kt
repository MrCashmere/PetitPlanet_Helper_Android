package com.cashmere.svt.miyoushe

import com.cashmere.svt.BuildConfig

data class HostProfile(
    val origin: String,
    val clientType: String,
    val userAgent: String,
    val referer: String,
    val originHeader: String,
    val ds: String,
    val needCookie: Boolean,
    val isCommunity: Boolean = false
)

object ExternalApiConfig {
    val bbsHost: String = BuildConfig.API_BBS_HOST
    val takumiHost: String = BuildConfig.API_TAKUMI_HOST
    val recordHost: String = BuildConfig.API_RECORD_HOST
    val passportHost: String = BuildConfig.API_PASSPORT_HOST
    val planetCdkHost: String = BuildConfig.API_PLANET_CDK_HOST
    val webOrigin: String = BuildConfig.API_WEB_ORIGIN
    val appOrigin: String = BuildConfig.API_APP_ORIGIN
    val webstaticOrigin: String = BuildConfig.API_WEBSTATIC_ORIGIN
    val planetWebOrigin: String = BuildConfig.API_PLANET_WEB_ORIGIN
    val planetRecordH5: String = BuildConfig.API_PLANET_RECORD_H5
    val geetestV3Script: String = BuildConfig.API_GEETEST_V3_SCRIPT
    val geetestV4Script: String = BuildConfig.API_GEETEST_V4_SCRIPT

    val pathQrCreate: String = BuildConfig.API_PATH_QR_CREATE
    val pathQrQuery: String = BuildConfig.API_PATH_QR_QUERY
    val pathSmsSend: String = BuildConfig.API_PATH_SMS_SEND
    val pathSmsLogin: String = BuildConfig.API_PATH_SMS_LOGIN
    val pathSessionExchange: String = BuildConfig.API_PATH_SESSION_EXCHANGE
    val pathSessionLogout: String = BuildConfig.API_PATH_SESSION_LOGOUT
    val pathCookieToken: String = BuildConfig.API_PATH_COOKIE_TOKEN
    val pathLToken: String = BuildConfig.API_PATH_LTOKEN
    val pathUserProfile: String = BuildConfig.API_PATH_USER_PROFILE
    val pathBoundRoles: String = BuildConfig.API_PATH_BOUND_ROLES
    val pathPlanetIndex: String = BuildConfig.API_PATH_PLANET_INDEX
    val pathPlanetBasic: String = BuildConfig.API_PATH_PLANET_BASIC
    val pathPlanetCdk: String = BuildConfig.API_PATH_PLANET_CDK

    val appId: String = BuildConfig.API_APP_ID
    val appVersion: String = BuildConfig.API_APP_VERSION
    val ds1WebSalt: String = BuildConfig.API_DS1_WEB_SALT
    val ds2Salt: String = BuildConfig.API_DS2_SALT
    val rsaPublicKey: String = BuildConfig.API_RSA_PUBLIC_KEY
    val planetGameBiz: String = BuildConfig.API_PLANET_GAME_BIZ
    val rpcPackage: String = BuildConfig.API_RPC_PACKAGE
    val rpcChannelApp: String = BuildConfig.API_RPC_CHANNEL_APP
    val rpcChannelWeb: String = BuildConfig.API_RPC_CHANNEL_WEB
    val uaAppTag: String = BuildConfig.API_UA_APP_TAG

    val isConfigured: Boolean
        get() = listOf(bbsHost, takumiHost, passportHost, planetCdkHost, appId, ds1WebSalt, ds2Salt, rsaPublicKey, planetGameBiz)
            .all { it.isNotBlank() && !it.contains("example.invalid") && !it.startsWith("PLACEHOLDER_") }

    val BBS = HostProfile(
        origin = bbsHost,
        clientType = "5",
        userAgent = "web",
        referer = "$webOrigin/",
        originHeader = webOrigin,
        ds = "v1",
        needCookie = false,
        isCommunity = true
    )

    val TAKUMI = HostProfile(
        origin = takumiHost,
        clientType = "5",
        userAgent = "app",
        referer = "$webstaticOrigin/",
        originHeader = webstaticOrigin,
        ds = "v2",
        needCookie = true
    )

    val PASSPORT = HostProfile(
        origin = passportHost,
        clientType = "5",
        userAgent = "app",
        referer = "$webstaticOrigin/",
        originHeader = webstaticOrigin,
        ds = "none",
        needCookie = false
    )

    val PLANET_CDK = HostProfile(
        origin = planetCdkHost,
        clientType = "5",
        userAgent = "web",
        referer = "$planetWebOrigin/",
        originHeader = planetWebOrigin,
        ds = "none",
        needCookie = true
    )
}

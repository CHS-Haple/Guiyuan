package com.chaners.guiyuan.xposed.network

import com.chaners.guiyuan.xposed.StatusStateStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectivityWifiReplacementTest {
    @Test
    fun unknownConnectivityAndInternetSemanticsDoNotRenderWifi() {
        val wifi =
            StatusStateStore.WifiState.Visible(
                iconResId = 1,
                signal = SignalStrength.Level(2),
                internetValidated = null,
            )
        val connectivity = SysUiConnectivitySource.State.Unknown

        assertNull(
            ConnectivityPolicy.resolve(
                wifi = wifi,
                airplaneMode = false,
                connectivity = connectivity,
                mobileType = null,
            ),
        )
    }

    @Test
    fun systemUiWifiLevelsRemainFourDistinctVisualStates() {
        val connectivity =
            SysUiConnectivitySource.State(
                known = true,
                transport = SysUiConnectivitySource.Transport.WIFI,
                validated = true,
                hasInternetCapability = true,
                mobileDataEnabled = true,
            )

        val segments =
            (0..3).map { level ->
                val result =
                    ConnectivityPolicy.resolve(
                        wifi =
                            StatusStateStore.WifiState.Visible(
                                iconResId = level + 1,
                                signal = SignalStrength.Level(level),
                                internetValidated = true,
                            ),
                        airplaneMode = false,
                        connectivity = connectivity,
                        mobileType = null,
                    )
                (result as CenterIndicator.Wifi).segments
            }

        assertEquals(listOf(0, 1, 2, 3), segments)
    }

    @Test
    fun unavailableWifiSignalWithoutNativeResourceDoesNotMasqueradeAsLevelZero() {
        val wifi =
            StatusStateStore.WifiState.Visible(
                iconResId = null,
                signal = SignalStrength.Unavailable,
                internetValidated = true,
            )
        val result =
            ConnectivityPolicy.resolve(
                wifi = wifi,
                airplaneMode = false,
                connectivity =
                    SysUiConnectivitySource.State(
                        known = true,
                        transport = SysUiConnectivitySource.Transport.CELLULAR,
                        validated = true,
                        hasInternetCapability = true,
                        mobileDataEnabled = true,
                    ),
                mobileType = null,
            )

        assertEquals(CenterIndicator.Empty, result)
        assertNull(
            ConnectivityPolicy.resolve(
                wifi = wifi,
                airplaneMode = false,
                connectivity =
                    SysUiConnectivitySource.State(
                        known = true,
                        transport = SysUiConnectivitySource.Transport.WIFI,
                        validated = true,
                        hasInternetCapability = true,
                        mobileDataEnabled = true,
                    ),
                mobileType = null,
            ),
        )
    }

    @Test
    fun nativeWifiRendersWhenSystemUiProvidesInternetSemantics() {
        val wifi =
            StatusStateStore.WifiState.Visible(
                iconResId = 1,
                signal = SignalStrength.Level(2),
                internetValidated = false,
            )

        assertEquals(
            CenterIndicator.Wifi(2, InternetState.NO_INTERNET, 1),
            ConnectivityPolicy.resolve(
                wifi = wifi,
                airplaneMode = false,
                connectivity =
                    SysUiConnectivitySource.State(
                        known = true,
                        transport = SysUiConnectivitySource.Transport.CELLULAR,
                        validated = true,
                        hasInternetCapability = true,
                        mobileDataEnabled = true,
                    ),
                mobileType = null,
            ),
        )
    }

    @Test
    fun nativeWifiReplacementUsesConnectivityOnlyWhenWifiIsDefault() {
        val wifi =
            StatusStateStore.WifiState.Visible(
                iconResId = 1,
                signal = SignalStrength.Level(1),
                internetValidated = null,
            )
        val wifiDefault =
            SysUiConnectivitySource.State(
                known = true,
                transport = SysUiConnectivitySource.Transport.WIFI,
                validated = true,
                hasInternetCapability = true,
                mobileDataEnabled = true,
            )
        val cellularDefault =
            wifiDefault.copy(
                transport = SysUiConnectivitySource.Transport.CELLULAR,
            )

        assertEquals(
            CenterIndicator.Wifi(1, InternetState.VALIDATED, 1),
            ConnectivityPolicy.resolve(wifi, false, wifiDefault, null),
        )
        assertEquals(
            CenterIndicator.Empty,
            ConnectivityPolicy.resolve(wifi, false, cellularDefault, null),
        )
    }

    @Test
    fun nativeDualWifiArtworkRemainsReadyAcrossDefaultTransports() {
        for (level in 0..3) {
            val resource = "stat_sys_slave_wifi_signal_$level"
            val wifi = StatusStateStore.WifiState.Visible(
                iconResId = level + 1,
                signal = SysUiSignalParser.wifi(resource),
                internetValidated = SysUiSignalParser.wifiInternetValidated(resource),
            )
            for (transport in SysUiConnectivitySource.Transport.entries) {
                val connectivity = SysUiConnectivitySource.State.Unknown.copy(
                    known = true, transport = transport,
                )
                assertEquals(
                    CenterIndicator.Wifi(level, InternetState.VALIDATED, level + 1),
                    ConnectivityPolicy.resolve(wifi, false, connectivity, null),
                )
            }
        }
    }

    @Test
    fun unknownWifiSignalWithoutNativeResourceDoesNotRenderWifi() {
        val result =
            ConnectivityPolicy.resolve(
                wifi =
                    StatusStateStore.WifiState.Visible(
                        iconResId = null,
                        signal = SignalStrength.Unknown,
                        internetValidated = true,
                    ),
                airplaneMode = false,
                connectivity =
                    SysUiConnectivitySource.State(
                        known = true,
                        transport = SysUiConnectivitySource.Transport.WIFI,
                        validated = true,
                        hasInternetCapability = true,
                        mobileDataEnabled = true,
                    ),
                mobileType = null,
            )

        assertNull(result)
    }
    @Test
    fun nativeWifiVariantCanRenderWithoutParsedSignalLevel() {
        val wifi =
            StatusStateStore.WifiState.Visible(
                iconResId = 99,
                signal = SignalStrength.Unknown,
                internetValidated = false,
            )
        val connectivity =
            SysUiConnectivitySource.State(
                known = true,
                transport = SysUiConnectivitySource.Transport.WIFI,
                validated = false,
                hasInternetCapability = true,
                mobileDataEnabled = true,
            )

        val result =
            ConnectivityPolicy.resolve(
                wifi = wifi,
                airplaneMode = false,
                connectivity = connectivity,
                mobileType = null,
            )

        assertEquals(
            CenterIndicator.Wifi(
                segments = 0,
                internet = InternetState.NO_INTERNET,
                nativeResourceId = 99,
            ),
            result,
        )
    }
}

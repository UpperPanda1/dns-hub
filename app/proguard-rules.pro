# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Preserve generic type signatures (essential for Gson's TypeToken) and annotations
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# Keep Gson annotations and TypeToken subclasses
-keep class com.google.gson.annotations.** { *; }
-keep class com.google.gson.reflect.TypeToken
-keep class * extends com.google.gson.reflect.TypeToken

-keep class org.rafee_m.dnshub.data.models.** { *; }
-keep class org.rafee_m.dnshub.data.nextdns.api.** { *; }
# AdGuard DNS DTOs (official api/ and private web/): Gson reads their fields by reflection (CLAUDE.md §9).
-keep class org.rafee_m.dnshub.data.adguard.api.** { *; }
-keep class org.rafee_m.dnshub.data.adguard.web.** { *; }
-keep class org.rafee_m.dnshub.data.adguard.auth.AdGuardTokenResponseDto { *; }
-keep class org.rafee_m.dnshub.data.wifi.WifiSsid { *; }
-keep class org.rafee_m.dnshub.data.wifi.WifiRuleSuspension { *; }
-keep class org.rafee_m.dnshub.data.wifi.WifiSuspensionPhase { *; }
-keep class org.rafee_m.dnshub.data.wifi.StoredWifiRulesSnapshot { *; }
-keep class org.rafee_m.dnshub.data.wifi.WifiRulesConfiguration { *; }
-keep class org.rafee_m.dnshub.data.runtime.RuntimeMonitoringPreferences { *; }
-keep class org.rafee_m.dnshub.data.runtime.RuntimeMonitoringSystemState { *; }
-keep class org.rafee_m.dnshub.data.runtime.RuntimeMonitoringState { *; }
-keep class org.rafee_m.dnshub.data.runtime.RuntimeServicePlan { *; }
-keep class org.rafee_m.dnshub.data.activation.ActivationState { *; }
-keep class org.rafee_m.dnshub.data.activation.ActivationMode { *; }
-keep class org.rafee_m.dnshub.domain.AppCapabilities { *; }
-keep class org.rafee_m.dnshub.domain.AppDestination { *; }
-keep class org.rafee_m.dnshub.domain.MainTab { *; }

-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
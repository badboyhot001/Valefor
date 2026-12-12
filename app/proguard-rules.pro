# OkHttp y Coil traen sus propias reglas. Valefor no usa reflexión.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Puente JS del navegador interno (WebBridge): R8 no debe renombrar ni quitar done().
-keepattributes JavascriptInterface
-keepclassmembers class io.valefor.data.WebBridge$JsApi {
    @android.webkit.JavascriptInterface <methods>;
}

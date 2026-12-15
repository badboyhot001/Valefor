package io.valefor.data

/** Errores de Facebook (en pruebas), con mensaje listo para mostrar al usuario. */
sealed class FbException(message: String) : Exception(message) {
    class NeedsLogin : FbException("Facebook pide iniciar sesión. Vincula una cuenta en Ajustes › Facebook.")
    class NotFound : FbException("No encontré ningún vídeo ni foto en ese enlace de Facebook.")
}

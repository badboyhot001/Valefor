package io.valefor.data

/** Errores de X (antes Twitter), con mensaje listo para mostrar al usuario. */
sealed class XException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NeedsLogin : XException("X pide iniciar sesión para ver este post (puede ser privado o +18). Vincula una cuenta en Inicio o Ajustes › X.")
    class NotFound : XException("No encontré ninguna foto ni vídeo en ese post de X (o ya no existe).")
    class Network(cause: Throwable? = null) : XException("No pude conectar con X. Revisa tu conexión e inténtalo de nuevo.", cause)
}

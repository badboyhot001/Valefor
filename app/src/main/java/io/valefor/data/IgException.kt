package io.valefor.data

/** Errores con mensaje listo para mostrar al usuario. */
sealed class IgException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NeedsLogin : IgException("Instagram pide iniciar sesión para ver esto. Vincula tu cuenta.")
    class SessionExpired : IgException("La sesión de Instagram caducó. Vuelve a vincular tu cuenta.")
    class Checkpoint : IgException("Instagram quiere confirmar que eres tú. Abre la app de Instagram, verifica la cuenta y vuelve.")
    class RateLimited : IgException("Instagram está frenando las peticiones. Espera unos minutos antes de seguir.")
    class NotFound : IgException("No encontré la publicación. Puede haberse borrado o ser de una cuenta privada que no sigues.")
    class AccountNotFound(username: String) :
        IgException("No encontré la cuenta @$username. Revisa que el nombre esté bien escrito.")
    class Network(cause: Throwable) : IgException("No hay conexión con Instagram. Revisa tu internet.", cause)
    /** Algo que Instagram ya no permite por esa vía; el mensaje explica la alternativa. */
    class Unsupported(message: String) : IgException(message)
    class Parse(detail: String) : IgException("Instagram respondió algo inesperado ($detail). Puede que haya cambiado su formato.")
}
